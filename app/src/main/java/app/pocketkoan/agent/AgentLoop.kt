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
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.withContext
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
        mode: AgentMode = AgentMode.BUILD,
        projectRules: String? = null,
        /** Tail of the project's MEMORY.md, already trimmed by the caller. */
        memory: String? = null,
        memoryTruncated: Boolean = false,
        memoryUpdated: String? = null,
        toolAccess: ToolAccess = ToolAccess.PROJECT,
        networkToolsEnabled: Boolean = true,
        /** Downscale and JPEG settings for images sent to vision models. */
        imageMaxSide: Int = app.pocketkoan.files.AttachmentPolicy.IMAGE_MAX_SIDE,
        imageQuality: Int = app.pocketkoan.files.AttachmentPolicy.IMAGE_QUALITY,
        /**
         * Builds the text a model sees for a user message with attachments: the file notes
         * and, for documents, a short excerpt. Supplied by the caller because it needs
         * resources and the project folder; the stored message keeps only the visible text.
         */
        attachmentNotes: (List<app.pocketkoan.files.StoredAttachment>) -> String = { "" },
        /** Chat offers no tools at all; Work keeps the Plan/Build tool rules below. */
        interaction: InteractionMode = InteractionMode.WORK,
        /**
         * The user explicitly chose "try sending images anyway" for a model with no known
         * vision support. It must actually attach the images, not only change the note.
         */
        forceVision: Boolean = false,
    ): Flow<AgentEvent> = flow {
        // A Chat request built after Work turns must not carry old tool rows or tool calls:
        // providers reject tool messages without tool definitions, and the model would try
        // to continue calling tools it does not have in this mode.
        val history = ChatHistory.forRequest(
            sessions.recentHistory(sessionId).mapNotNull { it.toWireMessage() },
            interaction,
        )
        val budget = HistoryBudget.trimDetailed(
            messages = history,
            maxChars = HistoryBudget.maxChars(contextTokens),
        )
        val conversation = ToolPairRepair.repair(budget.messages).toMutableList()

        // Attachments are stored on the message, so a retry, an edit or a later turn sees
        // the same files the first send did. The notes are rebuilt here, per model.
        conversation.replaceAll { message ->
            if (message.role == "user" && message.attachments.isNotEmpty()) {
                val notes = attachmentNotes(message.attachments).trim()
                val content = message.content.orEmpty()
                message.copy(
                    content = if (notes.isEmpty()) content else "$content\n\n$notes".trim(),
                )
            } else {
                message
            }
        }

        // Vision: whole messages, newest first, within the count and payload budget.
        // forceVision is the user's explicit "try anyway" for a model missing from the
        // catalog, so the images must go on the wire, not just a text note about them.
        val supportsImages = forceVision || modelInfo?.supportsImages == true
        if (supportsImages) {
            val imagePlan = ImageContext.plan(
                messages = conversation,
                // The prepared copy is what the request carries, so that is what the budget
                // counts. Using the original file size made every real camera photo too
                // large and dropped all of them.
                sizeOf = { attachment ->
                    app.pocketkoan.files.AttachmentStore.estimatedChars(
                        file = File(projectRoot, attachment.path),
                        cacheRoot = projectRoot,
                        maxSide = imageMaxSide,
                        quality = imageQuality,
                    )
                },
            )
            imagePlan.byMessageIndex.forEach { (index, attachmentsHere) ->
                // The store speaks `Attachment`; convert so order and MIME stay in one shape.
                val pairs = attachmentsHere.map {
                    app.pocketkoan.files.Attachment(
                        relativePath = it.path,
                        name = it.name,
                        mime = it.mime,
                        size = it.size,
                    ) to File(projectRoot, it.path)
                }
                val urls = app.pocketkoan.files.AttachmentStore.imageDataUrls(
                    files = pairs,
                    cacheRoot = projectRoot,
                    maxImages = attachmentsHere.size,
                    maxSide = imageMaxSide,
                    quality = imageQuality,
                )
                if (urls.isNotEmpty()) {
                    conversation[index] = conversation[index].copy(images = urls)
                }
            }
            // Say so when older photos were left out. Dropping them silently is what made
            // a follow-up question look like the model had forgotten the images.
            if (imagePlan.droppedMessages > 0) {
                conversation.add(
                    0,
                    WireMessage(
                        role = "system",
                        content = "Earlier messages had photos, but only the most recent " +
                            "${imagePlan.byMessageIndex.size} message(s) with images are " +
                            "included to stay within the request size limit.",
                    ),
                )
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
        // Text of the step being streamed that is not committed to the chat database yet.
        val unsaved = StringBuilder()

        try {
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
                                interaction = interaction,
                            ),
                        ),
                    ) + conversation,
                    // One filter for both switches: the tool list is the only thing that
                    // tells the model what exists, and an entry that is absent is stronger
                    // than any instruction to ignore it. Chat gets an empty list.
                    tools = tools.specs.filter { spec ->
                        isToolPermitted(
                            name = spec.function.name,
                            access = toolAccess,
                            mode = mode,
                            networkEnabled = networkToolsEnabled,
                            interaction = interaction,
                        )
                    },
                    reasoningEffort = reasoningEffort,
                ),
            ).collect { event ->
                when (event) {
                    is StreamEvent.TextDelta -> {
                        text.append(event.text)
                        unsaved.append(event.text)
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
            // Chat offers no tools. A provider can still return a tool call (some models
            // hallucinate them from history), so ignore it here rather than executing or
            // storing anything: with text it is an ordinary answer, without text it is an
            // empty turn the user can retry.
            val effectiveCalls = if (interaction == InteractionMode.CHAT) {
                emptyList()
            } else {
                calls
            }
            // A provider that returns 200 with nothing in it used to look like a finished
            // turn, leaving the question unanswered with no explanation.
            if (text.isBlank() && effectiveCalls.isEmpty() && failure == null) {
                // Say which emptiness it was: a provider ignoring an absent tool list is a
                // different situation from a silent model, and in Chat the user is told
                // the tool call was refused instead of being advised to switch models.
                if (interaction == InteractionMode.CHAT && calls.isNotEmpty()) {
                    emit(AgentEvent.ToolCallBlocked)
                } else {
                    emit(AgentEvent.EmptyResponse)
                }
                return@flow
            }
            if (text.isNotBlank() || effectiveCalls.isNotEmpty()) {
                // Non-cancellable: once the step is complete, the insert and clearing the
                // unsaved buffer must both happen. A Stop in this window used to lose the
                // finished answer or make AgentRuns insert it a second time.
                withContext(NonCancellable) {
                    sessions.addAssistantMessage(
                        sessionId = sessionId,
                        content = text.toString(),
                        toolCallsJson = effectiveCalls.takeIf { it.isNotEmpty() }?.let {
                            ApiJson.encodeToString(ListSerializer(WireToolCall.serializer()), it)
                        },
                        model = model,
                        promptTokens = promptTokens,
                        completionTokens = completionTokens,
                    )
                }
                unsaved.clear()
            }

            if (failure != null) {
                emit(AgentEvent.Failed(failure ?: RunError.StepLimit))
                return@flow
            }
            if (effectiveCalls.isEmpty()) {
                emit(AgentEvent.Done)
                return@flow
            }

            conversation += WireMessage(
                role = "assistant",
                content = text.toString().ifBlank { null },
                toolCalls = effectiveCalls,
            )

            for (call in effectiveCalls) {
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
                    interaction = interaction,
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
        } finally {
            // The flow owns saving its partial answer. A Stop or a cancelled collector
            // used to race with AgentRuns' guess and either lose text the user had already
            // seen or insert the same final answer twice. This runs non-cancellable, so
            // the unanswered tail of a stopped stream is kept exactly once.
            if (unsaved.isNotBlank()) {
                withContext(NonCancellable) {
                    runCatching {
                        sessions.addAssistantMessage(
                            sessionId = sessionId,
                            content = unsaved.toString(),
                            model = model,
                        )
                    }
                }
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
