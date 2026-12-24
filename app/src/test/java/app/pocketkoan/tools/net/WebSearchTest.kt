package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test

class WebSearchTest {

    private class Fixed(
        override val name: String,
        private val results: List<SearchResult> = emptyList(),
        private val failure: String? = null,
        private val crash: Boolean = false,
    ) : SearchProvider {
        override suspend fun search(query: String, limit: Int): ProviderResult {
            if (crash) error("provider exploded")
            failure?.let { return ProviderResult.Failure(it) }
            return ProviderResult.Success(results)
        }
    }

    private fun result(title: String) = SearchResult(title, "https://example.com/$title", "s")

    @Test
    fun firstNonEmptyProviderWinsAndIsReported() {
        runBlocking {
            val search = WebSearch(
                listOf(
                    Fixed("empty", emptyList()),
                    Fixed("second", listOf(result("a"))),
                    Fixed("never", listOf(result("b"))),
                ),
            )

            val outcome = search.search("kotlin")

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.provider).isEqualTo("second")
            assertThat(outcome.results.map { it.title }).containsExactly("a")
            assertThat(outcome.attempts.map { it.provider }).containsExactly("empty", "second").inOrder()
            assertThat(outcome.attempts[0].ok).isFalse()
            assertThat(outcome.attempts[0].reason).isEqualTo("no results")
            assertThat(outcome.attempts[1].ok).isTrue()
        }
    }

    @Test
    fun aThrowingProviderIsSkipped() {
        runBlocking {
            val search = WebSearch(
                listOf(
                    Fixed("broken", emptyList(), crash = true),
                    Fixed("working", listOf(result("ok"))),
                ),
            )

            val outcome = search.search("kotlin")

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.provider).isEqualTo("working")
            assertThat(outcome.attempts.first().reason).contains("provider exploded")
        }
    }

    @Test
    fun allProvidersEmptyIsAFailureWithAReasonForEach() {
        runBlocking {
            val search = WebSearch(listOf(Fixed("a", emptyList()), Fixed("b", emptyList())))

            val outcome = search.search("ничего не найдено")

            assertThat(outcome.ok).isFalse()
            assertThat(outcome.provider).isEqualTo("none")
            assertThat(outcome.error).isEqualTo("all providers failed: a: no results; b: no results")
            assertThat(outcome.results).isEmpty()
            assertThat(outcome.attempts).hasSize(2)
            assertThat(outcome.attempts[0].reason).isEqualTo("no results")
            assertThat(outcome.attempts[1].reason).isEqualTo("no results")
        }
    }

    @Test
    fun providerFailureReasonsAreKeptForTheModel() {
        runBlocking {
            val search = WebSearch(
                listOf(
                    Fixed("bing", failure = "HTTP 403 (access denied)"),
                    Fixed("duckduckgo-html", failure = "timeout"),
                    Fixed("duckduckgo-lite", failure = "bot challenge / captcha page"),
                ),
            )

            val outcome = search.search("kotlin coroutines")

            assertThat(outcome.ok).isFalse()
            assertThat(outcome.provider).isEqualTo("none")
            assertThat(outcome.attempts.map { it.provider })
                .containsExactly("bing", "duckduckgo-html", "duckduckgo-lite").inOrder()
            assertThat(outcome.attempts.map { it.reason }).containsExactly(
                "HTTP 403 (access denied)",
                "timeout",
                "bot challenge / captcha page",
            ).inOrder()
            assertThat(outcome.error).contains("bing: HTTP 403 (access denied)")
            assertThat(outcome.error).contains("duckduckgo-html: timeout")
            assertThat(outcome.error).contains("duckduckgo-lite: bot challenge / captcha page")
        }
    }

    @Test
    fun failedProvidersBeforeTheAnswerAreReportedAsAttempts() {
        runBlocking {
            val search = WebSearch(
                listOf(
                    Fixed("bing", failure = "HTTP 429 (rate limited)"),
                    Fixed("wikipedia", listOf(result("wiki"))),
                ),
            )

            val outcome = search.search("kotlin")

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.provider).isEqualTo("wikipedia")
            assertThat(outcome.attempts.map { it.ok }).containsExactly(false, true).inOrder()
            assertThat(outcome.attempts[0].reason).isEqualTo("HTTP 429 (rate limited)")
            assertThat(outcome.attempts[1].results).isEqualTo(1)
        }
    }

    @Test
    fun dedupesByNormalizedUrlAndDropsInvalidLinks() {
        runBlocking {
            val results = listOf(
                SearchResult("First", "https://example.com/page?utm_source=x#top", "a"),
                SearchResult("Duplicate", "https://example.com/page", "b"),
                SearchResult("Script", "javascript:alert(1)", "c"),
                SearchResult("Broken", "not a url", "d"),
                SearchResult("Blank title", "https://example.org/blank", "e"),
                SearchResult("Second", "https://example.org/other", "d"),
            ).map { if (it.title == "Blank title") it.copy(title = "  ") else it }
            val search = WebSearch(listOf(Fixed("a", results)))

            val outcome = search.search("q")

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.results.map { it.title }).containsExactly("First", "Second").inOrder()
            assertThat(outcome.results[0].url).isEqualTo("https://example.com/page")
            assertThat(outcome.results[1].url).isEqualTo("https://example.org/other")
        }
    }

    @Test
    fun aProviderWithOnlyInvalidLinksFallsBackToTheNext() {
        runBlocking {
            val search = WebSearch(
                listOf(
                    Fixed("bad", listOf(SearchResult("X", "javascript:alert(1)", ""))),
                    Fixed("good", listOf(result("ok"))),
                ),
            )

            val outcome = search.search("q")

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.provider).isEqualTo("good")
            assertThat(outcome.results.map { it.title }).containsExactly("ok")
        }
    }

    @Test
    fun capsResultsAtTheDefaultMaximum() {
        runBlocking {
            val many = (1..15).map { result("r$it") }
            val search = WebSearch(listOf(Fixed("a", many)))

            val outcome = search.search("x", limit = 20)

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.results).hasSize(WebSearch.MAX_RESULTS)
            assertThat(WebSearch.MAX_RESULTS).isEqualTo(8)
        }
    }

    @Test
    fun nonPositiveLimitIsRejected() {
        runBlocking {
            val search = WebSearch(listOf(Fixed("a", listOf(result("x")))))

            val outcome = search.search("x", limit = 0)

            assertThat(outcome.ok).isFalse()
            assertThat(outcome.provider).isEqualTo("none")
            assertThat(outcome.error).contains("limit")
            assertThat(outcome.results).isEmpty()
        }
    }

    @Test
    fun blankQueryShortCircuits() {
        runBlocking {
            val search = WebSearch(listOf(Fixed("a", listOf(result("x")))))

            val outcome = search.search("   ")

            assertThat(outcome.ok).isFalse()
            assertThat(outcome.provider).isEqualTo("none")
            assertThat(outcome.error).isEqualTo("empty query")
            assertThat(outcome.results).isEmpty()
        }
    }

    @Test
    fun limitIsPassedThrough() {
        runBlocking {
            val many = (1..20).map { result("r$it") }
            val search = WebSearch(listOf(Fixed("a", many)))

            assertThat(search.search("x", limit = 3).results).hasSize(3)
        }
    }

    @Test
    fun aSlowProviderCannotHoldTheWholeChainPastTheBudget() {
        runBlocking {
            val slow = object : SearchProvider {
                override val name: String = "slow"
                override suspend fun search(query: String, limit: Int): ProviderResult {
                    delay(5_000)
                    return ProviderResult.Success(listOf(result("late")))
                }
            }
            val search = WebSearch(
                providers = listOf(slow, Fixed("never", listOf(result("b")))),
                totalBudgetMs = 120,
            )
            val started = System.nanoTime()

            val outcome = search.search("kotlin")

            assertThat(outcome.ok).isFalse()
            assertThat(outcome.results).isEmpty()
            assertThat(outcome.error).contains("longer than")
            // The later provider is not even tried once the budget is spent.
            assertThat(outcome.attempts.map { it.provider }).doesNotContain("never")
            assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(3_000)
        }
    }
}
