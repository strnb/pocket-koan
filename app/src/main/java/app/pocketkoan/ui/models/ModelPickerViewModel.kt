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

    /** One fetch at a time: a result from the previous provider must not land after a switch. */
    private var loadJob: kotlinx.coroutines.Job? = null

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
        loadJob = viewModelScope.launch {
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
            sections = ModelCatalog.sections(
                models = ui.models,
                recentIds = container.settings.recentModels,
                query = query,
                favoriteIds = container.settings.favoriteModels,
            ),
        )
    }

    /** Recompute sections after a favourite was toggled. */
    fun refreshSections() {
        ui = ui.copy(
            sections = ModelCatalog.sections(
                models = ui.models,
                recentIds = container.settings.recentModels,
                query = ui.query,
                favoriteIds = container.settings.favoriteModels,
            ),
        )
    }

    /** The provider changed under the screen: the old catalog is meaningless. */
    fun onProviderChanged() {
        // A fetch for the previous provider may still be in flight; its result must not
        // overwrite the new provider's catalog.
        loadJob?.cancel()
        loadJob = null
        ui = ui.copy(
            loading = false,
            error = null,
            models = emptyList(),
            sections = emptyList(),
            selected = container.settings.model,
        )
        refresh()
    }

    fun select(model: ModelInfo) {
        container.settings.model = model.id
        container.settings.rememberModel(model.id)
        container.settings.rememberProviderModel(model.id)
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
                favoriteIds = container.settings.favoriteModels,
            ),
            // A key with no models, or a stale selection, must not leave the chat unusable.
            selected = ui.selected.ifBlank { models.firstOrNull()?.id.orEmpty() },
            fetchedAt = fetchedAt,
        )
    }
}
