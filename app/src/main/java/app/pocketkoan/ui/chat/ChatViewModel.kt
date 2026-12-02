package app.pocketkoan.ui.chat

import androidx.lifecycle.ViewModel
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.RunState
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.Attachment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin view over an app-wide run. The request itself lives in [AppContainer.runs], so
 * leaving this screen no longer cancels it.
 */
class ChatViewModel(
    private val container: AppContainer,
    private val sessionId: String,
) : ViewModel() {

    val run: StateFlow<RunState> = container.runs.state(sessionId)

    val messages: Flow<List<MessageEntity>> = container.sessions.observeMessages(sessionId)

    fun send(text: String, attachments: List<Attachment> = emptyList()) =
        container.runs.send(sessionId, text, attachments)

    fun retry() = container.runs.retry(sessionId)

    fun stop() = container.runs.stop(sessionId)
}
