package app.pocketkoan.data

import android.content.Context
import androidx.core.content.edit

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var model: String
        get() = prefs.getString(KEY_MODEL, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_MODEL, value) }
        }

    /** Most recently selected models, newest first, at most [MAX_RECENT]. */
    val recentModels: List<String>
        get() = prefs.getString(KEY_RECENT, "").orEmpty()
            .split(SEPARATOR)
            .filter { it.isNotBlank() }

    fun rememberModel(id: String) {
        val updated = (listOf(id) + recentModels.filter { it != id }).take(MAX_RECENT)
        prefs.edit { putString(KEY_RECENT, updated.joinToString(SEPARATOR)) }
    }

    /** Last successfully fetched catalog, so the picker opens without a network round trip. */
    var modelsJson: String
        get() = prefs.getString(KEY_MODELS, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_MODELS, value) }
        }

    var modelsFetchedAt: Long
        get() = prefs.getLong(KEY_MODELS_AT, 0L)
        set(value) {
            prefs.edit { putLong(KEY_MODELS_AT, value) }
        }

    /** When false, network tools are not offered at all and the prompt says so. */
    var networkToolsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NETWORK_TOOLS, true)
        set(value) {
            prefs.edit { putBoolean(KEY_NETWORK_TOOLS, value) }
        }

    /**
     * Reasoning effort chosen for a model, or null for the model default.
     * Stored per model because the allowed levels differ between models.
     */
    fun reasoningEffort(model: String): String? =
        prefs.getString(KEY_EFFORT_PREFIX + model, "").orEmpty().ifBlank { null }

    fun setReasoningEffort(model: String, effort: String?) {
        prefs.edit {
            if (effort.isNullOrBlank()) {
                remove(KEY_EFFORT_PREFIX + model)
            } else {
                putString(KEY_EFFORT_PREFIX + model, effort)
            }
        }
    }

    /** SAF tree chosen by the user; empty means the default Downloads folder. */
    var exportTreeUri: String
        get() = prefs.getString(KEY_EXPORT_TREE, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_EXPORT_TREE, value) }
        }

    /** True once the notification prompt was shown; asked in context, not at launch. */
    var notificationAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_NOTIFICATION_ASKED, value) }
        }

    private companion object {
        const val KEY_MODEL = "model"
        const val KEY_RECENT = "recent_models"
        const val KEY_MODELS = "models_json"
        const val KEY_MODELS_AT = "models_fetched_at"
        const val KEY_NETWORK_TOOLS = "network_tools_enabled"
        const val KEY_EFFORT_PREFIX = "effort:"
        const val KEY_EXPORT_TREE = "export_tree_uri"
        const val KEY_NOTIFICATION_ASKED = "notification_asked"
        const val MAX_RECENT = 5
        const val SEPARATOR = "\u0001"
    }
}
