package app.pocketkoan.agent

import app.pocketkoan.api.ApiErrorKind
import app.pocketkoan.api.kind
import app.pocketkoan.data.ProjectRepository
import app.pocketkoan.data.Memory
import app.pocketkoan.data.ProjectMemory
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.data.SessionRepository
import app.pocketkoan.data.SettingsStore
import app.pocketkoan.files.Attachment
import app.pocketkoan.security.SecretStore
import app.pocketkoan.service.RunService
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs agent turns for every chat in one place, on an app-wide scope.
 *
 * The chat screen used to own the coroutine, so opening another screen cancelled the
 * request and the answer never arrived. Runs now outlive the screen, and a foreground
 * service keeps the process alive while at least one run is active.
 */
class AgentRuns(
    private val context: Context,
    private val sessions: SessionRepository,
    private val projects: ProjectRepository,
    private val agent: AgentLoop,
    private val secrets: SecretStore,
    private val settings: SettingsStore,
    private val contextTokens: (model: String) -> Long?,
    private val modelSupportsImages: (model: String) -> Boolean,
    private val onModelMissing: suspend () -> Unit,
    /** Catalog entry for a model id, needed to pick the wire protocol. */
    private val modelInfo: (model: String) -> ModelInfo? = { null },
    /** Durable copy of the send-while-running queues. Null in unit tests. */
    private val queueStore: QueueStore? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val states = mutableMapOf<String, MutableStateFlow<RunState>>()
    private val queues = mutableMapOf<String, TurnQueue>()

    /** Mode and rules of the last turn per chat, so a retry reuses them. */
    private val lastRunOptions = mutableMapOf<String, RunOptions>()

    private var activeRuns = 0

    init {
        // Restore what was queued before the process died. A queued turn is a message the
        // user already pressed Send on; losing it was the worst kind of silent loss.
        queueStore?.load()?.forEach { (sessionId, turns) ->
            val restored = queue(sessionId)
            turns.forEach { turn ->
                restored.add(turn.text, turn.attachments, turn.mode, turn.rules)
            }
        }
    }

    /** Writes the queues to disk after every change. Cheap: one small file. */
    private fun persistQueues() {
        val store = queueStore ?: return
        val snapshot = synchronized(lock) {
            queues.mapValues { (_, turnQueue) ->
                turnQueue.state().value
            }
        }
        scope.launch(Dispatchers.IO) { store.save(snapshot) }
    }

    fun state(sessionId: String): StateFlow<RunState> = mutableState(sessionId)

    private fun queue(sessionId: String): TurnQueue = synchronized(lock) {
        queues.getOrPut(sessionId) { TurnQueue() }
    }

    /** Messages typed while a run is active, in the order they will be sent. */
    fun queued(sessionId: String): StateFlow<List<QueuedTurn>> = queue(sessionId).state()

    fun removeQueued(sessionId: String, id: Int) {
        queue(sessionId).remove(id)
        persistQueues()
    }

    private fun mutableState(sessionId: String): MutableStateFlow<RunState> = synchronized(lock) {
        states.getOrPut(sessionId) { MutableStateFlow(RunState()) }
    }

    fun send(
        sessionId: String,
        text: String,
        attachments: List<Attachment> = emptyList(),
        mode: AgentMode = AgentMode.BUILD,
        rules: String? = null,
        /** The user chose "try sending images anyway" on a model with unknown vision. */
        forceVision: Boolean = false,
        /**
         * Runs once the question row is committed. The chat draft is cleared from there and
         * not from the screen: clearing it before the insert left a window where a crash lost
         * both the message and the draft.
         */
        onStored: (() -> Unit)? = null,
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return false
        // A run is in flight (or its coroutine is still unwinding): hold the message and
        // send it after the current turn ends. The check and the add share the lock with
        // the drain in the run's `finally`, so a message cannot slip between them.
        val queuedNow = synchronized(lock) {
            val busy = mutableState(sessionId).value.running ||
                jobs[sessionId]?.isActive == true
            if (busy) {
                // The queued turn must carry the mode and rules it was typed under, or a
                // message written in Plan mode would run as Build with no project rules.
                // It must not overwrite lastRunOptions, though: Retry still belongs to the
                // run that is on screen, not to the message waiting behind it.
                queue(sessionId).add(trimmed, attachments, mode, rules)
                persistQueues()
            }
            busy
        }
        if (queuedNow) return true
        // A missing key or model makes `start` return without saving anything; the caller
        // needs to know so the typed text is not lost.
        return start(
            sessionId = sessionId,
            userText = trimmed,
            attachments = attachments,
            mode = mode,
            rules = rules,
            forceVision = forceVision,
            onStored = onStored,
        )
    }

    /**
     * Runs the stored history without adding a message: used when the question is already
     * in the database, e.g. a shared text or a retry.
     */
    fun startStored(sessionId: String) = retry(sessionId)

    /** Re-runs the stored history. The user's last message is already in the database. */
    fun retry(sessionId: String) {
        // Reuse the mode and rules of the previous turn: a retry of a Plan answer must not
        // turn into a Build run with no project rules.
        val options = synchronized(lock) { lastRunOptions[sessionId] }
        start(
            sessionId = sessionId,
            userText = null,
            mode = options?.mode ?: AgentMode.BUILD,
            rules = options?.rules,
        )
    }

    /** Chats the user stopped themselves, so the screen can show "Stopped", not "crashed". */
    private val stopRequested = mutableSetOf<String>()

    fun stop(sessionId: String) {
        // Stop cancels the queue too: keeping it would surprise the user with a turn
        // they thought they had cancelled.
        queue(sessionId).clear()
        persistQueues()
        synchronized(lock) {
            val job = jobs[sessionId]
            // Only a live job counts as a deliberate stop. A finished one must keep its
            // real outcome (done or failed).
            if (job != null && job.isActive) {
                stopRequested.add(sessionId)
                // Cancelling the coroutine alone cannot unblock a socket read; closing the
                // call is what actually ends a stalled answer.
                agent.cancel(sessionId)
                job.cancel()
            }
        }
        // `running` clears when the coroutine unwinds, so the partial answer is saved first.
    }

    private val jobs = mutableMapOf<String, Job>()

    private fun start(
        sessionId: String,
        userText: String?,
        attachments: List<Attachment> = emptyList(),
        mode: AgentMode = AgentMode.BUILD,
        rules: String? = null,
        forceVision: Boolean = false,
        onStored: (() -> Unit)? = null,
    ): Boolean {
        val model = settings.model
        val state = mutableState(sessionId)
        if (state.value.running) {
            // Racing with the end of a run: hold the text rather than lose it.
            if (userText != null) queue(sessionId).add(userText, attachments, mode, rules)
            return true
        }

        if (model.isBlank()) {
            state.value = RunState(error = RunFailure.Local(LocalReason.NO_MODEL), finished = true)
            return false
        }
        // Check the key before anything is stored: the caller keeps the typed text when
        // this returns false, so a turn that cannot run must not leave a question in the
        // history with no answer behind it.
        val apiKey = secrets.load(settings.keySlot())
        if (apiKey.isNullOrBlank()) {
            state.value = RunState(error = RunFailure.Local(LocalReason.NO_KEY), finished = true)
            return false
        }

        synchronized(lock) {
            if (jobs[sessionId]?.isActive == true) {
                // The previous turn is still unwinding; queue instead of dropping it.
                if (userText != null) queue(sessionId).add(userText, attachments, mode, rules)
                return true
            }
            // Only a turn that really starts defines what Retry will replay.
            lastRunOptions[sessionId] = RunOptions(mode, rules)
            state.value = RunState(running = true, startedAt = System.currentTimeMillis())
            activeRuns++
            // The switch in Settings is the user's choice: honour it instead of always
            // starting a foreground service. Android 12+ throws if the app is in the
            // background, and an exception here would leave the chat stuck on "Working…"
            // with no job behind it.
            if (settings.keepRunningInBackground) {
                runCatching {
                    RunService.start(
                        context,
                        context.getString(app.pocketkoan.R.string.chat_thinking),
                        sessionId,
                    )
                }
            }

            lateinit var job: Job
            job = scope.launch {
                val partial = StringBuilder()
                // The live bubble is rebuilt from one buffer: `streaming + delta` on every
                // token copies the whole answer each time, which is quadratic on a long one.
                val liveText = StringBuilder()
                var emitted = 0
                var persistedByAgent = false
                try {
                    val session = sessions.get(sessionId) ?: return@launch
                    val project = projects.get(session.projectId) ?: return@launch
                    val root = java.io.File(context.filesDir, "projects/${project.dirName}")
                        .apply { mkdirs() }
                    projects.touch(project.id)

                    // The memory switch is checked here, not at send time: turning it off
                    // must take effect on the very next answer.
                    val memory = withContext(Dispatchers.IO) {
                        ProjectMemory.read(root, settings.isMemoryOn(sessionId))
                    }
                    val memoryUpdated = withContext(Dispatchers.IO) {
                        ProjectMemory.file(root)
                            .takeIf { it.isFile }
                            ?.lastModified()
                            ?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()) }
                            ?.toLocalDate()
                            ?.toString()
                    }

                    // The message stores only what the user sees; attachments are a
                    // reference list, and the wire text is rebuilt per model.
                    val supportsImages = forceVision || modelSupportsImages(model)
                    val stored = app.pocketkoan.files.StoredAttachments.fromAttachments(attachments)
                    if (userText != null) {
                        sessions.addUserMessage(
                            sessionId = sessionId,
                            text = userText,
                            attachmentsJson = app.pocketkoan.files.StoredAttachments.encode(stored),
                        )
                        // The row is committed; only now is it safe to drop the draft.
                        onStored?.invoke()
                    }

                    agent.run(
                        sessionId = sessionId,
                        projectRoot = root,
                        apiKey = apiKey,
                        model = model,
                        modelInfo = modelInfo(model),
                        contextTokens = contextTokens(model),
                        reasoningEffort = settings.reasoningEffort(model),
                        networkToolsEnabled = settings.networkToolsEnabled,
                        imageMaxSide = settings.imageMaxSide,
                        imageQuality = settings.imageQuality,
                        mode = mode,
                        projectRules = rules,
                        attachmentNotes = { list -> buildAttachmentNotes(list, root, supportsImages) },
                        // Read on every run, not once per chat: notes written by the last
                        // answer must be visible to the next one.
                        memory = memory?.let { it as? Memory.Text }?.body,
                        memoryTruncated = (memory as? Memory.Text)?.truncated == true,
                        memoryUpdated = memoryUpdated,
                        toolAccess = settings.toolAccess,
                    ).collect { event ->
                        when (event) {
                            // A new model step has no tool yet: fall back to the step number
                            // instead of leaving the previous tool in the notification.
                            is AgentEvent.StepStarted -> state.value = state.value.copy(
                                step = event.step,
                                stepLabel = null,
                                progressLine = null,
                            )
                            is AgentEvent.Text -> {
                                persistedByAgent = false
                                partial.append(event.delta)
                                liveText.append(event.delta)
                                // Redraw on a growing step instead of every token: a fixed
                                // 64-char step still copies the whole string thousands of
                                // times on a long answer.
                                if (liveText.length - emitted >= maxOf(64, liveText.length / 8)) {
                                    emitted = liveText.length
                                    state.value = state.value.copy(streaming = liveText.toString())
                                }
                            }
                            is AgentEvent.ToolStarted -> {
                                persistedByAgent = true
                                partial.clear()
                                // The step's text is complete; flush before the bubble swaps
                                // to the tool row.
                                if (liveText.isNotEmpty()) {
                                    state.value = state.value.copy(streaming = liveText.toString())
                                }
                                state.value = state.value.copy(
                                    streaming = "",
                                    stepLabel = toolDisplayName(event.name),
                                    progressLine = null,
                                    tools = state.value.tools + ToolRun(
                                        id = event.id,
                                        name = event.name,
                                        arguments = event.arguments,
                                        status = ToolRun.ToolStatus.RUNNING,
                                    ),
                                )
                            }
                            is AgentEvent.ToolProgress -> {
                                // The first line for a tool repeats its step label; skip it.
                                val current = state.value
                                if (event.line.isNotBlank() && event.line != current.stepLabel) {
                                    state.value = current.copy(progressLine = event.line)
                                }
                            }
                            is AgentEvent.ToolFinished -> state.value = state.value.copy(
                                tools = state.value.tools.map { tool ->
                                    if (tool.id == event.id) {
                                        tool.copy(
                                            status = if (event.ok) {
                                                ToolRun.ToolStatus.DONE
                                            } else {
                                                ToolRun.ToolStatus.FAILED
                                            },
                                            output = event.outputPreview,
                                        )
                                    } else {
                                        tool
                                    }
                                },
                            )
                            is AgentEvent.Failed -> {
                                persistedByAgent = true
                                // A late failure after Stop is just the cancelled call
                                // unwinding; it must not replace "Stopped" with a red card.
                                if (job.isActive) {
                                    state.value = state.value.copy(error = RunFailure.Api(event.error))
                                    val api = (event.error as? RunError.Api)?.exception
                                    // A model can disappear from the plan: refresh the catalog.
                                    if (api?.kind() == ApiErrorKind.NOT_FOUND) {
                                        runCatching { onModelMissing() }
                                    }
                                }
                            }
                            is AgentEvent.Usage, AgentEvent.Done -> {
                                persistedByAgent = true
                                // Push the tail that the throttle held back: without this the
                                // bubble sat on an old snapshot until the stored message
                                // replaced it, which looks like a stalled stream.
                                if (liveText.length > emitted) {
                                    emitted = liveText.length
                                    state.value = state.value.copy(streaming = liveText.toString())
                                }
                            }
                            is AgentEvent.EmptyResponse -> {
                                persistedByAgent = true
                                state.value = state.value.copy(
                                    error = RunFailure.Local(LocalReason.EMPTY_RESPONSE),
                                )
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    // Cancelling the OkHttp call surfaces as IOException, not
                    // CancellationException. Only a job that is still live may report it:
                    // after Stop the same IOException is just the cancelled call unwinding.
                    if (job.isActive) {
                        state.value = state.value.copy(error = RunFailure.Unexpected(failure))
                    }
                } finally {
                    // Losing a long derivation on Stop is worse than keeping an incomplete one.
                    if (!persistedByAgent && partial.isNotBlank()) {
                        withContext(NonCancellable) {
                            // The chat may have been deleted mid-run; that must not skip the
                            // bookkeeping in finishRun.
                            runCatching {
                                sessions.addAssistantMessage(sessionId, partial.toString(), model = model)
                            }
                        }
                    }
                }
            }
            jobs[sessionId] = job
            job.invokeOnCompletion { finishRun(sessionId, job) }
        }
        return true
    }

    /**
     * Bookkeeping for a finished turn. It runs from [Job.invokeOnCompletion], not from the
     * coroutine's `finally`, because a job cancelled before it is dispatched never enters
     * its body: the "Working…" row would then stay up forever.
     *
     * The state entry is deliberately kept after the run. The chat screen subscribes once
     * and would keep listening to a dead flow; removing the entry is what made every run
     * after the first look like a fresh, never-started chat.
     */
    private fun finishRun(sessionId: String, job: Job) {
        var next: QueuedTurn? = null
        var stopService = false
        synchronized(lock) {
            activeRuns = (activeRuns - 1).coerceAtLeast(0)
            val wasStopped = stopRequested.remove(sessionId)
            if (jobs[sessionId] === job) {
                jobs.remove(sessionId)
                val state = mutableState(sessionId)
                val current = state.value
                state.value = current.copy(
                    running = false,
                    streaming = "",
                    tools = emptyList(),
                    startedAt = 0L,
                    step = 0,
                    stepLabel = null,
                    progressLine = null,
                    finished = true,
                    // Cancelling the HTTP call surfaces as an IOException. A stop the user
                    // pressed themselves must never be reported as a network failure.
                    error = if (wasStopped) null else current.error,
                    stoppedByUser = wasStopped,
                )
                // Taking the next turn shares this lock with send(), so a message typed in
                // this exact moment is either already visible or queued, never lost.
                next = queue(sessionId).poll()
            }
            persistQueues()
            if (activeRuns == 0) stopService = true
        }
        if (next != null) {
            // Continue straight into the queued turn; the service keeps running.
            start(
                sessionId = sessionId,
                userText = next.text,
                attachments = next.attachments,
                mode = next.mode,
                rules = next.rules,
            )
        } else if (stopService) {
            RunService.stop(context, sessionId)
        }
    }

    /**
     * The text a model sees for the attachments of one message: a description of every file
     * and, for documents, the first few thousand characters so it can answer at once.
     *
     * The stored message keeps only the visible text; this is rebuilt at request time, so a
     * model change from one turn to the next gets the right note.
     */
    internal fun buildAttachmentNotes(
        attachments: List<app.pocketkoan.files.StoredAttachment>,
        root: java.io.File,
        supportsImages: Boolean,
    ): String {
        if (attachments.isEmpty()) return ""
        val notes = attachments.sortedBy { it.order }.joinToString("\n\n") { stored ->
            val attachment = app.pocketkoan.files.Attachment(
                relativePath = stored.path,
                name = stored.name,
                mime = stored.mime,
                size = stored.size,
            )
            val file = java.io.File(root, attachment.relativePath)
            val size = app.pocketkoan.files.ProjectFiles.formatSize(attachment.size)
            val header = when {
                attachment.isImage && supportsImages ->
                    context.getString(app.pocketkoan.R.string.attachment_image_note, attachment.relativePath)
                attachment.isImage ->
                    context.getString(
                        app.pocketkoan.R.string.attachment_image_note,
                        attachment.relativePath,
                    ) + " " + context.getString(app.pocketkoan.R.string.attachment_image_no_vision)
                else ->
                    context.getString(
                        app.pocketkoan.R.string.attachment_note,
                        attachment.relativePath,
                        size,
                    )
            }

            val excerpt = app.pocketkoan.files.AttachmentStore
                .textExcerpt(file, attachment)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

            if (excerpt == null) {
                header
            } else {
                "$header\n\n```\n$excerpt\n```"
            }
        }
        return notes
    }

/** The mode and project rules a run was started with. */
private data class RunOptions(val mode: AgentMode, val rules: String?)


}
