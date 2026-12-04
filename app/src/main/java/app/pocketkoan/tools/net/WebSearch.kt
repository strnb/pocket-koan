package app.pocketkoan.tools.net

import kotlinx.coroutines.CancellationException

/**
 * Tries providers in order and reports which one answered. An empty list is the signal
 * to try the next provider; the caller sees one outcome either way.
 */
class WebSearch(
    private val providers: List<SearchProvider> = listOf(BingSearch(), WikipediaSearch()),
) {
    suspend fun search(query: String, limit: Int = 8): SearchOutcome {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return failed("empty query")

        for (provider in providers) {
            val results = try {
                provider.search(trimmed, limit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (results.isNotEmpty()) {
                return SearchOutcome(ok = true, provider = provider.name, results = results)
            }
        }
        return failed("all providers returned no results")
    }

    private fun failed(error: String) =
        SearchOutcome(ok = false, provider = "none", results = emptyList(), error = error)
}
