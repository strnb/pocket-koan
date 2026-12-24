package app.pocketkoan.ui.sessions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.data.db.SessionEntity
import kotlinx.coroutines.launch

class SessionsViewModel(
    private val container: AppContainer,
    private val projectId: String,
) : ViewModel() {

    var sessions by mutableStateOf<List<SessionEntity>>(emptyList())
        private set

    var projectName by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            container.projects.get(projectId)?.let { projectName = it.name }
        }
        viewModelScope.launch {
            container.sessions.observeAll(projectId).collect { sessions = it }
        }
    }

    fun newChat(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val session = container.sessions.create(projectId)
            onCreated(session.id)
        }
    }

    fun rename(sessionId: String, title: String) {
        val trimmed = title.trim().ifBlank { return }
        viewModelScope.launch { container.sessions.rename(sessionId, trimmed.take(60)) }
    }

    fun delete(sessionId: String) {
        // A deleted chat must not keep spending tokens: stop its run (and queue) first.
        container.runs.stop(sessionId)
        viewModelScope.launch {
            container.sessions.delete(sessionId)
            container.settings.forgetChat(sessionId)
        }
    }

    fun setPinned(sessionId: String, pinned: Boolean) {
        viewModelScope.launch { container.sessions.setPinned(sessionId, pinned) }
    }

    /** Deletes every selected chat; used by the multi-select header action. */
    fun deleteMany(sessionIds: Collection<String>) {
        sessionIds.forEach { container.runs.stop(it) }
        viewModelScope.launch {
            sessionIds.forEach {
                container.sessions.delete(it)
                container.settings.forgetChat(it)
            }
        }
    }
}
