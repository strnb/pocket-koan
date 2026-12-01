package app.pocketkoan.ui.models

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.api.ModelCatalog
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.api.ModelSection
import kotlinx.coroutines.launch

class ModelPickerViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        /** A fetch is running; the list may already be on screen. */
        val loading: Boolean = false,
        val models: List<ModelInfo> = emptyList(),
        val sections: List<ModelSection> = emptyList(),
        val query: String = "",
        val error: Throwable? = null,
        val selected: String = "",
        /** Epoch millis of the last successful fetch, 0 when never fetched. */
        val fetchedAt: Long = 0L,
    ) {
        val hasModels: Boolean get() = models.isNotEmpty()
    }

    var ui by mutableStateOf(UiState(selected = container.settings.model))
        private set

    init {
        // Show the stored catalog at once, then revalidate: the plan's models change over time.
        val cached = container.cachedModels()
        if (cached != null) {
            applyModels(cached, fetchedAt = container.settings.modelsFetchedAt)
        }
        refresh()
    }

    fun refresh() {
        if (ui.loading) return
        ui = ui.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { container.loadModels(force = true) }
                .onSuccess { applyModels(it, fetchedAt = container.settings.modelsFetchedAt) }
                .onFailure {
                    // Keep the cached list on a network failure; stale beats empty.
                    ui = ui.copy(loading = false, error = it)
                }
        }
    }

    fun onQueryChange(query: String) {
        ui = ui.copy(
            query = query,
            sections = ModelCatalog.sections(ui.models, container.settings.recentModels, query),
        )
    }

    fun select(model: ModelInfo) {
        container.settings.model = model.id
        container.settings.rememberModel(model.id)
        ui = ui.copy(selected = model.id)
    }

    private fun applyModels(models: List<ModelInfo>, fetchedAt: Long) {
        ui = ui.copy(
            loading = false,
            error = null,
            models = models,
            sections = ModelCatalog.sections(
                models = models,
                recentIds = container.settings.recentModels,
                query = ui.query,
            ),
            // A key with no models, or a stale selection, must not leave the chat unusable.
            selected = ui.selected.ifBlank { models.firstOrNull()?.id.orEmpty() },
            fetchedAt = fetchedAt,
        )
    }
}
