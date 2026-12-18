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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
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
    /** Used on restart to drop a draft that a restored queued turn already consumed. */
    private val drafts: app.pocketkoan.data.DraftRepository? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val states = mutableMapOf<String, MutableStateFlow<RunState>>()
    private val queues = mutableMapOf<String, TurnQueue>()

    /** Mode and rules of the last turn per chat, so a retry reuses them. */
    private val lastRunOptions = mutableMapOf<String, RunOptions>()

    /** Restored queue heads that failed before their user row was stored; wait for a user action. */
    private val stalledQueues = mutableMapOf<String, Int>()

    private var activeRuns = 0

    /** One writer drains this in call order, so an older snapshot can never win a race. */
    private val persistRequests = Channel<PersistRequest>(Channel.UNLIMITED)

    init {
        // Restore what was queued before the process died. A queued turn is a message the
        // user already pressed Send on; losing it was the worst kind of silent loss.
        val restored = queueStore?.load().orEmpty()
        synchronized(lock) {
            restored.forEach { (sessionId, turns) ->
                val queue = queue(sessionId)
                turns.forEach { turn ->
                    queue.add(
                        text = turn.text,
                        attachments = turn.attachments,
                        mode = turn.mode,
                        rules = turn.rules,
                        forceVision = turn.forceVision,
                        interaction = turn.interaction,
                        sentAt = turn.sentAt,
                    )
                    // The queue entry is durable, so its draft is spent. A crash between
                    // the queue write and the draft delete used to bring the sent text
                    // back into the composer after restart; delete only older drafts,
                    // never one saved after the send. Enqueued before any UI read.
                    if (turn.sentAt > 0) drafts?.clearIfNotNewerThan(sessionId, turn.sentAt)
                }
            }
        }
        if (queueStore != null) {
            scope.launch(Dispatchers.IO) {
                for (request in persistRequests) {
                    val saved = runCatching { queueStore.save(request.snapshot) }.getOrDefault(false)
                    // The draft is cleared only once the queue entry really reached the disk.
                    if (saved) runCatching { request.onSaved?.invoke() }
                }
            }
            // A restored turn was already sent by the user: start it without waiting for
            // another message or the next app launch. Off the constructor thread; a missing
            // key or model leaves it queued instead of dropping it.
            if (restored.isNotEmpty()) {
                scope.launch {
                    restored.keys.forEach { sessionId ->
                        synchronized(lock) { pumpLocked(sessionId) }
                    }
                }
            }
        }
    }

    /** A snapshot to write and an optional action to run after it is durably on disk. */
    private data class PersistRequest(
        val snapshot: Map<String, List<QueuedTurn>>,
        val onSaved: (() -> Unit)? = null,
    )

    /**
     * Writes the queues to disk after every change. Cheap: one small file. Caller must hold
     * [lock], so the snapshots are queued in exactly the order the queues changed.
     */
    private fun persistQueues(onSaved: (() -> Unit)? = null) {
        if (queueStore == null) {
            // No disk queue in unit tests: the turn is "durable" immediately.
            onSaved?.invoke()
            return
        }
        val snapshot = queues.mapValues { (_, turnQueue) -> turnQueue.state().value }
        persistRequests.trySend(PersistRequest(snapshot, onSaved))
    }

    fun state(sessionId: String): StateFlow<RunState> = mutableState(sessionId)

    private fun queue(sessionId: String): TurnQueue = synchronized(lock) {
        queues.getOrPut(sessionId) { TurnQueue() }
    }

    /** Messages typed while a run is active, in the order they will be sent. */
    fun queued(sessionId: String): StateFlow<List<QueuedTurn>> = queue(sessionId).state()

    /**
     * Retries the oldest queued turn when this chat is idle. Used after a start that could
     * not run (no key/model) and whenever the chat is opened, so a restored queue resumes
     * as soon as the session can run; a still-missing key just leaves it queued.
     */
    fun resumeQueued(sessionId: String) {
        synchronized(lock) { pumpLocked(sessionId, retryStalled = true) }
    }

    fun removeQueued(sessionId: String, id: Int) {
        synchronized(lock) {
            val queue = queue(sessionId)
            queue.remove(id)
            persistQueues()
            // A queue left waiting by a failed start resumes on this explicit change.
            if (queue.size > 0) pumpLocked(sessionId, retryStalled = true)
        }
    }

    private fun mutableState(sessionId: String): MutableStateFlow<RunState> = synchronized(lock) {
        states.getOrPut(sessionId) { MutableStateFlow(RunState()) }
    }

    /** Caller must hold [lock]. A live job counts even while its final state is unwinding. */
    private fun isBusyLocked(sessionId: String): Boolean =
        mutableState(sessionId).value.running || jobs[sessionId]?.isActive == true

    /**
     * Starts the oldest queued turn if this chat is idle. Caller must hold [lock], so a
     * concurrent `send` either sees the new run or appends behind the head, never jumps it.
     * Returns false when nothing was started; the head stays queued then.
     */
    private fun pumpLocked(sessionId: String, retryStalled: Boolean = false): Boolean {
        if (isBusyLocked(sessionId)) return false
        val next = queue(sessionId).peek() ?: return false
        if (!retryStalled && stalledQueues[sessionId] == next.id) return false
        if (retryStalled) stalledQueues.remove(sessionId)
        return startLocked(
            sessionId = sessionId,
            userText = next.text,
            attachments = next.attachments,
            mode = next.mode,
            rules = next.rules,
            forceVision = next.forceVision,
            interaction = next.interaction,
            queuedId = next.id,
            sentAt = next.sentAt,
        )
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
        /**
         * Runs once a turn that had to wait is durably in the queue file (or at once when
         * there is no disk queue). The draft of a queued turn is cleared from here, so it
         * cannot come back into the composer while the message sits in the queue.
         */
        onQueued: (() -> Unit)? = null,
        /** Chat or Work snapshot the turn will run with if it has to wait in the queue. */
        interaction: InteractionMode = InteractionMode.WORK,
        /** Wall-clock Send time, kept with a queued copy to clear a surviving stale draft. */
        sentAt: Long = System.currentTimeMillis(),
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return false
        synchronized(lock) {
            val queue = queue(sessionId)
            // A run in flight (or still unwinding), or an older turn already waiting after
            // a restore or failed start: append so the order stays FIFO. The check, the add
            // and the pump share the lock with finishRun, so nothing can jump the queue.
            // The turn carries the mode, rules and vision choice it was typed under; it
            // must not overwrite lastRunOptions, though: Retry still belongs to the run on
            // screen, not to the message waiting behind it.
            if (isBusyLocked(sessionId) || queue.size > 0) {
                queue.add(trimmed, attachments, mode, rules, forceVision, interaction, sentAt)
                persistQueues(onSaved = onQueued)
                if (!isBusyLocked(sessionId)) pumpLocked(sessionId, retryStalled = true)
                // The turn is queued (or already started by the pump above); the screen may
                // clear. A failed start of the older head does not lose this new turn.
                return true
            }
            // A missing key or model makes `startLocked` return without saving anything; the
            // caller needs to know so the typed text is not lost.
            return startLocked(
                sessionId = sessionId,
                userText = trimmed,
                attachments = attachments,
                mode = mode,
                rules = rules,
                forceVision = forceVision,
                onStored = onStored,
                interaction = interaction,
                sentAt = sentAt,
            )
        }
    }

    /**
     * Runs the stored history without adding a message: used when the question is already
     * in the database, e.g. a shared text or a retry.
     */
    fun startStored(sessionId: String) = retry(sessionId)

    /**
     * Re-runs the stored history. The user's last message is already in the database.
     *
     * [choice] is the mode, rules and interaction currently shown on the screen: Retry and
     * Edit must follow what the user sees now, not a stale snapshot of the previous run
     * (which could give tools to a Chat or hide them in Work after switching). Without a
     * choice, e.g. a shared text starting a run, the previous turn's options are reused.
     */
    fun retry(sessionId: String, choice: TurnChoice? = null) {
        synchronized(lock) {
            val options = lastRunOptions[sessionId]
            // Without an explicit choice (a shared text, or a caller that did not pass the
            // composer state) the current settings win over a stale previous run: a
            // stored-history run must never fall back to Work/Build behind a Chat label.
            startLocked(
                sessionId = sessionId,
                userText = null,
                mode = choice?.mode ?: settings.agentMode,
                rules = if (choice != null) choice.rules else options?.rules,
                interaction = choice?.interaction ?: settings.interactionMode,
            )
        }
    }

    /** Chats the user stopped themselves, so the screen can show "Stopped", not "crashed". */
    private val stopRequested = mutableSetOf<String>()

    fun stop(sessionId: String) {
        synchronized(lock) {
            // Stop cancels the queue too: keeping it would surprise the user with a turn
            // they thought they had cancelled.
            queue(sessionId).clear()
            stalledQueues.remove(sessionId)
            persistQueues()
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

    /**
     * Claims the chat for one run and launches it. Caller must hold [lock].
     *
     * [queuedId] marks a turn taken from the queue by [pumpLocked]: it stays at the head of
     * the queue until its user row is committed, then the job removes it. A crash in
     * between repeats the turn on restart rather than losing it.
     */
    private fun startLocked(
        sessionId: String,
        userText: String?,
        attachments: List<Attachment> = emptyList(),
        mode: AgentMode = AgentMode.BUILD,
        rules: String? = null,
        forceVision: Boolean = false,
        onStored: (() -> Unit)? = null,
        queuedId: Int? = null,
        interaction: InteractionMode = InteractionMode.WORK,
        sentAt: Long = System.currentTimeMillis(),
    ): Boolean {
        if (isBusyLocked(sessionId)) {
            // Racing with the end of a run: hold the text rather than lose it. A queued
            // turn is already in the queue; it simply waits for the next pump.
            if (userText != null && queuedId == null) {
                queue(sessionId).add(
                    userText, attachments, mode, rules, forceVision, interaction, sentAt,
                )
                persistQueues()
            }
            return true
        }
        val model = settings.model
        val state = mutableState(sessionId)
        if (model.isBlank()) {
            state.value = RunState(error = RunFailure.Local(LocalReason.NO_MODEL), finished = true)
            return false
        }
        // Check the key before anything is stored: the caller keeps the typed text when
        // this returns false, so a turn that cannot run must not leave a question in the
        // history with no answer behind it. For a queued turn the head simply stays queued.
        val apiKey = secrets.load(settings.keySlot())
        if (apiKey.isNullOrBlank()) {
            state.value = RunState(error = RunFailure.Local(LocalReason.NO_KEY), finished = true)
            return false
        }

        synchronized(lock) {
            if (jobs[sessionId]?.isActive == true) {
                // The previous turn is still unwinding; queue instead of dropping it.
                if (userText != null && queuedId == null) {
                    queue(sessionId).add(
                        userText,
                        attachments,
                        mode,
                        rules,
                        forceVision,
                        interaction,
                        sentAt,
                    )
                    persistQueues()
                }
                return true
            }
            // Only a turn that really starts defines what Retry will replay.
            lastRunOptions[sessionId] = RunOptions(mode, rules, interaction)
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
                val liveText = StringBuilder()
                var emitted = 0
                // A turn taken from the queue stays at its head until its user row is in
                // the database, so a crash before that point repeats it instead of losing it.
                var queuedPending = queuedId
                try {
                    val session = sessions.get(sessionId)
                    if (session == null) {
                        // The chat was deleted while the turn waited: drop it rather than
                        // retry a missing session forever.
                        queuedPending?.let { id ->
                            queuedPending = null
                            dropQueuedTurn(sessionId, id)
                        }
                        return@launch
                    }
                    val project = projects.get(session.projectId)
                    if (project == null) {
                        queuedPending?.let { id ->
                            queuedPending = null
                            dropQueuedTurn(sessionId, id)
                        }
                        return@launch
                    }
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
                        queuedPending?.let { id ->
                            queuedPending = null
                            queuedTurnStored(sessionId, id)
                        }
                        // The row is committed; only now is it safe to drop the draft.
                        runCatching { onStored?.invoke() }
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
                        attachmentNotes = { list ->
                            buildAttachmentNotes(list, root, supportsImages, interaction)
                        },
                        // Read on every run, not once per chat: notes written by the last
                        // answer must be visible to the next one.
                        memory = memory?.let { it as? Memory.Text }?.body,
                        memoryTruncated = (memory as? Memory.Text)?.truncated == true,
                        memoryUpdated = memoryUpdated,
                        toolAccess = settings.toolAccess,
                        interaction = interaction,
                        forceVision = forceVision,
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
                                // The step's text is already stored by AgentLoop (this event
                                // follows its insert); just flush the bubble before the swap.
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
                                // Push the tail that the throttle held back: without this the
                                // bubble sat on an old snapshot until the stored message
                                // replaced it, which looks like a stalled stream.
                                if (liveText.length > emitted) {
                                    emitted = liveText.length
                                    state.value = state.value.copy(streaming = liveText.toString())
                                }
                            }
                            is AgentEvent.EmptyResponse -> {
                                state.value = state.value.copy(
                                    error = RunFailure.Local(LocalReason.EMPTY_RESPONSE),
                                )
                            }
                            is AgentEvent.ToolCallBlocked -> {
                                state.value = state.value.copy(
                                    error = RunFailure.Local(LocalReason.TOOLS_OFF_IN_CHAT),
                                )
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    // Failing before the row was stored leaves a queued turn at the head,
                    // but it must wait for a new user action instead of respawning forever.
                    queuedPending?.let { stallQueuedTurn(sessionId, it) }
                    // Cancelling the OkHttp call surfaces as IOException, not
                    // CancellationException. Only a job that is still live may report it:
                    // after Stop the same IOException is just the cancelled call unwinding.
                    if (job.isActive) {
                        state.value = state.value.copy(error = RunFailure.Unexpected(failure))
                    }
                }
                // Partial text of a stopped or failed stream is saved by AgentLoop itself,
                // non-cancellably, right after the stream loop. AgentRuns no longer guesses
                // from events whether the final answer made it to the database.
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
                // Starting the next turn shares this lock with send() and stop(), so a
                // message typed in this exact moment is either already queued behind the
                // head or starts as the new head; it can neither jump nor duplicate it.
                // A missing key/model or a pre-commit failure leaves the head queued.
                pumpLocked(sessionId)
            }
            persistQueues()
        }
        // Every finished chat reports to RunService: it checks this session's start
        // time for a completion notification and keeps the service up while other
        // sessions still run. Sending only when the last run ended lost the earlier
        // chat's notification when two chats ran at once.
        RunService.stop(context, sessionId)
    }

    /** A queued turn's user row is committed: it leaves the queue for good. */
    private fun queuedTurnStored(sessionId: String, id: Int) {
        synchronized(lock) {
            queue(sessionId).remove(id)
            persistQueues()
        }
    }

    /** A queued turn points at a chat or project that no longer exists. */
    private fun dropQueuedTurn(sessionId: String, id: Int) {
        synchronized(lock) {
            queue(sessionId).remove(id)
            if (stalledQueues[sessionId] == id) stalledQueues.remove(sessionId)
            persistQueues()
        }
    }

    /** Keeps a turn queued after a failure before commit, without an automatic retry loop. */
    private fun stallQueuedTurn(sessionId: String, id: Int) {
        synchronized(lock) {
            if (queue(sessionId).state().value.any { it.id == id }) {
                stalledQueues[sessionId] = id
            }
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
        interaction: InteractionMode = InteractionMode.WORK,
    ): String {
        if (attachments.isEmpty()) return ""
        val chat = interaction == InteractionMode.CHAT
        val notes = attachments.sortedBy { it.order }.joinToString("\n\n") { stored ->
            val attachment = app.pocketkoan.files.Attachment(
                relativePath = stored.path,
                name = stored.name,
                mime = stored.mime,
                size = stored.size,
            )
            val file = java.io.File(root, attachment.relativePath)
            val size = app.pocketkoan.files.ProjectFiles.formatSize(attachment.size)
            val isImage = attachment.isImage
            val excerpt = if (isImage) {
                null
            } else {
                app.pocketkoan.files.AttachmentStore
                    .textExcerpt(file, attachment)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
            val header = when {
                isImage && supportsImages ->
                    context.getString(app.pocketkoan.R.string.attachment_image_note, attachment.relativePath)
                isImage ->
                    context.getString(
                        app.pocketkoan.R.string.attachment_image_note,
                        attachment.relativePath,
                    ) + " " + context.getString(app.pocketkoan.R.string.attachment_image_no_vision)
                chat -> context.getString(
                    // Chat has no read_file: the old note told the model to call a tool it
                    // does not have, and the prompt told it not to pretend such calls.
                    if (excerpt == null) {
                        app.pocketkoan.R.string.attachment_note_chat
                    } else {
                        app.pocketkoan.R.string.attachment_note_chat_excerpt
                    },
                    attachment.relativePath,
                    size,
                )
                else ->
                    context.getString(
                        app.pocketkoan.R.string.attachment_note,
                        attachment.relativePath,
                        size,
                    )
            }

            if (excerpt == null) {
                header
            } else {
                "$header\n\n```\n$excerpt\n```"
            }
        }
        return notes
    }

    /** The mode, project rules and interaction a run was started with. */
    private data class RunOptions(
        val mode: AgentMode,
        val rules: String?,
        val interaction: InteractionMode = InteractionMode.WORK,
    )
}

/**
 * What the composer currently shows. Passed to Retry and Edit so a re-run follows the
 * visible Chat/Work and Plan/Build selection instead of the previous run's options.
 */
data class TurnChoice(
    val mode: AgentMode,
    val rules: String?,
    val interaction: InteractionMode,
)
