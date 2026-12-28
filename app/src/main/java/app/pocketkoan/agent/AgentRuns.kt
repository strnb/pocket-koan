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

    /** Monotonic lease for RunService: a late FINISH of an old run cannot match a new one. */
    private var nextRunToken = 1L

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
                        rules = turn.rules,
                        forceVision = turn.forceVision,
                        interaction = turn.interaction,
                        sentAt = turn.sentAt,
                        stepLimit = turn.stepLimit,
                        model = turn.model,
                        networkEnabled = turn.networkEnabled,
                        toolAccess = turn.toolAccess,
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
                    synchronized(lock) { pumpNextLocked() }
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
        synchronized(lock) { pumpNextLocked(retryStalled = true) }
    }

    fun removeQueued(sessionId: String, id: Int) {
        synchronized(lock) {
            val queue = queue(sessionId)
            queue.remove(id)
            persistQueues()
            // A queue left waiting by a failed start resumes on this explicit change.
            if (queue.size > 0) pumpNextLocked(retryStalled = true)
        }
    }

    /** Raises a waiting turn one place; the scheduler follows the shown order. */
    fun moveQueuedUp(sessionId: String, id: Int) {
        synchronized(lock) {
            if (queue(sessionId).moveUp(id)) persistQueues()
        }
    }

    private fun mutableState(sessionId: String): MutableStateFlow<RunState> = synchronized(lock) {
        states.getOrPut(sessionId) { MutableStateFlow(RunState()) }
    }

    /**
     * One model run at a time for the whole app: a single user on one phone cannot watch
     * two answers at once, and two runs in one project would edit the same files and undo
     * snapshots concurrently. Messages sent while any run is active wait in their chat's
     * queue; [pumpNextLocked] starts the oldest waiting chat once the run ends.
     *
     * Caller must hold [lock]. A live job counts even while its final state is unwinding.
     */
    private fun isBusyLocked(): Boolean = jobs.isNotEmpty()

    /**
     * Starts the head of the first waiting chat if nothing is running anywhere. Caller
     * must hold [lock]. The queue that was filled first goes first (insertion order of
     * [queues]); a head whose start fails (missing key/model) stays queued. Returns true
     * when a run was actually started.
     */
    private fun pumpNextLocked(retryStalled: Boolean = false): Boolean {
        if (isBusyLocked()) return false
        // Oldest waiting message first, across all chats, by the time it was sent. The map
        // itself is only in first-touch order because the UI asks for each chat's queue.
        val (sessionId, next) = nextQueuedTurn(queues, stalledQueues, retryStalled) ?: return false
        if (retryStalled) stalledQueues.remove(sessionId)
        return startLocked(
            sessionId = sessionId,
            userText = next.text,
            attachments = next.attachments,
            stepLimit = next.stepLimit,
            rules = next.rules,
            forceVision = next.forceVision,
            interaction = next.interaction,
            queuedId = next.id,
            sentAt = next.sentAt,
            model = next.model,
            networkEnabled = next.networkEnabled,
            toolAccess = next.toolAccess,
        )
    }

    fun send(
        sessionId: String,
        text: String,
        attachments: List<Attachment> = emptyList(),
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
        /** Step budget chosen at send time; 0 means unlimited. Snapshotted with the turn. */
        stepLimit: Int = settings.agentStepLimit,
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return false
        synchronized(lock) {
            val queue = queue(sessionId)
            // A run in flight (or still unwinding), or an older turn already waiting after
            // a restore or failed start: append so the order stays FIFO. The check, the add
            // and the pump share the lock with finishRun, so nothing can jump the queue.
            // The turn carries the mode, rules, vision choice and step budget it was typed
            // under; it must not overwrite lastRunOptions, though: Retry still belongs to
            // the run on screen, not to the message waiting behind it.
            if (isBusyLocked() || queues.values.any { it.peek() != null }) {
                queue.add(
                    trimmed, attachments, rules, forceVision, interaction, sentAt, stepLimit,
                    // Choices made at send time travel with the queued turn: the question is
                    // answered by the model that was selected then, with the network switch
                    // and access level the user had given it.
                    model = settings.model,
                    networkEnabled = settings.networkToolsEnabled,
                    toolAccess = settings.toolAccess,
                )
                persistQueues(onSaved = onQueued)
                if (!isBusyLocked()) pumpNextLocked(retryStalled = true)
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
                rules = rules,
                forceVision = forceVision,
                onStored = onStored,
                interaction = interaction,
                sentAt = sentAt,
                stepLimit = stepLimit,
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
     * [choice] is the mode, rules and step limit currently shown on the screen: Retry and
     * Edit must follow what the user sees now, not a stale snapshot of the previous run.
     * Without a choice (a shared text starting a run) the current settings are used. The
     * vision choice ("try sending images anyway") is part of the previous run and reused
     * here, so a retry after an error still sends the photos the user agreed to send.
     *
     * Returns false when nothing could start: another chat is still answering, or a key,
     * model or queued file is missing.
     */
    fun retry(sessionId: String, choice: TurnChoice? = null): Boolean {
        synchronized(lock) {
            if (isBusyLocked()) return false
            val options = lastRunOptions[sessionId]
            return startLocked(
                sessionId = sessionId,
                userText = null,
                rules = if (choice != null) choice.rules else options?.rules,
                interaction = choice?.interaction ?: settings.interactionMode,
                stepLimit = choice?.stepLimit ?: options?.stepLimit ?: settings.agentStepLimit,
                forceVision = options?.forceVision ?: false,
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
                states[sessionId]?.let { flow ->
                    if (flow.value.running) flow.value = flow.value.copy(phase = RunPhase.STOPPING)
                }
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
        rules: String? = null,
        forceVision: Boolean = false,
        onStored: (() -> Unit)? = null,
        queuedId: Int? = null,
        interaction: InteractionMode = InteractionMode.WORK,
        sentAt: Long = System.currentTimeMillis(),
        stepLimit: Int = settings.agentStepLimit,
        /** Model/network/access snapshots for a turn taken from the queue; null = current. */
        model: String? = null,
        networkEnabled: Boolean? = null,
        toolAccess: ToolAccess? = null,
    ): Boolean {
        if (isBusyLocked()) {
            // Racing with the start of another run: hold the text rather than lose it. A
            // queued turn is already in the queue; it simply waits for the next pump.
            if (userText != null && queuedId == null) {
                queue(sessionId).add(
                    userText, attachments, rules, forceVision, interaction, sentAt, stepLimit,
                    model = model ?: settings.model,
                    networkEnabled = networkEnabled ?: settings.networkToolsEnabled,
                    toolAccess = toolAccess ?: settings.toolAccess,
                )
                persistQueues()
            }
            return true
        }
        val requestedModel: String? = model
        val modelId: String = if (requestedModel != null && requestedModel.isNotBlank()) {
            requestedModel
        } else {
            settings.model
        }
        val state = mutableState(sessionId)
        if (modelId.isBlank()) {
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
            if (isBusyLocked()) {
                // Another run (possibly in another chat) started in the gap between the
                // checks; queue instead of dropping the turn.
                if (userText != null && queuedId == null) {
                    queue(sessionId).add(
                        userText, attachments, rules, forceVision, interaction, sentAt, stepLimit,
                        model = model ?: settings.model,
                        networkEnabled = networkEnabled ?: settings.networkToolsEnabled,
                        toolAccess = toolAccess ?: settings.toolAccess,
                    )
                    persistQueues()
                }
                return true
            }
            // Only a turn that really starts defines what Retry and Edit will replay.
            lastRunOptions[sessionId] = RunOptions(rules, interaction, stepLimit, forceVision)
            val now = System.currentTimeMillis()
            state.value = RunState(
                running = true,
                startedAt = now,
                stepLimit = stepLimit,
                phase = RunPhase.THINKING,
                lastEventAt = now,
                stepStartedAt = now,
            )
            // The settings this run works with. A turn taken from the queue carries the
            // snapshot from the moment the user pressed Send; a fresh turn uses the
            // current settings. Later tightenings still apply live (see toolAccessNow and
            // networkNow passed to AgentLoop), so revoking is immediate and granting is
            // limited to the next message.
            val runNetwork = networkEnabled ?: settings.networkToolsEnabled
            val runAccess = toolAccess ?: settings.toolAccess
            // Python is captured when the run starts; disabling it in Settings takes
            // effect on the next step, enabling it only with a new run.
            val runPython = settings.pythonEnabled
            val runToken = nextRunToken++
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
                        runToken,
                    )
                }
            }

            lateinit var job: Job
            job = scope.launch {
                val liveText = StringBuilder()
                var emitted = 0
                // Telemetry of this run: the clock of the last redraw (to throttle text but
                // not the heartbeat) and the token totals the provider reported.
                var lastPushAt = 0L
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
                    // takes effect on the very next answer, and the same flag decides
                    // whether the save_memory tool is offered to the model.
                    val memoryOn = settings.isMemoryOn(sessionId)
                    val memory = withContext(Dispatchers.IO) {
                        ProjectMemory.read(root, memoryOn)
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
                    val supportsImages = forceVision || modelSupportsImages(modelId)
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
                        model = modelId,
                        modelInfo = modelInfo(modelId),
                        contextTokens = contextTokens(modelId),
                        reasoningEffort = settings.reasoningEffort(modelId),
                        networkToolsEnabled = runNetwork,
                        imageMaxSide = app.pocketkoan.files.AttachmentPolicy.IMAGE_MAX_SIDE,
                        imageQuality = app.pocketkoan.files.AttachmentPolicy.IMAGE_QUALITY,
                        projectRules = rules,
                        attachmentNotes = { list ->
                            buildAttachmentNotes(list, root, supportsImages, interaction)
                        },
                        // Read on every run, not once per chat: notes written by the last
                        // answer must be visible to the next one.
                        memory = memory?.let { it as? Memory.Text }?.body,
                        memoryTruncated = (memory as? Memory.Text)?.truncated == true,
                        memoryUpdated = memoryUpdated,
                        toolAccess = runAccess,
                        interaction = interaction,
                        forceVision = forceVision,
                        maxSteps = stepLimit,
                        memoryEnabled = memoryOn,
                        // Restrictions apply immediately: lowering the access level or turning
                        // the network off mid-run removes those tools at the very next step.
                        toolAccessNow = { minOf(runAccess, settings.toolAccess) },
                        networkNow = { settings.networkToolsEnabled },
                        pythonNow = { runPython && settings.pythonEnabled },
                    ).collect { event ->
                        when (event) {
                            // A new model step has no tool yet: fall back to the step number
                            // instead of leaving the previous tool in the notification.
                            is AgentEvent.StepStarted -> {
                                val now = System.currentTimeMillis()
                                // Each step's narration is stored by AgentLoop before the next
                                // step begins, so the live buffer starts empty again: only the
                                // text of this step is streamed into the bubble.
                                liveText.clear()
                                emitted = 0
                                state.value = state.value.copy(
                                    streaming = "",
                                    step = event.step,
                                    stepLimit = event.maxSteps,
                                    stepLabel = null,
                                    progressLine = null,
                                    phase = RunPhase.THINKING,
                                    lastEventAt = now,
                                    stepStartedAt = now,
                                    firstTokenAt = 0L,
                                    streamedChars = 0,
                                    toolStartedAt = 0L,
                                )
                            }
                            is AgentEvent.Text -> {
                                val now = System.currentTimeMillis()
                                liveText.append(event.delta)
                                val current = state.value
                                val firstTokenAt = if (current.firstTokenAt > 0L) {
                                    current.firstTokenAt
                                } else {
                                    now
                                }
                                // Redraw on a growing step instead of every token: a fixed
                                // 64-char step still copies the whole string thousands of
                                // times on a long answer. Time also counts, so a slow stream
                                // still moves the heartbeat and the speed meter.
                                val due = liveText.length - emitted >= maxOf(64, liveText.length / 8) ||
                                    now - lastPushAt >= TEXT_PUSH_MS
                                if (due) {
                                    emitted = liveText.length
                                    lastPushAt = now
                                    state.value = current.copy(
                                        streaming = liveText.toString(),
                                        phase = RunPhase.STREAMING,
                                        lastEventAt = now,
                                        firstTokenAt = firstTokenAt,
                                        streamedChars = liveText.length,
                                    )
                                } else if (current.firstTokenAt == 0L) {
                                    // Even without a text redraw the first token must be
                                    // recorded, or the live speed would start late.
                                    state.value = current.copy(
                                        firstTokenAt = firstTokenAt,
                                    )
                                }
                            }
                            is AgentEvent.ToolStarted -> {
                                val now = System.currentTimeMillis()
                                // The step's text is already stored by AgentLoop (this event
                                // follows its insert); just flush the bubble before the swap.
                                if (liveText.isNotEmpty()) {
                                    state.value = state.value.copy(streaming = liveText.toString())
                                }
                                liveText.clear()
                                emitted = 0
                                state.value = state.value.copy(
                                    streaming = "",
                                    stepLabel = toolDisplayName(event.name),
                                    progressLine = null,
                                    phase = RunPhase.TOOL,
                                    lastEventAt = now,
                                    toolStartedAt = now,
                                    tools = state.value.tools + ToolRun(
                                        id = event.id,
                                        name = event.name,
                                        arguments = event.arguments,
                                        status = ToolRun.ToolStatus.RUNNING,
                                        startedAt = now,
                                    ),
                                )
                            }
                            is AgentEvent.ToolProgress -> {
                                // The first line for a tool repeats its step label; skip it.
                                val current = state.value
                                if (event.line.isNotBlank() && event.line != current.stepLabel) {
                                    state.value = current.copy(
                                        progressLine = event.line,
                                        lastEventAt = System.currentTimeMillis(),
                                    )
                                }
                            }
                            is AgentEvent.ToolFinished -> {
                                val now = System.currentTimeMillis()
                                state.value = state.value.copy(
                                    phase = RunPhase.THINKING,
                                    lastEventAt = now,
                                    toolStartedAt = 0L,
                                    tools = state.value.tools.map { tool ->
                                        if (tool.id == event.id) {
                                            tool.copy(
                                                status = if (event.ok) {
                                                    ToolRun.ToolStatus.DONE
                                                } else {
                                                    ToolRun.ToolStatus.FAILED
                                                },
                                                output = event.outputPreview,
                                                durationMs = if (tool.startedAt > 0L) {
                                                    (now - tool.startedAt).coerceAtLeast(0L)
                                                } else {
                                                    0L
                                                },
                                            )
                                        } else {
                                            tool
                                        }
                                    },
                                )
                            }
                            is AgentEvent.Failed -> {
                                // A late failure after Stop is just the cancelled call
                                // unwinding; it must not replace "Stopped" with a red card.
                                if (job.isActive) {
                                    state.value = state.value.copy(
                                        error = RunFailure.Api(event.error),
                                        lastEventAt = System.currentTimeMillis(),
                                    )
                                    val api = (event.error as? RunError.Api)?.exception
                                    // A model can disappear from the plan: refresh the catalog.
                                    if (api?.kind() == ApiErrorKind.NOT_FOUND) {
                                        runCatching { onModelMissing() }
                                    }
                                }
                            }
                            is AgentEvent.Usage -> {
                                // The final usage arrives with the last chunk; the run no
                                // longer keeps token totals: it would only copy them.
                                val now = System.currentTimeMillis()
                                val current = state.value
                                // Push the tail that the throttle held back too: without it
                                // the bubble sat on an old snapshot until the stored message
                                // replaced it, looking like a stalled stream.
                                if (liveText.length > emitted) {
                                    emitted = liveText.length
                                    lastPushAt = now
                                    state.value = current.copy(
                                        streaming = liveText.toString(),
                                        phase = RunPhase.STREAMING,
                                        lastEventAt = now,
                                        firstTokenAt = if (current.firstTokenAt > 0L) {
                                            current.firstTokenAt
                                        } else {
                                            now
                                        },
                                        streamedChars = liveText.length,
                                    )
                                } else {
                                    state.value = current.copy(lastEventAt = now)
                                }
                            }
                            is AgentEvent.Done -> {
                                val now = System.currentTimeMillis()
                                val current = state.value
                                if (liveText.length > emitted) {
                                    emitted = liveText.length
                                    lastPushAt = now
                                    state.value = current.copy(
                                        streaming = liveText.toString(),
                                        phase = RunPhase.STREAMING,
                                        lastEventAt = now,
                                        streamedChars = liveText.length,
                                    )
                                } else {
                                    state.value = current.copy(lastEventAt = now)
                                }
                            }
                            is AgentEvent.EmptyResponse -> {
                                state.value = state.value.copy(
                                    error = RunFailure.Local(LocalReason.EMPTY_RESPONSE),
                                    lastEventAt = System.currentTimeMillis(),
                                )
                            }
                            is AgentEvent.ToolCallBlocked -> {
                                state.value = state.value.copy(
                                    error = RunFailure.Local(LocalReason.TOOLS_OFF_IN_CHAT),
                                    lastEventAt = System.currentTimeMillis(),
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
            job.invokeOnCompletion { finishRun(sessionId, job, runToken) }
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
    private fun finishRun(sessionId: String, job: Job, runToken: Long) {
        var nextStarted = false
        synchronized(lock) {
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
                    stepLimit = 0,
                    stepLabel = null,
                    progressLine = null,
                    finished = true,
                    // Telemetry belongs to the live run; the answer keeps its own timing
                    // in the database, so the finished state starts clean for the next one.
                    phase = RunPhase.THINKING,
                    lastEventAt = 0L,
                    stepStartedAt = 0L,
                    firstTokenAt = 0L,
                    streamedChars = 0,
                    toolStartedAt = 0L,
                    // Cancelling the HTTP call surfaces as an IOException. A stop the user
                    // pressed themselves must never be reported as a network failure.
                    error = if (wasStopped) null else current.error,
                    stoppedByUser = wasStopped,
                )
                // Starting the next turn shares this lock with send() and stop(), so a
                // message typed in this exact moment is either already queued behind the
                // head or starts as the new head; it can neither jump nor duplicate it.
                // A missing key/model or a pre-commit failure leaves the head queued.
                nextStarted = pumpNextLocked()
            }
            persistQueues()
        }
        // RunService tracks the one active run. When the next queued turn started above, a
        // fresh START intent was already sent for it and replaces the session; sending
        // FINISH for the old chat here used to stop the service under the new run. Only
        // when nothing follows is the service told that the work is over. The token
        // keeps this late FINISH from stopping a newer run started in the same chat.
        if (!nextStarted) RunService.stop(context, sessionId, runToken)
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

    /** Rules, interaction, step budget and vision choice of the last started run in a chat. */
    private data class RunOptions(
        val rules: String?,
        val interaction: InteractionMode = InteractionMode.WORK,
        val stepLimit: Int = AgentLoop.DEFAULT_MAX_STEPS,
        val forceVision: Boolean = false,
    )
    /** How often a running stream is pushed to the UI even when little text arrived. */
    private companion object {
        const val TEXT_PUSH_MS = 500L
    }
}

/**
 * The head turn that should run next: the earliest send time across chats, skipping a
 * head that already failed to start until [retryStalled] is true. Pure so the ordering
 * can be unit-tested without Android.
 */
internal fun nextQueuedTurn(
    queues: Map<String, TurnQueue>,
    stalledQueues: Map<String, Int>,
    retryStalled: Boolean = false,
): Pair<String, QueuedTurn>? =
    queues.entries
        .mapNotNull { (sessionId, turnQueue) -> turnQueue.peek()?.let { sessionId to it } }
        .filter { (sessionId, next) -> retryStalled || stalledQueues[sessionId] != next.id }
        .minByOrNull { (_, next) -> next.sentAt.takeIf { it > 0 } ?: 0L }

/**
 * What the composer currently shows. Passed to Retry and Edit so a re-run follows the
 * visible Chat/Work selection, rules and step limit instead of the previous run's options.
 */
data class TurnChoice(
    val rules: String?,
    val interaction: InteractionMode,
    val stepLimit: Int = AgentLoop.DEFAULT_MAX_STEPS,
)
