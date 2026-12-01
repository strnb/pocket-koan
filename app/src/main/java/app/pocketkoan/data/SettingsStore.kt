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

    private companion object {
        const val KEY_MODEL = "model"
    }
}
