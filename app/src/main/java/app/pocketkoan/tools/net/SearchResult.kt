package app.pocketkoan.tools.net

/** One search hit. */
data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
)

/** A keyless search backend. */
interface SearchProvider {
    val name: String

    suspend fun search(query: String, limit: Int): List<SearchResult>
}

/** What the model gets from a search: the provider that answered, plus the reason if none did. */
data class SearchOutcome(
    val ok: Boolean,
    val provider: String,
    val results: List<SearchResult>,
    val error: String? = null,
)
