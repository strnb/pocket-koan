package app.pocketkoan.ui.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.data.db.ProjectEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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
    )

    var state by mutableStateOf(State())
        private set

    init {
        viewModelScope.launch { prepare() }
    }

    private suspend fun prepare() {
        val project = lastProject() ?: container.projects.create(defaultProjectName())
        val session = container.sessions.observeLatest(project.id).first()
            ?: container.sessions.create(project.id)

        val message = when {
            shared.subject != null && !shared.looksLikeUrl ->
                "${shared.subject}\n\n${shared.text}"
            else -> shared.text
        }
        container.sessions.addUserMessage(session.id, message.trim())

        state = State(ready = true, sessionId = session.id, projectName = project.name)
    }

    private suspend fun lastProject(): ProjectEntity? =
        container.projects.observeAll().first().firstOrNull()

    private fun defaultProjectName(): String =
        shared.subject?.take(40)?.takeIf { it.isNotBlank() } ?: DEFAULT_PROJECT

    private companion object {
        const val DEFAULT_PROJECT = "Shared"
    }
}
