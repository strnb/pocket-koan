package app.pocketkoan.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * App-level language override without AppCompat.
 *
 * `attachBaseContext` wraps the activity context in a configuration with the chosen
 * locale, so every `stringResource` and `getString` resolves to it. Changing the choice
 * requires recreating the activity — that is the only honest way to re-render everything.
 *
 * Known limit: the app label and the notification channel name are resolved by the system
 * process, so they follow the system language, not this setting.
 */
object LocaleSupport {

    /** "system", "en", "ru" — stored as a BCP-47 tag, empty meaning the system. */
    fun apply(context: Context, tag: String): Context {
        if (tag.isBlank()) return context
        val locale = runCatching { Locale.forLanguageTag(tag) }.getOrNull()
            ?: return context
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return context.createConfigurationContext(configuration)
    }
}
