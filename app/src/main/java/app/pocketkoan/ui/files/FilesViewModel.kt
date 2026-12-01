package app.pocketkoan.ui.files

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.files.MimeTypes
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
        /** Result of the last export, shown as a snackbar-style line. */
        val message: SaveResult? = null,
        val saving: String? = null,
    )

    sealed interface SaveResult {
        data class Saved(val name: String, val location: String) : SaveResult
        data class Failed(val reason: String) : SaveResult
    }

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

    fun dismissMessage() {
        ui = ui.copy(message = null)
    }

    fun save(file: ProjectFile) {
        if (ui.saving != null) return
        ui = ui.copy(saving = file.relativePath, message = null)
        viewModelScope.launch {
            val tree = container.settings.exportTreeUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
            val displayName = file.file.name
            val result = runCatching {
                container.exports.save(file.file, displayName, MimeTypes.of(file.file), tree)
            }
            ui = ui.copy(
                saving = null,
                message = result.fold(
                    onSuccess = { SaveResult.Saved(it.displayName, it.location) },
                    onFailure = { SaveResult.Failed(it.message ?: "Could not save the file") },
                ),
            )
        }
    }
}
