package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HtmlTextTest {

    @Test
    fun readsTitleFromTitleElement() {
        val page = extract("<p>Body</p>", head = "<title>My Page</title>")

        assertThat(page.title).isEqualTo("My Page")
    }

    @Test
    fun fallsBackToOpenGraphTitle() {
        val page = extract(
            "<p>Body</p>",
            head = """<meta property="og:title" content="OG Title">""",
        )

        assertThat(page.title).isEqualTo("OG Title")
    }

    @Test
    fun fallsBackToHostWhenNoTitleExists() {
        val page = HtmlText.extract(
            "<html><body><p>Body without a title.</p></body></html>",
            "https://example.com/article",
            20_000,
        )

        assertThat(page.title).isEqualTo("example.com")
    }

    @Test
    fun removesScriptStyleNavAndFooter() {
        val page = extract(
            """
            <nav>Menu</nav>
            <style>.secret { color: red; }</style>
            <script>secret()</script>
            <main><p>Visible text</p></main>
            <footer>Footer</footer>
            """.trimIndent(),
        )

        assertThat(page.text).contains("Visible text")
        assertThat(page.text).doesNotContain("Menu")
        assertThat(page.text).doesNotContain("Footer")
        assertThat(page.text).doesNotContain("secret")
    }

    @Test
    fun preservesParagraphOrder() {
        val page = extract("<p>First paragraph.</p><p>Second paragraph.</p>")

        assertThat(page.text.indexOf("First paragraph."))
            .isLessThan(page.text.indexOf("Second paragraph."))
    }

    @Test
    fun decodesEntities() {
        val page = extract("<p>Tom &amp; Jerry &lt;3</p>")

        assertThat(page.text).contains("Tom & Jerry <3")
    }

    @Test
    fun preservesCyrillic() {
        val cyrillic = "\u041f\u0440\u0438\u0432\u0435\u0442, \u043c\u0438\u0440!"
        val page = extract("<p>$cyrillic</p>")

        assertThat(page.text).contains(cyrillic)
    }

    @Test
    fun keepsInlineMarkupOnOneLine() {
        val page = extract("<p>Hello <b>world</b></p>")

        assertThat(page.text).contains("Hello world")
    }

    @Test
    fun appendsNoteForShortPage() {
        val page = extract("<p>Short page.</p>")

        assertThat(page.text).endsWith(LITTLE_TEXT_NOTE)
    }

    @Test
    fun truncatesLongTextAndFlagsIt() {
        val longBody = "<p>" + "word ".repeat(200) + "</p>"
        val page = extract(longBody, maxChars = 40)

        assertThat(page.truncated).isTrue()
        assertThat(page.text).hasLength(40)
    }

    @Test
    fun extractRawTrimsAndTruncates() {
        val page = HtmlText.extractRaw("  hello  ", 100)
        assertThat(page.text).isEqualTo("hello")
        assertThat(page.truncated).isFalse()

        val cut = HtmlText.extractRaw("abcdef", 3)
        assertThat(cut.text).isEqualTo("abc")
        assertThat(cut.truncated).isTrue()
    }

    private fun extract(
        body: String,
        head: String = "",
        baseUri: String = "https://example.com/page",
        maxChars: Int = 20_000,
    ): ExtractedPage =
        HtmlText.extract("<html><head>$head</head><body>$body</body></html>", baseUri, maxChars)

    private companion object {
        const val LITTLE_TEXT_NOTE =
            "\nNote: little text extracted; the page may need JavaScript or a login."
    }
}
