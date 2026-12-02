package app.pocketkoan.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.AgentEvent
import app.pocketkoan.api.ApiErrorKind
import app.pocketkoan.api.kind
import app.pocketkoan.data.db.MessageEntity
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatViewModel(
    private val container: AppContainer,
    private val sessionId: String,
) : ViewModel() {

    enum class ToolStatus { RUNNING, DONE, FAILED }

    data class ToolUi(
        val id: String,
        val name: String,
        val arguments: String,
        val status: ToolStatus,
        val output: String = "",
    )

    data class UiState(
        val running: Boolean = false,
        val streaming: String = "",
        val tools: List<ToolUi> = emptyList(),
        val error: UiFailure? = null,
    )

    /** A failure kept as data so the UI can localize it. */
    sealed interface UiFailure {
        data class Agent(val error: app.pocketkoan.agent.RunError) : UiFailure
        data class Local(val reason: LocalReason) : UiFailure
        data class Unexpected(val throwable: Throwable) : UiFailure
    }

    enum class LocalReason { NO_KEY, NO_MODEL }

    val messages: Flow<List<MessageEntity>> = container.sessions.observeMessages(sessionId)

    var ui by mutableStateOf(UiState())
        private set

    private var job: Job? = null
    private var runGeneration = 0

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        start(userText = trimmed)
    }

    /** Re-runs the history as it stands. The user's last message is already stored. */
    fun retry() = start(userText = null)

    private fun start(userText: String?) {
        if (ui.running) return
        if (container.settings.model.isBlank()) {
            ui = ui.copy(error = UiFailure.Local(LocalReason.NO_MODEL))
            return
        }

        val model = container.settings.model
        val runId = ++runGeneration
        job = viewModelScope.launch {
            val partial = StringBuilder()
            var persistedByAgent = false
            try {
                // Keystore decryption is not free; keep it off the main thread.
                val apiKey = container.secrets.load()
                if (apiKey.isNullOrBlank()) {
                    ui = ui.copy(error = UiFailure.Local(LocalReason.NO_KEY))
                    return@launch
                }
                val session = container.sessions.get(sessionId) ?: return@launch
                val project = container.projects.get(session.projectId) ?: return@launch
                val projectRoot: File = container.projectDir(project)
                container.projects.touch(project.id)

                if (userText != null) container.sessions.addUserMessage(sessionId, userText)
                ui = UiState(running = true)

                container.agent.run(
                    sessionId = sessionId,
                    projectRoot = projectRoot,
                    apiKey = apiKey,
                    model = model,
                    contextTokens = container.cachedModels()?.firstOrNull { it.id == model }?.contextTokens,
                ).collect { event ->
                    when (event) {
                        is AgentEvent.Text -> {
                            // A new streaming step: this text is not persisted until the step ends.
                            persistedByAgent = false
                            partial.append(event.delta)
                            ui = ui.copy(streaming = ui.streaming + event.delta)
                        }
                        is AgentEvent.ToolStarted -> {
                            // AgentLoop already saved this step's text before running the tool.
                            persistedByAgent = true
                            partial.clear()
                            ui = ui.copy(
                                streaming = "",
                                tools = ui.tools + ToolUi(
                                    id = event.id,
                                    name = event.name,
                                    arguments = event.arguments,
                                    status = ToolStatus.RUNNING,
                                ),
                            )
                        }
                        is AgentEvent.ToolFinished -> ui = ui.copy(
                            tools = ui.tools.map { tool ->
                                if (tool.id == event.id) {
                                    tool.copy(
                                        status = if (event.ok) ToolStatus.DONE else ToolStatus.FAILED,
                                        output = event.outputPreview,
                                    )
                                } else {
                                    tool
                                }
                            },
                        )
                        is AgentEvent.Failed -> {
                            persistedByAgent = true
                            ui = ui.copy(error = UiFailure.Agent(event.error))
                            // A model can disappear from the plan: refresh the catalog so the
                            // picker offers a current list on the next open.
                            val api = (event.error as? app.pocketkoan.agent.RunError.Api)?.exception
                            if (api?.kind() == ApiErrorKind.NOT_FOUND) {
                                runCatching { container.loadModels(force = true) }
                            }
                        }
                        is AgentEvent.Usage, AgentEvent.Done -> persistedByAgent = true
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Cancelling the OkHttp call surfaces as IOException, not CancellationException.
                // Do not turn a deliberate Stop into an error card.
                if (currentCoroutineContext().isActive) {
                    ui = ui.copy(error = UiFailure.Unexpected(failure))
                }
            } finally {
                // Losing a long derivation on Stop is worse than keeping an incomplete one.
                if (!persistedByAgent && partial.isNotBlank()) {
                    withContext(NonCancellable) {
                        container.sessions.addAssistantMessage(sessionId, partial.toString())
                    }
                }
                if (runId == runGeneration) {
                    // Persisted tool rows take over; live cards would render out of order.
                    ui = ui.copy(running = false, streaming = "", tools = emptyList())
                }
            }
        }
    }

    fun stop() {
        // Keep `running` until the coroutine unwinds: sending during the unwind would
        // append the partial answer after the next question.
        if (job == null) {
            ui = ui.copy(running = false)
            return
        }
        job?.cancel()
    }
}
