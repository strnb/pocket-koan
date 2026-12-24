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

    private val atom = """
        <?xml version="1.0" encoding="utf-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom">
          <title>Bing: kotlin</title>
          <entry>
            <title>Atom &amp; Title</title>
            <link rel="self" href="https://www.bing.com/self"/>
            <link rel="alternate" href="https://example.org/atom"/>
            <summary>&lt;b&gt;Summary&lt;/b&gt; text for the entry.</summary>
          </entry>
          <entry>
            <title>Second entry</title>
            <link href="https://example.org/second"/>
            <content type="html">&lt;p&gt;Content body.&lt;/p&gt;</content>
          </entry>
        </feed>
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
    fun parsesAtomEntriesAndPrefersAlternateLinks() {
        val results = BingSearch().parse(atom, limit = 10)

        assertThat(results).hasSize(2)
        assertThat(results[0].title).isEqualTo("Atom & Title")
        assertThat(results[0].url).isEqualTo("https://example.org/atom")
        assertThat(results[0].snippet).isEqualTo("Summary text for the entry.")
        assertThat(results[1].title).isEqualTo("Second entry")
        assertThat(results[1].url).isEqualTo("https://example.org/second")
        assertThat(results[1].snippet).isEqualTo("Content body.")
    }

    @Test
    fun decodesEntitiesInTitlesOnceAndCleansRawHtmlSnippets() {
        val xml = """
            <rss><channel><item>
              <title>It&amp;#39;s fine &amp;amp; simple</title>
              <link>https://example.com/entities</link>
              <description><![CDATA[<p>Tom &amp; Jerry &lt;3</p>]]></description>
            </item></channel></rss>
        """.trimIndent()

        val results = BingSearch().parse(xml, limit = 10)

        assertThat(results).hasSize(1)
        // XML decoding happens once; the title must not be parsed as HTML a second time.
        assertThat(results[0].title).isEqualTo("It&#39;s fine &amp; simple")
        assertThat(results[0].snippet).isEqualTo("Tom & Jerry <3")
    }

    @Test
    fun keepsLiteralScriptTagInTitle() {
        val xml = """
            <rss><channel><item>
              <title>HTML &lt;script&gt; Tag</title>
              <link>https://example.com/script-tag</link>
              <description><![CDATA[<p>The <b>script</b> element.</p>]]></description>
            </item></channel></rss>
        """.trimIndent()

        val results = BingSearch().parse(xml, limit = 10)

        assertThat(results).hasSize(1)
        assertThat(results[0].title).isEqualTo("HTML <script> Tag")
        assertThat(results[0].snippet).isEqualTo("The script element.")
    }

    @Test
    fun deduplicatesNormalizedLinks() {
        val xml = """
            <rss><channel>
              <item><title>One</title><link>https://example.com/a?utm_source=x#top</link></item>
              <item><title>Duplicate</title><link>https://example.com/a</link></item>
              <item><title>Two</title><link>https://example.com/b</link></item>
            </channel></rss>
        """.trimIndent()

        val results = BingSearch().parse(xml, limit = 10)

        assertThat(results.map { it.title }).containsExactly("One", "Two").inOrder()
        assertThat(results[0].url).isEqualTo("https://example.com/a")
    }

    @Test
    fun respectsTheLimit() {
        assertThat(BingSearch().parse(rss, limit = 1)).hasSize(1)
        assertThat(BingSearch().parse(rss, limit = 0)).isEmpty()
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
