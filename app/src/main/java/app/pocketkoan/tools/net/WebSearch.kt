package app.pocketkoan.tools.net

import java.util.IdentityHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** DuckDuckGo endpoints that work without an API key or JavaScript. */
enum class DuckDuckGoEndpoint(internal val endpoint: String, internal val label: String) {
    Html("https://html.duckduckgo.com/html/", "duckduckgo-html"),
    Lite("https://lite.duckduckgo.com/lite/", "duckduckgo-lite"),
}

/**
 * DuckDuckGo's keyless HTML/Lite endpoints. They are best-effort: bot challenges are
 * reported as failures, never bypassed.
 */
class DuckDuckGoSearch(
    private val endpoint: DuckDuckGoEndpoint = DuckDuckGoEndpoint.Html,
    private val client: OkHttpClient = defaultClient(),
) : SearchProvider {

    override val name: String get() = endpoint.label

    override suspend fun search(query: String, limit: Int): ProviderResult =
        withContext(Dispatchers.IO) {
            if (limit <= 0) return@withContext ProviderResult.Success(emptyList())
            val url = endpoint.endpoint.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", ACCEPT)
                .header("Accept-Language", ACCEPT_LANGUAGE)
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            try {
                client.newCall(request).awaitResponse().use { response ->
                    if (!response.isSuccessful) return@use searchHttpFailure(response.code)
                    val html = response.body.string()
                    val results = parse(html, limit, baseUri = endpoint.endpoint)
                    when {
                        results.isNotEmpty() -> ProviderResult.Success(results)
                        looksLikeChallenge(html) -> ProviderResult.Failure("bot challenge / captcha page")
                        else -> ProviderResult.Failure("no results")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchExceptionFailure(e)
            }
        }

    /** Pure parser for both the HTML and Lite result pages, testable without network. */
    internal fun parse(
        html: String,
        limit: Int,
        baseUri: String = "https://duckduckgo.com/",
    ): List<SearchResult> {
        if (html.isBlank() || limit <= 0) return emptyList()
        return try {
            val document = Jsoup.parse(html, baseUri)
            val htmlResults = parseHtmlResults(document)
            val results = if (htmlResults.isNotEmpty()) htmlResults else parseLiteResults(document)
            SearchUrls.dedupe(results, limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseHtmlResults(document: Document): List<SearchResult> {
        val primary = document.select("div.result")
        val containers: List<Element> =
            if (primary.isNotEmpty()) primary else document.select("div.web-result")
        if (containers.isEmpty()) return emptyList()
        return containers.mapNotNull { container ->
            if (isAd(container)) return@mapNotNull null
            val anchor = container.selectFirst("a.result__a")
                ?: container.selectFirst("h2 a[href]")
                ?: container.selectFirst("a[href]")
                ?: return@mapNotNull null
            val rawHref = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            val url = SearchUrls.resolve(rawHref) ?: return@mapNotNull null
            val title = clean(anchor.text())
            if (title.isEmpty()) return@mapNotNull null
            val snippet = clean(container.selectFirst(".result__snippet")?.text().orEmpty())
            SearchResult(title = title, url = url, snippet = snippet)
        }
    }

    private fun parseLiteResults(document: Document): List<SearchResult> {
        val anchors = document.select("a.result-link")
        if (anchors.isEmpty()) return emptyList()
        val all = document.getAllElements()
        val positionsByElement = IdentityHashMap<Element, Int>(all.size)
        all.forEachIndexed { position, element -> positionsByElement[element] = position }
        val positions = anchors.map { anchor -> positionsByElement[anchor] ?: -1 }
        return anchors.mapIndexedNotNull { index, anchor ->
            val start = positions[index]
            if (start < 0) return@mapIndexedNotNull null
            if (isAd(anchor)) return@mapIndexedNotNull null
            val row: Element? = anchor.closest("tr") ?: anchor.parent()
            if (row != null && isAd(row)) return@mapIndexedNotNull null
            val rawHref = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            val url = SearchUrls.resolve(rawHref) ?: return@mapIndexedNotNull null
            val title = clean(anchor.text())
            if (title.isEmpty()) return@mapIndexedNotNull null
            val end = positions.getOrNull(index + 1)?.takeIf { it > start } ?: all.size
            val snippet = if (start + 1 < end) {
                all.subList(start + 1, end)
                    .firstOrNull { element ->
                        element.hasClass("result-snippet") ||
                            element.classNames().any { it.contains("result-snippet") }
                    }
                    ?.text()
                    ?.let(::clean)
                    .orEmpty()
            } else {
                ""
            }
            SearchResult(title = title, url = url, snippet = snippet)
        }
    }

    private fun isAd(element: Element): Boolean =
        element.classNames().any { name ->
            val lower = name.lowercase()
            lower == "ad" ||
                lower == "ads" ||
                lower.contains("--ad") ||
                lower.contains("sponsored") ||
                lower.startsWith("advert")
        }

    // Jsoup DOM text is already decoded; parsing it as HTML again would eat literal tags.
    private fun clean(text: String): String = HtmlText.collapseWhitespace(text)

    private fun looksLikeChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return CHALLENGE_MARKERS.any { lower.contains(it) }
    }

    companion object {
        private const val ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

        private val CHALLENGE_MARKERS = listOf(
            "anomaly",
            "bots use duckduckgo",
            "complete the following challenge",
            "search was made by a human",
            "challenge-form",
            "captcha__image",
            "g-recaptcha",
            "h-captcha",
            "verify you are human",
        )

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(WebSearch.PROVIDER_CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(WebSearch.PROVIDER_READ_TIMEOUT_S, TimeUnit.SECONDS)
            .callTimeout(WebSearch.PROVIDER_CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * Tries providers in order and reports which one answered. Every provider's failure
 * reason is kept in [SearchOutcome.attempts] so the model can explain what went wrong
 * instead of receiving a generic "no results".
 */
class WebSearch(
    private val providers: List<SearchProvider> = defaultProviders(),
    /** Overall wall-clock budget for one search across all providers. */
    private val totalBudgetMs: Long = TOTAL_BUDGET_MS,
) {
    suspend fun search(query: String, limit: Int = MAX_RESULTS): SearchOutcome {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return SearchOutcome(
                ok = false,
                provider = "none",
                results = emptyList(),
                error = "empty query",
            )
        }
        if (limit <= 0) {
            return SearchOutcome(
                ok = false,
                provider = "none",
                results = emptyList(),
                error = "limit must be positive",
            )
        }
        val wanted = limit.coerceAtMost(MAX_RESULTS)
        val attempts = ArrayList<SearchAttempt>(providers.size)
        // Each provider has its own 8 s call timeout, but four in a row could still stall
        // the whole turn for over half a minute. The overall budget caps the chain.
        val finished = withTimeoutOrNull(totalBudgetMs) {
            searchProviders(trimmed, wanted, attempts)
        }
        if (finished != null) return finished
        val seconds = (totalBudgetMs + 999) / 1000
        return SearchOutcome(
            ok = false,
            provider = "none",
            results = emptyList(),
            error = "search took longer than $seconds seconds; no provider answered in time",
            attempts = attempts.toList(),
        )
    }

    private suspend fun searchProviders(
        query: String,
        wanted: Int,
        attempts: MutableList<SearchAttempt>,
    ): SearchOutcome {
        for (provider in providers) {
            val result = try {
                provider.search(query, wanted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderResult.Failure("error: ${e.message ?: e::class.simpleName}")
            }
            when (result) {
                is ProviderResult.Success -> {
                    val cleaned = SearchUrls.dedupe(result.results, wanted)
                    if (cleaned.isNotEmpty()) {
                        attempts += SearchAttempt(
                            provider = provider.name,
                            ok = true,
                            results = cleaned.size,
                        )
                        return SearchOutcome(
                            ok = true,
                            provider = provider.name,
                            results = cleaned,
                            attempts = attempts.toList(),
                        )
                    }
                    attempts += SearchAttempt(
                        provider = provider.name,
                        ok = false,
                        reason = "no results",
                    )
                }
                is ProviderResult.Failure -> {
                    attempts += SearchAttempt(
                        provider = provider.name,
                        ok = false,
                        reason = result.reason.ifBlank { "failed" },
                    )
                }
            }
        }

        val summary = if (attempts.isEmpty()) {
            "no search providers configured"
        } else {
            "all providers failed: " +
                attempts.joinToString("; ") { "${it.provider}: ${it.reason}" }
        }
        return SearchOutcome(
            ok = false,
            provider = "none",
            results = emptyList(),
            error = summary,
            attempts = attempts.toList(),
        )
    }

    companion object {
        const val MAX_RESULTS = 8

        const val PROVIDER_CONNECT_TIMEOUT_S = 5L
        const val PROVIDER_READ_TIMEOUT_S = 6L
        const val PROVIDER_CALL_TIMEOUT_S = 8L

        /** Whole chain budget: a stuck search must not freeze the agent for 80 seconds. */
        const val TOTAL_BUDGET_MS = 25_000L

        fun defaultProviders(): List<SearchProvider> = listOf(
            BingSearch(),
            DuckDuckGoSearch(DuckDuckGoEndpoint.Html),
            DuckDuckGoSearch(DuckDuckGoEndpoint.Lite),
            WikipediaSearch(),
        )
    }
}
