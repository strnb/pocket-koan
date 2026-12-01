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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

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

        job = viewModelScope.launch {
            try {
                val session = container.sessions.get(sessionId) ?: return@launch
                val project = container.projects.get(session.projectId) ?: return@launch
                val projectRoot: File = container.projectDir(project)
                container.projects.touch(project.id)

                container.sessions.addUserMessage(sessionId, trimmed)
                ui = UiState(running = true)

                container.agent.run(sessionId, projectRoot, apiKey, model).collect { event ->
                    when (event) {
                        is AgentEvent.Text -> ui = ui.copy(streaming = ui.streaming + event.delta)
                        is AgentEvent.ToolStarted -> ui = ui.copy(
                            tools = ui.tools + ToolUi(
                                id = event.id,
                                name = event.name,
                                arguments = event.arguments,
                                status = ToolStatus.RUNNING,
                            ),
                        )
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
                        is AgentEvent.Failed -> ui = ui.copy(error = event.message)
                        is AgentEvent.Usage, AgentEvent.Done -> Unit
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ui = ui.copy(error = failure.message ?: "Ошибка запроса")
            } finally {
                ui = ui.copy(running = false, streaming = "")
            }
        }
    }

    fun stop() {
        job?.cancel()
        ui = ui.copy(running = false, streaming = "")
    }
}
