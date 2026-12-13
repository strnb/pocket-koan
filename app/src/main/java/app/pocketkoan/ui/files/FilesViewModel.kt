package app.pocketkoan.ui.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.files.FileGrouping
import app.pocketkoan.files.FileSortField
import app.pocketkoan.files.ProjectFile
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.files.sortFiles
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
        val sortField: FileSortField = FileSortField.DATE,
        val ascending: Boolean = false,
        val grouping: FileGrouping = FileGrouping.SECTIONS,
    )

    var ui by mutableStateOf(
        UiState(
            sortField = FileSortField.from(container.settings.fileSortField),
            ascending = container.settings.fileSortAscending,
            grouping = FileGrouping.from(container.settings.fileGrouping),
        ),
    )
        private set

    fun refresh() {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                ProjectFiles.list(container.projectDirById(projectId))
            }
            ui = ui.copy(
                loading = false,
                files = sortFiles(files, ui.sortField, ui.ascending),
            )
        }
    }

    /** Saves the choice and reorders the list already on screen, without a disk read. */
    fun setSort(field: FileSortField, ascending: Boolean) {
        container.settings.fileSortField = field.storageValue
        container.settings.fileSortAscending = ascending
        ui = ui.copy(
            sortField = field,
            ascending = ascending,
            files = sortFiles(ui.files, field, ascending),
        )
    }

    fun setGrouping(grouping: FileGrouping) {
        container.settings.fileGrouping = grouping.storageValue
        ui = ui.copy(grouping = grouping)
    }
}
