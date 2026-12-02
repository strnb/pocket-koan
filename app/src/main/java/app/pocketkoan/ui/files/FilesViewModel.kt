package app.pocketkoan.ui.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.files.ProjectFile
import app.pocketkoan.files.ProjectFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FilesViewModel(
    private val container: AppContainer,
    private val projectId: String,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val files: List<ProjectFile> = emptyList(),
    )

    var ui by mutableStateOf(UiState())
        private set

    fun refresh() {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                ProjectFiles.list(container.projectDirById(projectId))
            }
            ui = ui.copy(loading = false, files = files)
        }
    }
}
