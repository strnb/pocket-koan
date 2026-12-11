package app.pocketkoan.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

    /**
     * Staged attachments live here, not in the composable: a rotation after picking files
     * used to empty the list and leave the copies orphaned in the project.
     */
    var attachments by mutableStateOf<List<Attachment>>(emptyList())
        private set

    fun addAttachment(attachment: Attachment) {
        attachments = attachments + attachment
    }

    fun addAttachments(list: List<Attachment>) {
        attachments = attachments + list
    }

    fun removeAttachment(attachment: Attachment) {
        attachments = attachments - attachment
    }

    fun clearAttachments() {
        attachments = emptyList()
    }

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
        // Dropping rows while a turn is live would delete the step it already wrote and
        // leave the answer describing a history the model never saw.
        if (run.value.running) return
        viewModelScope.launch {
            if (container.sessions.dropLastAnswer(sessionId)) {
                container.runs.retry(sessionId)
            }
        }
    }

    /** Edits a user message and everything after it is discarded before the new run. */
    fun editUserMessage(messageId: String, text: String) {
        if (run.value.running) return
        viewModelScope.launch {
            container.sessions.updateContent(messageId, text)
            container.sessions.deleteAfter(sessionId, messageId)
            container.runs.retry(sessionId)
        }
    }
}
