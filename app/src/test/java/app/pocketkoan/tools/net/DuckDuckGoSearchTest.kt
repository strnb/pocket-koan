package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DuckDuckGoSearchTest {

    private val htmlResults = """
        <html><body>
        <div class="results">
          <div class="result result--ad result--ad--small">
            <h2 class="result__title">
              <a class="result__a" href="https://duckduckgo.com/y.js?ad_domain=shop.example&amp;u3=xyz">Buy Ad Thing</a>
            </h2>
            <a class="result__snippet" href="https://duckduckgo.com/y.js?ad_domain=shop.example">Sponsored snippet.</a>
          </div>
          <div class="result results_links results_links_deep web-result">
            <h2 class="result__title">
              <a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fkotlinlang.org%2Fdocs%2Fcoroutines-guide.html&amp;rut=abc">Kotlin coroutines guide &amp; tutorial</a>
            </h2>
            <a class="result__snippet" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fkotlinlang.org%2Fdocs%2Fcoroutines-guide.html">Official <b>guide</b> to coroutines &amp; more.</a>
          </div>
          <div class="result results_links">
            <h2 class="result__title">
              <a class="result__a" href="https://example.org/direct?a=1&amp;utm_source=test#frag">Direct result</a>
            </h2>
            <div class="result__snippet">Direct <b>snippet</b> text.</div>
          </div>
          <div class="result results_links">
            <h2 class="result__title">
              <a class="result__a" href="javascript:alert(1)">Unsafe result</a>
            </h2>
            <div class="result__snippet">Must be skipped.</div>
          </div>
        </div>
        </body></html>
    """.trimIndent()

    private val liteResults = """
        <html><body><table>
          <tr><td><a rel="nofollow" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa&amp;rut=x" class="result-link">First <b>Result</b></a></td></tr>
          <tr><td class="result-snippet">Snippet for <b>first</b> &amp; more.</td></tr>
          <tr><td><span class="link-text">example.com</span></td></tr>
          <tr><td><a rel="nofollow" href="https://duckduckgo.com/y.js?ad_domain=shop.example" class="result-link">Sponsored result</a></td></tr>
          <tr><td class="result-snippet">Ad snippet must not be used.</td></tr>
          <tr><td><a rel="nofollow" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fb&amp;rut=y" class="result-link">Second</a></td></tr>
          <tr><td class="result-snippet">Second snippet.</td></tr>
        </table></body></html>
    """.trimIndent()

    @Test
    fun parsesHtmlResultsUnwrapsRedirectsAndSkipsAds() {
        val results = DuckDuckGoSearch(DuckDuckGoEndpoint.Html).parse(htmlResults, limit = 10)

        assertThat(results).hasSize(2)
        assertThat(results[0].title).isEqualTo("Kotlin coroutines guide & tutorial")
        assertThat(results[0].url).isEqualTo("https://kotlinlang.org/docs/coroutines-guide.html")
        assertThat(results[0].snippet).isEqualTo("Official guide to coroutines & more.")
        assertThat(results[1].title).isEqualTo("Direct result")
        assertThat(results[1].url).isEqualTo("https://example.org/direct?a=1")
        assertThat(results[1].snippet).isEqualTo("Direct snippet text.")
        assertThat(results.map { it.title }).doesNotContain("Buy Ad Thing")
        assertThat(results.map { it.title }).doesNotContain("Unsafe result")
    }

    @Test
    fun parsesLiteResultsAndPairsSnippetsByOrder() {
        val results = DuckDuckGoSearch(DuckDuckGoEndpoint.Lite).parse(liteResults, limit = 10)

        assertThat(results).hasSize(2)
        assertThat(results[0].title).isEqualTo("First Result")
        assertThat(results[0].url).isEqualTo("https://example.com/a")
        assertThat(results[0].snippet).isEqualTo("Snippet for first & more.")
        assertThat(results[1].title).isEqualTo("Second")
        assertThat(results[1].url).isEqualTo("https://example.org/b")
        assertThat(results[1].snippet).isEqualTo("Second snippet.")
    }

    @Test
    fun keepsLiteralScriptTextInTitlesAndSnippets() {
        val html = """
            <html><body>
            <div class="result">
              <a class="result__a" href="https://example.com/html">HTML &lt;script&gt; Tag</a>
              <div class="result__snippet">The &lt;script&gt; element &amp; its attributes.</div>
            </div>
            </body></html>
        """.trimIndent()
        val lite = """
            <html><body><table>
              <tr><td><a class="result-link" href="https://example.org/lite">Using &lt;script&gt; tags</a></td></tr>
              <tr><td class="result-snippet">Keep &lt;script&gt; visible.</td></tr>
            </table></body></html>
        """.trimIndent()

        val htmlResults = DuckDuckGoSearch(DuckDuckGoEndpoint.Html).parse(html, limit = 10)
        val liteResults = DuckDuckGoSearch(DuckDuckGoEndpoint.Lite).parse(lite, limit = 10)

        assertThat(htmlResults).hasSize(1)
        assertThat(htmlResults[0].title).isEqualTo("HTML <script> Tag")
        assertThat(htmlResults[0].snippet).isEqualTo("The <script> element & its attributes.")
        assertThat(liteResults).hasSize(1)
        assertThat(liteResults[0].title).isEqualTo("Using <script> tags")
        assertThat(liteResults[0].snippet).isEqualTo("Keep <script> visible.")
    }

    @Test
    fun dedupesByNormalizedUrlAndRespectsLimit() {
        val duplicate = """
            <html><body>
            <div class="result"><a class="result__a" href="https://example.com/a">First</a><div class="result__snippet">one</div></div>
            <div class="result"><a class="result__a" href="https://example.com/a?utm_source=abc#x">Duplicate</a><div class="result__snippet">two</div></div>
            <div class="result"><a class="result__a" href="https://example.com/b">Second</a><div class="result__snippet">three</div></div>
            </body></html>
        """.trimIndent()

        val limited = DuckDuckGoSearch().parse(duplicate, limit = 1)
        val all = DuckDuckGoSearch().parse(duplicate, limit = 10)

        assertThat(limited.map { it.title }).containsExactly("First")
        assertThat(all.map { it.title }).containsExactly("First", "Second").inOrder()
    }

    @Test
    fun brokenOrEmptyPagesYieldNothing() {
        assertThat(DuckDuckGoSearch().parse("", 10)).isEmpty()
        assertThat(DuckDuckGoSearch().parse("<html><body>No results found.</body></html>", 10)).isEmpty()
        assertThat(DuckDuckGoSearch().parse(htmlResults, 0)).isEmpty()
    }

    @Test
    fun reportsEndpointSpecificNamesForTheChain() {
        assertThat(DuckDuckGoSearch(DuckDuckGoEndpoint.Html).name).isEqualTo("duckduckgo-html")
        assertThat(DuckDuckGoSearch(DuckDuckGoEndpoint.Lite).name).isEqualTo("duckduckgo-lite")
    }
}
