package app.pocketkoan.tools.net

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/**
 * Bing's RSS output. It is not a documented API, so a failure is treated as "this
 * provider could not answer": an empty list lets the chain move on.
 */
class BingSearch(
    private val client: OkHttpClient = defaultClient(),
) : SearchProvider {

    override val name: String = "bing"

    override suspend fun search(query: String, limit: Int): List<SearchResult> =
        withContext(Dispatchers.IO) {
            if (limit <= 0) return@withContext emptyList()
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val request = Request.Builder()
                    .url("https://www.bing.com/search?q=$encoded&format=rss")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", ACCEPT)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) parse(response.body.string(), limit) else emptyList()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    /** Pure parser, so the format is testable without network. */
    internal fun parse(xml: String, limit: Int): List<SearchResult> {
        if (xml.isBlank() || limit <= 0) return emptyList()
        return try {
            val document = Jsoup.parse(xml, "", Parser.xmlParser())
            document.select("item").asSequence()
                .mapNotNull { item ->
                    val title = item.selectFirst("title")?.text()?.trim().orEmpty()
                    val link = item.selectFirst("link")?.text()?.trim().orEmpty()
                    if (title.isBlank() || !isHttp(link)) return@mapNotNull null
                    SearchResult(
                        title = title,
                        url = link,
                        snippet = clean(item.selectFirst("description")?.text().orEmpty()),
                    )
                }
                .take(limit)
                .toList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun clean(text: String): String =
        Jsoup.parse(text).text().replace(Regex("\\s+"), " ").trim()

    private fun isHttp(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)

    companion object {
        private const val USER_AGENT =
            "pocket-koan/0.1 (+https://github.com/strnb/pocket-koan)"
        private const val ACCEPT =
            "application/rss+xml, application/xml;q=0.9, */*;q=0.1"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
