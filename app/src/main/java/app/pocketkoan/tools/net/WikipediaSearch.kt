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
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Wikipedia's search endpoint, the one provider here that is a documented API. It is
 * narrow — an encyclopedia, not the web — so it is the final fallback.
 */
class WikipediaSearch(
    private val client: OkHttpClient = defaultClient(),
) : SearchProvider {

    override val name: String = "wikipedia"

    override suspend fun search(query: String, limit: Int): ProviderResult =
        withContext(Dispatchers.IO) {
            if (limit <= 0) return@withContext ProviderResult.Success(emptyList())
            val lang = languageFor(query)
            val url = "https://$lang.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("list", "search")
                .addQueryParameter("srsearch", query)
                .addQueryParameter("format", "json")
                .addQueryParameter("srlimit", limit.toString())
                .addQueryParameter("utf8", "1")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Accept-Language", ACCEPT_LANGUAGE)
                .get()
                .build()
            try {
                client.newCall(request).awaitResponse().use { response ->
                    if (!response.isSuccessful) return@use searchHttpFailure(response.code)
                    val body = response.body.string()
                    val results = parse(body, lang, limit)
                    if (results.isNotEmpty()) {
                        ProviderResult.Success(results)
                    } else {
                        ProviderResult.Failure(wikipediaError(body) ?: "no results")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchExceptionFailure(e)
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

    private fun wikipediaError(json: String): String? {
        val root = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()
            ?: return null
        val error = root["error"] as? JsonObject ?: return null
        val info = (error["info"] as? JsonPrimitive)?.contentOrNull
            ?: (error["code"] as? JsonPrimitive)?.contentOrNull
        return info?.takeIf { it.isNotBlank() }?.let { "API error: $it" }
    }

    /** Cyrillic queries go to the Russian Wikipedia; everything else to English. */
    internal fun languageFor(query: String): String =
        if (query.any { it in '\u0400'..'\u04FF' }) "ru" else "en"

    private fun encodeTitle(title: String): String =
        URLEncoder.encode(title.replace(' ', '_'), "UTF-8")

    // MediaWiki snippets are raw HTML (for example <span class="searchmatch">).
    private fun clean(text: String): String = HtmlText.plain(text)

    companion object {
        private const val USER_AGENT =
            "PocketKoan/0.7 (+https://github.com/strnb/pocket-koan)"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(WebSearch.PROVIDER_CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(WebSearch.PROVIDER_READ_TIMEOUT_S, TimeUnit.SECONDS)
            .callTimeout(WebSearch.PROVIDER_CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }
}
