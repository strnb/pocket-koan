package app.pocketkoan.agent

import app.pocketkoan.api.ApiErrorKind
import app.pocketkoan.api.kind
import app.pocketkoan.data.ProjectRepository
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
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val states = mutableMapOf<String, MutableStateFlow<RunState>>()
    private val queues = mutableMapOf<String, TurnQueue>()

    /** Mode and rules of the last turn per chat, so a retry reuses them. */
    private val lastRunOptions = mutableMapOf<String, RunOptions>()

    private var activeRuns = 0

    fun state(sessionId: String): StateFlow<RunState> = mutableState(sessionId)

    private fun queue(sessionId: String): TurnQueue = synchronized(lock) {
        queues.getOrPut(sessionId) { TurnQueue() }
    }

    /** Messages typed while a run is active, in the order they will be sent. */
    fun queued(sessionId: String): StateFlow<List<QueuedTurn>> = queue(sessionId).state()

    fun removeQueued(sessionId: String, id: Int) = queue(sessionId).remove(id)

    private fun mutableState(sessionId: String): MutableStateFlow<RunState> = synchronized(lock) {
        states.getOrPut(sessionId) { MutableStateFlow(RunState()) }
    }

    fun send(
        sessionId: String,
        text: String,
        attachments: List<Attachment> = emptyList(),
        mode: AgentMode = AgentMode.BUILD,
        rules: String? = null,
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
                queue(sessionId).add(trimmed, attachments, mode, rules)
                lastRunOptions[sessionId] = RunOptions(mode, rules)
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
        )
    }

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

    fun stop(sessionId: String) {
        // Stop cancels the queue too: keeping it would surprise the user with a turn
        // they thought they had cancelled.
        queue(sessionId).clear()
        synchronized(lock) { jobs[sessionId]?.cancel() }
        // `running` clears when the coroutine unwinds, so the partial answer is saved first.
    }

    private val jobs = mutableMapOf<String, Job>()

    private fun start(
        sessionId: String,
        userText: String?,
        attachments: List<Attachment> = emptyList(),
        mode: AgentMode = AgentMode.BUILD,
        rules: String? = null,
    ): Boolean {
        synchronized(lock) { lastRunOptions[sessionId] = RunOptions(mode, rules) }
        val model = settings.model
        val state = mutableState(sessionId)
        if (state.value.running) {
            // Racing with the end of a run: hold the text rather than lose it.
            if (userText != null) queue(sessionId).add(userText, attachments, mode, rules)
            return true
        }

        if (model.isBlank()) {
            state.value = RunState(error = RunFailure.Local(LocalReason.NO_MODEL))
            return false
        }

        synchronized(lock) {
            if (jobs[sessionId]?.isActive == true) {
                // The previous turn is still unwinding; queue instead of dropping it.
                if (userText != null) queue(sessionId).add(userText, attachments, mode, rules)
                return true
            }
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
                    )
                }
            }

            jobs[sessionId] = scope.launch {
                val partial = StringBuilder()
                var persistedByAgent = false
                try {
                    val apiKey = secrets.load(settings.keySlot())
                    if (apiKey.isNullOrBlank()) {
                        state.value = state.value.copy(
                            running = false,
                            error = RunFailure.Local(LocalReason.NO_KEY),
                            startedAt = 0,
                        )
                        return@launch
                    }
                    val session = sessions.get(sessionId) ?: return@launch
                    val project = projects.get(session.projectId) ?: return@launch
                    val root = java.io.File(context.filesDir, "projects/${project.dirName}")
                        .apply { mkdirs() }
                    projects.touch(project.id)

                    // Attachment notes go into the stored message so the history keeps the
                    // context; images are request-only.
                    val supportsImages = modelSupportsImages(model)
                    var images: List<String> = emptyList()
                    if (userText != null) {
                        val content = buildUserContent(userText, attachments, root, supportsImages)
                        sessions.addUserMessage(sessionId, content)
                        images = withContext(Dispatchers.IO) {
                            prepareImages(attachments, root, supportsImages)
                        }
                    }

                    agent.run(
                        sessionId = sessionId,
                        projectRoot = root,
                        apiKey = apiKey,
                        model = model,
                        modelInfo = modelInfo(model),
                        contextTokens = contextTokens(model),
                        reasoningEffort = settings.reasoningEffort(model),
                        imageDataUrls = images,
                        networkToolsEnabled = settings.networkToolsEnabled,
                        mode = mode,
                        projectRules = rules,
                        toolAccess = settings.toolAccess,
                    ).collect { event ->
                        when (event) {
                            is AgentEvent.Text -> {
                                persistedByAgent = false
                                partial.append(event.delta)
                                state.value = state.value.copy(
                                    streaming = state.value.streaming + event.delta,
                                )
                            }
                            is AgentEvent.ToolStarted -> {
                                persistedByAgent = true
                                partial.clear()
                                state.value = state.value.copy(
                                    streaming = "",
                                    tools = state.value.tools + ToolRun(
                                        id = event.id,
                                        name = event.name,
                                        arguments = event.arguments,
                                        status = ToolRun.ToolStatus.RUNNING,
                                    ),
                                )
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
                                state.value = state.value.copy(error = RunFailure.Api(event.error))
                                val api = (event.error as? RunError.Api)?.exception
                                // A model can disappear from the plan: refresh the catalog.
                                if (api?.kind() == ApiErrorKind.NOT_FOUND) {
                                    runCatching { onModelMissing() }
                                }
                            }
                            is AgentEvent.Usage, AgentEvent.Done -> persistedByAgent = true
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    // Cancelling the OkHttp call surfaces as IOException, not CancellationException.
                    if (currentCoroutineContext().isActive) {
                        state.value = state.value.copy(error = RunFailure.Unexpected(failure))
                    }
                } finally {
                    // Losing a long derivation on Stop is worse than keeping an incomplete one.
                    if (!persistedByAgent && partial.isNotBlank()) {
                        withContext(NonCancellable) {
                            sessions.addAssistantMessage(sessionId, partial.toString(), model = model)
                        }
                    }
                    state.value = RunState()
                    // Removing the job and taking the next turn share one lock with send(),
                    // so a message typed in this exact moment is either already visible or
                    // queued for the next turn, never lost.
                    val next = synchronized(lock) {
                        jobs.remove(sessionId)
                        activeRuns = (activeRuns - 1).coerceAtLeast(0)
                        queue(sessionId).poll()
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
                    } else {
                        synchronized(lock) {
                            // A chat that has gone quiet no longer needs any state kept.
                            if (states[sessionId]?.value?.running != true) {
                                states.remove(sessionId)
                                if (queues[sessionId]?.size == 0) queues.remove(sessionId)
                            }
                            if (activeRuns == 0) RunService.stop(context)
                        }
                    }
                }
            }
        }
        return true
    }

    /**
     * Builds the user message: the typed text plus a description of every attachment and,
     * for documents, the first few thousand characters so the model can answer at once.
     */
    internal fun buildUserContent(
        text: String,
        attachments: List<Attachment>,
        root: java.io.File,
        supportsImages: Boolean,
    ): String {
        if (attachments.isEmpty()) return text
        val notes = attachments.joinToString("\n\n") { attachment ->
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
        return if (text.isBlank()) notes else "$text\n\n$notes"
    }

    private fun prepareImages(
        attachments: List<Attachment>,
        root: java.io.File,
        supportsImages: Boolean,
    ): List<String> {
        if (!supportsImages || attachments.isEmpty()) return emptyList()
        val resolved = attachments.map { it to java.io.File(root, it.relativePath) }
        val photos = app.pocketkoan.files.AttachmentStore.imageDataUrls(resolved)
        val pdfPages = resolved
            .filter { it.first.isPdf }
            .flatMap { (_, file) -> app.pocketkoan.files.AttachmentStore.pdfPageDataUrls(file) }
        return (photos + pdfPages).take(MAX_IMAGES)
    }

/** The mode and project rules a run was started with. */
private data class RunOptions(val mode: AgentMode, val rules: String?)

    private companion object {
        const val MAX_IMAGES = 6
    }
}
