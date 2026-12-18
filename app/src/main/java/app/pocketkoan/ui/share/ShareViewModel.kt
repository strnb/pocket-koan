package app.pocketkoan.ui.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.TurnChoice
import app.pocketkoan.data.db.ProjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A share from the browser or a text selection becomes a user message. The message is
 * stored in the last opened project so the user lands in a chat with it already sent.
 */
class ShareViewModel(
    private val container: AppContainer,
    private val shared: SharedText,
) : ViewModel() {

    data class State(
        val ready: Boolean = false,
        val sessionId: String? = null,
        val projectName: String? = null,
        val failed: Boolean = false,
    )

    var state by mutableStateOf(State())
        private set

    init {
        viewModelScope.launch {
            // A Room or disk failure used to crash the whole app from an uncaught coroutine.
            runCatching { prepare() }
                .onFailure { state = State(failed = true) }
        }
    }

    private suspend fun prepare() {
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

        val message = when {
            shared.subject != null && !shared.looksLikeUrl ->
                "${shared.subject}\n\n${shared.text}"
            else -> shared.text
        }
        container.sessions.addUserMessage(session.id, message.trim())

        // A shared message that just sits there unanswered opens on the "interrupted"
        // row. Start the run the user clearly wants, in the mode currently selected:
        // a share must not run with tools behind a visible Chat/Plan selection.
        val dir = container.projectDir(project)
        val rules = withContext(Dispatchers.IO) { container.projectRules.read(dir) }
        container.runs.retry(
            session.id,
            TurnChoice(
                mode = container.settings.agentMode,
                rules = rules,
                interaction = container.settings.interactionMode,
            ),
        )

        state = State(ready = true, sessionId = session.id, projectName = project.name)
    }

    private fun defaultProjectName(): String =
        shared.subject?.take(40)?.takeIf { it.isNotBlank() } ?: DEFAULT_PROJECT

    private companion object {
        const val DEFAULT_PROJECT = "Shared"
    }
}
