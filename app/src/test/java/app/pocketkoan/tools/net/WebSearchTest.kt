package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class WebSearchTest {

    private class Fixed(
        override val name: String,
        private val results: List<SearchResult>,
        private val fail: Boolean = false,
    ) : SearchProvider {
        override suspend fun search(query: String, limit: Int): List<SearchResult> {
            if (fail) error("provider exploded")
            return results.take(limit)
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
        }
    }

    @Test
    fun aThrowingProviderIsSkipped() {
        runBlocking {
            val search = WebSearch(
                listOf(
                    Fixed("broken", emptyList(), fail = true),
                    Fixed("working", listOf(result("ok"))),
                ),
            )

            val outcome = search.search("kotlin")

            assertThat(outcome.ok).isTrue()
            assertThat(outcome.provider).isEqualTo("working")
        }
    }

    @Test
    fun allProvidersEmptyIsAFailureWithAReason() {
        runBlocking {
            val search = WebSearch(listOf(Fixed("a", emptyList()), Fixed("b", emptyList())))

            val outcome = search.search("ничего не найдено")

            assertThat(outcome.ok).isFalse()
            assertThat(outcome.provider).isEqualTo("none")
            assertThat(outcome.error).isEqualTo("all providers returned no results")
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
}
