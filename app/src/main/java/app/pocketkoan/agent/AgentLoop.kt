package app.pocketkoan.agent

import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.api.OpenCodeClient
import app.pocketkoan.api.StreamEvent
import app.pocketkoan.api.WireMessage
import app.pocketkoan.data.SessionRepository
import app.pocketkoan.tools.ToolRegistry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.builtins.ListSerializer
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireToolCall

class AgentLoop(
    private val client: OpenCodeClient,
    private val tools: ToolRegistry,
    private val sessions: SessionRepository,
) {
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
        networkToolsEnabled: Boolean = true,
    ): Flow<AgentEvent> = flow {
        val history = sessions.history(sessionId).mapNotNull { it.toWireMessage() }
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

        repeat(MAX_STEPS) {
            currentCoroutineContext().ensureActive()
            val text = StringBuilder()
            val toolCalls = ToolCallAccumulator()
            var failure: RunError? = null

            client.streamChat(
                apiKey = apiKey,
                sessionId = "ses_${sessionId.replace("-", "")}",
                modelInfo = modelInfo,
                request = ChatRequest(
                    model = model,
                    messages = listOf(
                        WireMessage(
                            role = "system",
                            content = buildSystemPrompt(
                                now = java.time.ZonedDateTime.now(),
                                networkTools = networkToolsEnabled,
                            ),
                        ),
                    ) + conversation,
                    tools = if (networkToolsEnabled) {
                        tools.specs
                    } else {
                        // The tool list is what tells the model what exists; removing the
                        // entry is stronger than any instruction to ignore it.
                        tools.specs.filter { it.function.name !in NETWORK_TOOLS }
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
                    is StreamEvent.Completed -> emit(
                        AgentEvent.Usage(event.promptTokens, event.completionTokens),
                    )
                    is StreamEvent.Failed -> failure = RunError.Api(event.error)
                    StreamEvent.Done -> Unit
                }
            }

            val calls = toolCalls.build()
            if (text.isNotBlank() || calls.isNotEmpty()) {
                sessions.addAssistantMessage(
                    sessionId = sessionId,
                    content = text.toString(),
                    toolCallsJson = calls.takeIf { it.isNotEmpty() }?.let {
                        ApiJson.encodeToString(ListSerializer(WireToolCall.serializer()), it)
                    },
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
                val result = tools.execute(call.function.name, call.function.arguments, projectRoot)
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

    private companion object {
        const val MAX_STEPS = 16

        /** Removed from the request when the user turns web access off in Settings. */
        val NETWORK_TOOLS = setOf("fetch_url", "web_search")
    }
}
