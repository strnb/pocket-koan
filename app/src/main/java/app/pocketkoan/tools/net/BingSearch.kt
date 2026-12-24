package app.pocketkoan.tools.net

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * Bing's RSS output. It is not a documented API, so a failure is reported as a
 * [ProviderResult.Failure] and the chain moves on to the next provider.
 */
class BingSearch(
    private val client: OkHttpClient = defaultClient(),
) : SearchProvider {

    override val name: String = "bing"

    override suspend fun search(query: String, limit: Int): ProviderResult =
        withContext(Dispatchers.IO) {
            if (limit <= 0) return@withContext ProviderResult.Success(emptyList())
            val url = ENDPOINT.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("format", "rss")
                .addQueryParameter("count", limit.coerceIn(1, 20).toString())
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", ACCEPT)
                .header("Accept-Language", ACCEPT_LANGUAGE)
                .get()
                .build()
            try {
                client.newCall(request).awaitResponse().use { response ->
                    if (!response.isSuccessful) return@use searchHttpFailure(response.code)
                    val body = response.body.string()
                    val results = parse(body, limit)
                    when {
                        results.isNotEmpty() -> ProviderResult.Success(results)
                        looksBlocked(body) -> ProviderResult.Failure("blocked by bot check or captcha page")
                        else -> ProviderResult.Failure("no results")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchExceptionFailure(e)
            }
        }

    /** Pure parser for both RSS (`item`) and Atom (`entry`) feeds, testable without network. */
    internal fun parse(xml: String, limit: Int): List<SearchResult> {
        if (xml.isBlank() || limit <= 0) return emptyList()
        return try {
            val document = Jsoup.parse(xml, "", Parser.xmlParser())
            val entries = document.getAllElements().filter {
                val tag = it.tagName().substringAfterLast(':').lowercase()
                tag == "item" || tag == "entry"
            }
            val results = entries.mapNotNull { entry ->
                val title = cleanTitle(firstText(entry, "title"))
                if (title.isEmpty()) return@mapNotNull null
                val link = linkOf(entry)
                val url = SearchUrls.resolve(link, baseUri = "https://www.bing.com/")
                    ?: return@mapNotNull null
                val snippet = cleanSnippet(firstText(entry, "description", "summary", "content"))
                SearchResult(title = title, url = url, snippet = snippet)
            }
            SearchUrls.dedupe(results, limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun firstText(entry: Element, vararg localNames: String): String {
        for (name in localNames) {
            val found = entry.getAllElements().firstOrNull { element ->
                element !== entry &&
                    element.tagName().substringAfterLast(':').lowercase() == name
            }
            if (found != null) {
                val text = found.text()
                if (text.isNotBlank()) return text
            }
        }
        return ""
    }

    private fun linkOf(entry: Element): String {
        val links = entry.getAllElements().filter { element ->
            element !== entry &&
                element.tagName().substringAfterLast(':').lowercase() == "link"
        }
        // RSS: <link>https://...</link>
        links.firstOrNull { it.text().isNotBlank() }?.text()?.trim()?.let { return it }
        // Atom: <link rel="alternate" href="https://..."/>; skip self and enclosure links.
        val withHref = links.filter { it.attr("href").isNotBlank() }
        val alternate = withHref.firstOrNull {
            val rel = it.attr("rel").trim().lowercase()
            rel.isEmpty() || rel == "alternate"
        } ?: withHref.firstOrNull {
            val rel = it.attr("rel").trim().lowercase()
            rel != "self" && rel != "enclosure"
        }
        return alternate?.attr("href")?.trim().orEmpty()
    }

    // XML title text is already decoded; parsing it as HTML again would eat literal tags.
    private fun cleanTitle(text: String): String = HtmlText.collapseWhitespace(text)

    // Feed descriptions carry raw HTML fragments (CDATA or escaped), so strip their markup.
    private fun cleanSnippet(text: String): String = HtmlText.plain(text)

    private fun looksBlocked(body: String): Boolean {
        val lower = body.lowercase()
        return lower.contains("captcha") ||
            lower.contains("unusual traffic") ||
            lower.contains("verify you are human") ||
            lower.contains("bot detection")
    }

    companion object {
        private const val ENDPOINT = "https://www.bing.com/search"
        private const val ACCEPT =
            "application/rss+xml, application/xml;q=0.9, text/xml;q=0.8, */*;q=0.1"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(WebSearch.PROVIDER_CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(WebSearch.PROVIDER_READ_TIMEOUT_S, TimeUnit.SECONDS)
            .callTimeout(WebSearch.PROVIDER_CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }
}
