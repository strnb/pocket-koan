package app.pocketkoan.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.RunState
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.Attachment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Thin view over an app-wide run. The request itself lives in [AppContainer.runs], so
 * leaving this screen no longer cancels it.
 */
class ChatViewModel(
    private val container: AppContainer,
    private val sessionId: String,
) : ViewModel() {

    val run: StateFlow<RunState> = container.runs.state(sessionId)

    /** Messages typed during a run; they go out when the current turn finishes. */
    val queued: StateFlow<List<app.pocketkoan.agent.QueuedTurn>> =
        container.runs.queued(sessionId)

    fun removeQueued(id: Int) = container.runs.removeQueued(sessionId, id)

    val messages: Flow<List<MessageEntity>> = container.sessions.observeMessages(sessionId)

    fun send(
        text: String,
        attachments: List<Attachment> = emptyList(),
        mode: app.pocketkoan.agent.AgentMode = app.pocketkoan.agent.AgentMode.BUILD,
        rules: String? = null,
    ): Boolean = container.runs.send(sessionId, text, attachments, mode, rules)

    fun retry() = container.runs.retry(sessionId)

    fun stop() = container.runs.stop(sessionId)

    /**
     * Regenerates the last answer: the previous reply is dropped, the question stays.
     * Sending the same text again would duplicate the question in history.
     */
    fun retryLastAnswer() {
        viewModelScope.launch {
            if (container.sessions.dropLastAnswer(sessionId)) {
                container.runs.retry(sessionId)
            }
        }
    }

    /** Edits a user message and everything after it is discarded before the new run. */
    fun editUserMessage(messageId: String, text: String) {
        viewModelScope.launch {
            container.sessions.updateContent(messageId, text)
            container.sessions.deleteAfter(sessionId, messageId)
            container.runs.retry(sessionId)
        }
    }
}
