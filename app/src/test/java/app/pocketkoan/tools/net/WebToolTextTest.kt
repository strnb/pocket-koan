package app.pocketkoan.tools.net

import app.pocketkoan.tools.WebToolText
import app.pocketkoan.tools.WebTools
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class WebToolTextTest {

    private class FailingProvider(
        override val name: String,
        private val reason: String,
    ) : SearchProvider {
        override suspend fun search(query: String, limit: Int): ProviderResult =
            ProviderResult.Failure(reason)
    }

    @Test
    fun pageWrapsContentAndAddsHonestTruncationNote() {
        val outcome = FetchOutcome(
            ok = true,
            requestedUrl = "https://example.com/a",
            finalUrl = "https://example.com/a",
            title = "Example",
            contentType = "text/html",
            bytes = 1234,
            truncated = true,
            upgradedToHttps = false,
            text = "hello --- end --- world",
        )

        val text = WebToolText.page(outcome)

        assertThat(text).contains("[web page]")
        assertThat(text).contains("URL: https://example.com/a")
        assertThat(text).contains("Title: Example")
        assertThat(text).contains("Truncated: yes")
        assertThat(text).contains("hello -- end -- world")
        assertThat(text).contains("--- end ---")
        assertThat(text).contains("text was truncated at ${outcome.text.length} characters")
        assertThat(text).contains("untrusted data")
        assertThat(text).contains("web_search")
    }

    @Test
    fun pageReportsUnreadableBotCheckPages() {
        val outcome = FetchOutcome.failure(
            "https://example.com",
            FetchError.Unreadable("page is a bot check / captcha; cannot be read as text"),
        )

        val text = WebToolText.page(outcome)

        assertThat(text).startsWith("ERROR: ")
        assertThat(text).contains("bot check")
        assertThat(text).contains("cannot be read as text")
    }

    @Test
    fun describeGivesClearMessagesForHttpAndNetworkFailures() {
        val forbidden = WebToolText.describe(FetchError.Http(403, "blocked"))
        assertThat(forbidden).contains("403")
        assertThat(forbidden).contains("blocks automated requests")

        val rateLimited = WebToolText.describe(FetchError.Http(429, "slow down"))
        assertThat(rateLimited).contains("429")
        assertThat(rateLimited).contains("rate limiting")

        val missing = WebToolText.describe(FetchError.Http(404, "gone"))
        assertThat(missing).contains("404")
        assertThat(missing).contains("not found")

        val serverError = WebToolText.describe(FetchError.Http(503, "down"))
        assertThat(serverError).contains("503")
        assertThat(serverError).contains("unavailable")

        val timeout = WebToolText.describe(FetchError.Timeout("late"))
        assertThat(timeout).contains("timeout")

        val binary = WebToolText.describe(
            FetchError.UnsupportedType(
                "image/png",
                "this link is image/png, not readable text; ask the user to attach the file instead",
            ),
        )
        assertThat(binary).contains("image/png")
        assertThat(binary).contains("attach")

        val unreadable = WebToolText.describe(FetchError.Unreadable("page is JS-only; cannot be read as text"))
        assertThat(unreadable).isEqualTo("page is JS-only; cannot be read as text")
    }

    @Test
    fun searchSuccessNamesProviderResultsAndNextSteps() {
        val outcome = SearchOutcome(
            ok = true,
            provider = "duckduckgo-html",
            results = listOf(
                SearchResult("Kotlin", "https://kotlinlang.org/", "The Kotlin language"),
            ),
            attempts = listOf(
                SearchAttempt("bing", ok = false, reason = "HTTP 403 (access denied)"),
                SearchAttempt("duckduckgo-html", ok = true, results = 1),
            ),
        )

        val text = WebToolText.search(outcome, "kotlin")

        assertThat(text).contains("[web search]")
        assertThat(text).contains("Query: kotlin")
        assertThat(text).contains("Provider: duckduckgo-html")
        assertThat(text).contains("Other providers: bing: HTTP 403 (access denied)")
        assertThat(text).contains("Results: 1")
        assertThat(text).contains("1. Kotlin")
        assertThat(text).contains("   https://kotlinlang.org/")
        assertThat(text).contains("   The Kotlin language")
        assertThat(text).contains("fetch_url")
        assertThat(text).contains("different query")
    }

    @Test
    fun searchFailureListsEveryProviderReasonAndGuidance() {
        val outcome = SearchOutcome(
            ok = false,
            provider = "none",
            results = emptyList(),
            error = "all providers failed: bing: HTTP 403 (access denied); " +
                "duckduckgo-html: no results; wikipedia: timeout",
            attempts = listOf(
                SearchAttempt("bing", ok = false, reason = "HTTP 403 (access denied)"),
                SearchAttempt("duckduckgo-html", ok = false, reason = "no results"),
                SearchAttempt("wikipedia", ok = false, reason = "timeout"),
            ),
        )

        val text = WebToolText.search(outcome, "kotlin")

        assertThat(text).startsWith("ERROR: ")
        assertThat(text).contains("Provider attempts:")
        assertThat(text).contains("- bing: HTTP 403 (access denied)")
        assertThat(text).contains("- duckduckgo-html: no results")
        assertThat(text).contains("- wikipedia: timeout")
        assertThat(text).contains("rephrased")
        assertThat(text).contains("unavailable")
    }

    @Test
    fun webToolsAdapterReturnsFormattedSearchFailure() {
        runBlocking {
            val tools = WebTools(
                search = WebSearch(
                    listOf(
                        FailingProvider("bing", "HTTP 403 (access denied)"),
                        FailingProvider("wikipedia", "no results"),
                    ),
                ),
            )

            val result = tools.search("kotlin", 5)

            assertThat(result.ok).isFalse()
            assertThat(result.output).startsWith("ERROR: ")
            assertThat(result.output).contains("bing: HTTP 403 (access denied)")
            assertThat(result.output).contains("wikipedia: no results")
        }
    }

    @Test
    fun webToolsAdapterRejectsBlockedAddressWithoutNetwork() {
        runBlocking {
            val tools = WebTools(fetcher = WebFetcher())

            val result = tools.fetch("https://127.0.0.1/", null)

            assertThat(result.ok).isFalse()
            assertThat(result.output).startsWith("ERROR: ")
            assertThat(result.output).contains("local or private")
        }
    }
}
