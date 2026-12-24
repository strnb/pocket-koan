package app.pocketkoan.ui.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Turns a shared text into a chat message only after the user confirms it.
 *
 * Other apps can send `ACTION_SEND` / `PROCESS_TEXT` intents at any time; silently storing
 * the text and running the agent would let a foreign app spend tokens and drive tools.
 * The landing screen shows the text first; [confirm] stores it and sends it through the
 * shared run queue, so a busy app queues it instead of leaving an "interrupted" chat.
 */
class ShareViewModel(
    private val container: AppContainer,
    val shared: SharedText,
) : ViewModel() {

    data class State(
        val sending: Boolean = false,
        val ready: Boolean = false,
        val sessionId: String? = null,
        val projectName: String? = null,
        val failed: Boolean = false,
    )

    var state by mutableStateOf(State())
        private set

    /** The exact message the user is asked to confirm; nothing is stored before confirm. */
    val message: String
        get() = when {
            shared.subject != null && !shared.looksLikeUrl ->
                "${shared.subject}\n\n${shared.text}"
            else -> shared.text
        }.trim()

    fun confirm() {
        if (state.sending || state.ready) return
        state = state.copy(sending = true, failed = false)
        viewModelScope.launch {
            runCatching { send() }
                .onSuccess { sessionId ->
                    state = if (sessionId != null) {
                        state.copy(sending = false, ready = true, sessionId = sessionId)
                    } else {
                        state.copy(sending = false, failed = true)
                    }
                }
                .onFailure { state = state.copy(sending = false, failed = true) }
        }
    }

    /** Returns the chat id once the turn is started or queued; null when nothing started. */
    private suspend fun send(): String? {
        val text = message
        if (text.isEmpty()) return null
        val project = container.projects.latest()
            ?: container.projects.create(defaultProjectName())
        val latest = container.sessions.observeLatest(project.id).first()
        // Sharing into a chat that is already answering would leave the text buried behind
        // the current turn (and looking "interrupted"), so a busy chat gets a new one.
        val session = if (latest == null || container.runs.state(latest.id).value.running) {
            container.sessions.create(project.id)
        } else {
            latest
        }
        val dir = container.projectDir(project)
        val rules = withContext(Dispatchers.IO) { container.projectRules.read(dir) }
        // send() stores the question and starts it, or queues it behind another chat's
        // run. A missing key or model returns false and stores nothing.
        val accepted = container.runs.send(
            sessionId = session.id,
            text = text,
            rules = rules,
            interaction = container.settings.interactionMode,
            stepLimit = container.settings.agentStepLimit,
        )
        if (!accepted) {
            // Do not leave an empty chat behind if it was created only for this share.
            if (latest == null || latest.id != session.id) {
                runCatching { container.sessions.delete(session.id) }
            }
            return null
        }
        state = state.copy(projectName = project.name)
        return session.id
    }

    private fun defaultProjectName(): String =
        shared.subject?.take(40)?.takeIf { it.isNotBlank() } ?: DEFAULT_PROJECT

    private companion object {
        const val DEFAULT_PROJECT = "Shared"
    }
}
