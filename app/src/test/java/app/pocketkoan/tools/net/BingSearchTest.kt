package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BingSearchTest {

    private val rss = """
        <?xml version="1.0" encoding="utf-8"?>
        <rss version="2.0"><channel>
          <item>
            <title>Kotlin Coroutines Guide</title>
            <link>https://example.com/coroutines</link>
            <description><![CDATA[Official <b>guide</b> to coroutines.]]></description>
          </item>
          <item>
            <title>Flow vs RxJava</title>
            <link>https://example.com/flow</link>
            <description>A &lt;b&gt;comparison&lt;/b&gt; of streams.</description>
          </item>
          <item>
            <title>Ignored unsafe link</title>
            <link>javascript:alert(1)</link>
            <description>should be skipped</description>
          </item>
        </channel></rss>
    """.trimIndent()

    @Test
    fun parsesTitlesLinksAndCleanSnippets() {
        val results = BingSearch().parse(rss, limit = 10)

        assertThat(results).hasSize(2)
        assertThat(results[0].title).isEqualTo("Kotlin Coroutines Guide")
        assertThat(results[0].url).isEqualTo("https://example.com/coroutines")
        assertThat(results[0].snippet).isEqualTo("Official guide to coroutines.")
        assertThat(results[1].snippet).isEqualTo("A comparison of streams.")
    }

    @Test
    fun skipsNonHttpTargets() {
        val results = BingSearch().parse(rss, limit = 10)

        assertThat(results.map { it.url }).doesNotContain("javascript:alert(1)")
    }

    @Test
    fun respectsTheLimit() {
        assertThat(BingSearch().parse(rss, limit = 1)).hasSize(1)
    }

    @Test
    fun brokenXmlYieldsNothing() {
        assertThat(BingSearch().parse("<rss><channel>", 10)).isEmpty()
        assertThat(BingSearch().parse("", 10)).isEmpty()
        assertThat(BingSearch().parse("<html><body>blocked</body></html>", 10)).isEmpty()
    }

    @Test
    fun reportsItsNameForTheChain() {
        assertThat(BingSearch().name).isEqualTo("bing")
    }
}
