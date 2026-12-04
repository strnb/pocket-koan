package app.pocketkoan.tools.net

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

/**
 * Wikipedia's search endpoint, the one provider here that is a documented API. It is
 * narrow — an encyclopedia, not the web — so it is the fallback, not the primary.
 */
class WikipediaSearch(
    private val client: OkHttpClient = defaultClient(),
) : SearchProvider {

    override val name: String = "wikipedia"

    override suspend fun search(query: String, limit: Int): List<SearchResult> =
        withContext(Dispatchers.IO) {
            if (limit <= 0) return@withContext emptyList()
            val lang = languageFor(query)
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = "https://$lang.wikipedia.org/w/api.php" +
                    "?action=query&list=search&srsearch=$encoded&format=json" +
                    "&srlimit=$limit&utf8=1"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        parse(response.body.string(), lang, limit)
                    } else {
                        emptyList()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    internal fun parse(json: String, lang: String, limit: Int): List<SearchResult> {
        if (limit <= 0) return emptyList()
        val root = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val hits = (root["query"] as? JsonObject)?.get("search") as? JsonArray
            ?: return emptyList()

        return hits.asSequence()
            .mapNotNull { element -> element as? JsonObject }
            .mapNotNull { hit ->
                val title = (hit["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                SearchResult(
                    title = title,
                    url = "https://$lang.wikipedia.org/wiki/" + encodeTitle(title),
                    snippet = clean((hit["snippet"] as? JsonPrimitive)?.contentOrNull.orEmpty()),
                )
            }
            .take(limit)
            .toList()
    }

    /** Cyrillic queries go to the Russian Wikipedia; everything else to English. */
    internal fun languageFor(query: String): String =
        if (query.any { it in '\u0400'..'\u04FF' }) "ru" else "en"

    private fun encodeTitle(title: String): String =
        URLEncoder.encode(title.replace(' ', '_'), "UTF-8")

    private fun clean(text: String): String =
        Jsoup.parse(text).text().replace(Regex("\\s+"), " ").trim()

    companion object {
        private const val USER_AGENT =
            "pocket-koan/0.1 (+https://github.com/strnb/pocket-koan)"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
