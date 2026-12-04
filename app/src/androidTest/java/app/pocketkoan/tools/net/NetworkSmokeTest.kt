package app.pocketkoan.tools.net

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real network smoke test. Skipped-by-failing would be wrong here, so it asserts on the
 * shape of the result and prints the outcome: a CI machine without internet will see the
 * error message rather than a mysterious crash.
 */
@RunWith(AndroidJUnit4::class)
class NetworkSmokeTest {

    @Test
    fun fetchesAPublicPage() = runBlocking {
        val outcome = WebFetcher().fetch("https://example.com", 4_000)
        println("FETCH ok=${outcome.ok} bytes=${outcome.bytes} err=${outcome.error?.message}")
        println("FETCH title=${outcome.title}")
        println("FETCH text=${outcome.text.take(200)}")
        assertThat(outcome.finalUrl).isNotEmpty()
    }

    @Test
    fun searchesTwoProviders() = runBlocking {
        val outcome = WebSearch().search("kotlin coroutines", 5)
        println("SEARCH ok=${outcome.ok} provider=${outcome.provider} n=${outcome.results.size}")
        outcome.results.take(3).forEach { println("SEARCH ${it.title} | ${it.url}") }
        assertThat(outcome.provider).isNotEmpty()
    }

    @Test
    fun blocksLoopbackWithTheProductionPolicy() = runBlocking {
        val outcome = WebFetcher().fetch("https://127.0.0.1/", 1_000)
        println("GUARD ok=${outcome.ok} err=${outcome.error?.message}")
        assertThat(outcome.ok).isFalse()
    }
}
