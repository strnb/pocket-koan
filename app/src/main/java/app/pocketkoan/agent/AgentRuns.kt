package app.pocketkoan.agent

import app.pocketkoan.api.ApiErrorKind
import app.pocketkoan.api.kind
import app.pocketkoan.data.ProjectRepository
import app.pocketkoan.data.SessionRepository
import app.pocketkoan.data.SettingsStore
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
    private val onModelMissing: suspend () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val states = mutableMapOf<String, MutableStateFlow<RunState>>()
    private var activeRuns = 0

    fun state(sessionId: String): StateFlow<RunState> = mutableState(sessionId)

    private fun mutableState(sessionId: String): MutableStateFlow<RunState> = synchronized(lock) {
        states.getOrPut(sessionId) { MutableStateFlow(RunState()) }
    }

    fun send(sessionId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        start(sessionId, userText = trimmed)
    }

    /** Re-runs the stored history. The user's last message is already in the database. */
    fun retry(sessionId: String) = start(sessionId, userText = null)

    fun stop(sessionId: String) {
        synchronized(lock) { jobs[sessionId]?.cancel() }
        // `running` clears when the coroutine unwinds, so the partial answer is saved first.
    }

    private val jobs = mutableMapOf<String, Job>()

    private fun start(sessionId: String, userText: String?) {
        val model = settings.model
        val state = mutableState(sessionId)
        if (state.value.running) return

        if (model.isBlank()) {
            state.value = RunState(error = RunFailure.Local(LocalReason.NO_MODEL))
            return
        }

        synchronized(lock) {
            if (jobs[sessionId]?.isActive == true) return
            state.value = RunState(running = true, startedAt = System.currentTimeMillis())
            releaseServiceIfIdle()
            activeRuns++
            RunService.start(context, "Работаю…")

            jobs[sessionId] = scope.launch {
                val partial = StringBuilder()
                var persistedByAgent = false
                try {
                    val apiKey = secrets.load()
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
                    val projectRoot = project.dirName
                    projects.touch(project.id)

                    if (userText != null) sessions.addUserMessage(sessionId, userText)

                    agent.run(
                        sessionId = sessionId,
                        projectRoot = java.io.File(
                            context.filesDir,
                            "projects/$projectRoot",
                        ).apply { mkdirs() },
                        apiKey = apiKey,
                        model = model,
                        contextTokens = contextTokens(model),
                        reasoningEffort = settings.reasoningEffort(model),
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
                            sessions.addAssistantMessage(sessionId, partial.toString())
                        }
                    }
                    state.value = RunState()
                    synchronized(lock) {
                        jobs.remove(sessionId)
                        activeRuns = (activeRuns - 1).coerceAtLeast(0)
                        if (activeRuns == 0) RunService.stop(context)
                    }
                }
            }
        }
    }

    private fun releaseServiceIfIdle() {
        if (activeRuns == 0) RunService.stop(context)
    }
}
