package app.pocketkoan.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.AgentEvent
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
        val error: String? = null,
    )

    val messages: Flow<List<MessageEntity>> = container.sessions.observeMessages(sessionId)

    var ui by mutableStateOf(UiState())
        private set

    private var job: Job? = null
    private var runGeneration = 0

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || ui.running) return

        val apiKey = container.secrets.load()
        val model = container.settings.model
        when {
            apiKey.isNullOrBlank() -> {
                ui = ui.copy(error = "Ключ API не найден. Откройте настройки.")
                return
            }
            model.isBlank() -> {
                ui = ui.copy(error = "Выберите модель в настройках.")
                return
            }
        }

        val runId = ++runGeneration
        job = viewModelScope.launch {
            val partial = StringBuilder()
            var persistedByAgent = false
            try {
                val session = container.sessions.get(sessionId) ?: return@launch
                val project = container.projects.get(session.projectId) ?: return@launch
                val projectRoot: File = container.projectDir(project)
                container.projects.touch(project.id)

                container.sessions.addUserMessage(sessionId, trimmed)
                ui = UiState(running = true)

                container.agent.run(sessionId, projectRoot, apiKey, model).collect { event ->
                    when (event) {
                        is AgentEvent.Text -> {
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
                            ui = ui.copy(error = event.message)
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
                    ui = ui.copy(error = failure.message ?: "Ошибка запроса")
                }
            } finally {
                // Losing a long derivation on Stop is worse than keeping an incomplete one.
                if (!persistedByAgent && partial.isNotBlank()) {
                    withContext(NonCancellable) {
                        container.sessions.addAssistantMessage(sessionId, partial.toString())
                    }
                }
                if (runId == runGeneration) {
                    ui = ui.copy(running = false, streaming = "")
                }
            }
        }
    }

    fun stop() {
        // Do not clear the stream here: the coroutine's finally persists what was received.
        job?.cancel()
        ui = ui.copy(running = false)
    }
}
