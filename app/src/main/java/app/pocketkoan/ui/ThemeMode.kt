package app.pocketkoan.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable

/** How the app picks its palette. Stored as an Int so [SettingsStore] stays Android-free. */
enum class ThemeMode(val storageValue: Int) {
    SYSTEM(0),
    DARK(1),
    LIGHT(2);

    companion object {
        fun from(value: Int): ThemeMode = entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/** Resolves the stored mode against the system setting. */
@Composable
fun resolveDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}
