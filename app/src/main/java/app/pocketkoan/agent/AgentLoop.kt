package app.pocketkoan.agent

import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.api.OpenCodeClient
import app.pocketkoan.api.StreamEvent
import app.pocketkoan.api.WireMessage
import app.pocketkoan.data.SessionRepository
import app.pocketkoan.tools.PythonExecutor
import app.pocketkoan.tools.ToolRegistry
import app.pocketkoan.tools.ToolResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireToolCall

class AgentLoop(
    private val client: OpenCodeClient,
    private val tools: ToolRegistry,
    private val sessions: SessionRepository,
) {
    /**
     * The wire id used in the session header and as the key for the live call. Stop must
     * cancel the same key the stream registered, or the read blocks until the timeout.
     */
    private fun wireSessionId(sessionId: String) = "ses_${sessionId.replace("-", "")}"

    /** Closes the streaming connection for this chat: a blocked read ignores cancellation. */
    fun cancel(sessionId: String) = client.cancel(wireSessionId(sessionId))

    fun run(
        sessionId: String,
        projectRoot: File,
        apiKey: String,
        model: String,
        /** Catalog entry for the model, when known: decides the wire protocol. */
        modelInfo: ModelInfo? = null,
        contextTokens: Long? = null,
        reasoningEffort: String? = null,
        imageDataUrls: List<String> = emptyList(),
        mode: AgentMode = AgentMode.BUILD,
        projectRules: String? = null,
        /** Tail of the project's MEMORY.md, already trimmed by the caller. */
        memory: String? = null,
        memoryTruncated: Boolean = false,
        memoryUpdated: String? = null,
        toolAccess: ToolAccess = ToolAccess.PROJECT,
        networkToolsEnabled: Boolean = true,
    ): Flow<AgentEvent> = flow {
        val history = sessions.recentHistory(sessionId).mapNotNull { it.toWireMessage() }
        val budget = HistoryBudget.trimDetailed(
            messages = history,
            maxChars = HistoryBudget.maxChars(contextTokens),
        )
        val conversation = ToolPairRepair.repair(budget.messages).toMutableList()

        // Images belong to this request only; persistence would need a schema change and
        // the answer has already used them.
        if (imageDataUrls.isNotEmpty()) {
            val lastUser = conversation.indexOfLast { it.role == "user" }
            if (lastUser >= 0) {
                conversation[lastUser] = conversation[lastUser].copy(images = imageDataUrls)
            }
        }
        // Tell the model that the start of the conversation is gone, so it can ask again
        // instead of silently answering the wrong question.
        HistoryBudget.noticeFor(budget.droppedTurns, history)?.let { notice ->
            conversation.add(0, WireMessage(role = "system", content = notice))
        }

        // Totals for the whole turn, across tool steps: that is what the user paid for.
        var promptTokens = 0
        var completionTokens = 0

        repeat(MAX_STEPS) { index ->
            currentCoroutineContext().ensureActive()
            emit(AgentEvent.StepStarted(index + 1))
            val text = StringBuilder()
            val toolCalls = ToolCallAccumulator()
            var failure: RunError? = null

            client.streamChat(
                apiKey = apiKey,
                sessionId = wireSessionId(sessionId),
                modelInfo = modelInfo,
                request = ChatRequest(
                    model = model,
                    messages = listOf(
                        WireMessage(
                            role = "system",
                            content = buildSystemPrompt(
                                now = java.time.ZonedDateTime.now(),
                                networkTools = networkToolsEnabled,
                                mode = mode,
                                rules = projectRules,
                                memory = memory,
                                memoryTruncated = memoryTruncated,
                                memoryUpdated = memoryUpdated,
                            ),
                        ),
                    ) + conversation,
                    // One filter for both switches: the tool list is the only thing that
                    // tells the model what exists, and an entry that is absent is stronger
                    // than any instruction to ignore it.
                    tools = tools.specs.filter { spec ->
                        isToolPermitted(
                            name = spec.function.name,
                            access = toolAccess,
                            mode = mode,
                            networkEnabled = networkToolsEnabled,
                        )
                    },
                    reasoningEffort = reasoningEffort,
                ),
            ).collect { event ->
                when (event) {
                    is StreamEvent.TextDelta -> {
                        text.append(event.text)
                        emit(AgentEvent.Text(event.text))
                    }
                    is StreamEvent.ToolCallDelta -> toolCalls.add(event)
                    is StreamEvent.Completed -> {
                        promptTokens += event.promptTokens
                        completionTokens += event.completionTokens
                        emit(AgentEvent.Usage(event.promptTokens, event.completionTokens))
                    }
                    is StreamEvent.Failed -> failure = RunError.Api(event.error)
                    StreamEvent.Done -> Unit
                }
            }

            val calls = toolCalls.build()
            // A provider that returns 200 with nothing in it used to look like a finished
            // turn, leaving the question unanswered with no explanation.
            if (text.isBlank() && calls.isEmpty() && failure == null) {
                emit(AgentEvent.EmptyResponse)
                return@flow
            }
            if (text.isNotBlank() || calls.isNotEmpty()) {
                sessions.addAssistantMessage(
                    sessionId = sessionId,
                    content = text.toString(),
                    toolCallsJson = calls.takeIf { it.isNotEmpty() }?.let {
                        ApiJson.encodeToString(ListSerializer(WireToolCall.serializer()), it)
                    },
                    model = model,
                    promptTokens = promptTokens,
                    completionTokens = completionTokens,
                )
            }

            if (failure != null) {
                emit(AgentEvent.Failed(failure ?: RunError.StepLimit))
                return@flow
            }
            if (calls.isEmpty()) {
                emit(AgentEvent.Done)
                return@flow
            }

            conversation += WireMessage(
                role = "assistant",
                content = text.toString().ifBlank { null },
                toolCalls = calls,
            )

            for (call in calls) {
                currentCoroutineContext().ensureActive()
                emit(AgentEvent.ToolStarted(call.id, call.function.name, call.function.arguments))
                emit(AgentEvent.ToolProgress(call.id, toolDisplayName(call.function.name)))
                // Second lock: the tool list already hides what is not allowed, but a model
                // can still name a tool it was not offered. Refuse it here rather than
                // trusting the list alone.
                val permitted = isToolPermitted(
                    name = call.function.name,
                    access = toolAccess,
                    mode = mode,
                    networkEnabled = networkToolsEnabled,
                )
                val result = if (permitted) {
                    executeTool(call, projectRoot) { emit(it) }
                } else {
                    app.pocketkoan.tools.ToolResult(
                        false,
                        "ERROR: ${call.function.name} is not available at this access level",
                    )
                }
                sessions.addToolMessage(
                    sessionId = sessionId,
                    content = result.output,
                    toolCallId = call.id,
                    toolName = call.function.name,
                )
                conversation += WireMessage(
                    role = "tool",
                    content = result.output,
                    toolCallId = call.id,
                )
                emit(
                    AgentEvent.ToolFinished(
                        id = call.id,
                        name = call.function.name,
                        ok = result.ok,
                        outputPreview = result.output.take(2_000),
                    ),
                )
            }
        }

        emit(AgentEvent.Failed(RunError.StepLimit))
    }.flowOn(Dispatchers.IO)

    /**
     * Runs one tool. For Python, live printed lines are forwarded as [AgentEvent.ToolProgress]
     * while it executes; ToolRegistry has no callback, so the executor publishes them on
     * [PythonExecutor.progress] and this collector tags them with the project folder.
     */
    private suspend fun executeTool(
        call: WireToolCall,
        projectRoot: File,
        emit: suspend (AgentEvent) -> Unit,
    ): ToolResult {
        if (call.function.name != PYTHON_TOOL) {
            return tools.execute(call.function.name, call.function.arguments, projectRoot)
        }
        val scope = projectRoot.absolutePath
        val lines = Channel<String>(Channel.CONFLATED)
        return coroutineScope {
            val watcher = launch {
                PythonExecutor.progress.collect { progress ->
                    if (progress.scope == scope) lines.trySend(progress.line)
                }
            }
            val work = async(Dispatchers.IO) {
                tools.execute(call.function.name, call.function.arguments, projectRoot)
            }
            var shown = ""
            while (!work.isCompleted) {
                val line = withTimeoutOrNull(PROGRESS_POLL_MS) { lines.receive() }
                if (line != null && line != shown) {
                    shown = line
                    emit(AgentEvent.ToolProgress(call.id, line))
                }
            }
            // Drain a line that arrived in the same tick the tool finished.
            while (true) {
                val line = lines.tryReceive().getOrNull() ?: break
                if (line != shown) {
                    shown = line
                    emit(AgentEvent.ToolProgress(call.id, line))
                }
            }
            watcher.cancel()
            work.await()
        }
    }

    private companion object {
        const val MAX_STEPS = 16
        const val PYTHON_TOOL = "run_python"
        const val PROGRESS_POLL_MS = 300L
    }
}
