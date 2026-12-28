package app.pocketkoan.ui.settings

import java.util.Locale

/** Settings pages in the same order as the tabs on the settings screen. */
enum class SettingsTabKey { MAIN, CHAT, FILES, ABOUT }

/** One row of the settings search catalog. */
data class SearchableSetting(
    val id: String,
    val tab: SettingsTabKey,
    val title: String,
    val subtitle: String = "",
    val keywords: String = "",
)

/** Locale-independent, Cyrillic-friendly matching for the settings search field. */
object SettingsFilter {

    private val whitespace = Regex("[\\s\\p{Z}]+")

    /** Trims, lowercases, folds "ё" into "е" and collapses whitespace to single spaces. */
    fun normalize(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(whitespace, " ")
            .trim()

    /**
     * A blank query matches everything. Otherwise every query term must be a substring of
     * [haystack]; terms are ANDed and may occur anywhere in the text.
     */
    fun matches(query: String, haystack: String): Boolean {
        val needle = normalize(query)
        if (needle.isEmpty()) return true
        val text = normalize(haystack)
        if (text.isEmpty()) return false
        return needle.split(' ').all { text.contains(it) }
    }

    /**
     * Returns matching settings in their original order. A blank query returns no rows so
     * the caller keeps showing the normal tabs.
     */
    fun filter(items: List<SearchableSetting>, query: String): List<SearchableSetting> {
        if (normalize(query).isEmpty()) return emptyList()
        return items.filter { item ->
            matches(query, "${item.title} ${item.subtitle} ${item.keywords}")
        }
    }
}
