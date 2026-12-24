package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import java.nio.charset.Charset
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

    @Test
    fun prefersArticleAndDropsSiteChrome() {
        val longParagraph = "The article explains coroutines in detail and keeps going " +
            "for a while so that the extracted text is clearly readable. ".repeat(3)
        val page = extract(
            """
            <header>Site header navigation</header>
            <nav>Home About Contact</nav>
            <div class="sidebar">Subscribe to our newsletter</div>
            <article>
              <h1>Coroutines Explained</h1>
              <p>$longParagraph</p>
              <h2>Sections</h2>
              <ul><li>First item</li><li>Second item</li></ul>
              <pre><code>fun main() {
                  println("hi")
              }</code></pre>
              <p>Final paragraph.</p>
            </article>
            <aside>Related links</aside>
            <footer>Copyright notice</footer>
            """.trimIndent(),
        )

        assertThat(page.blocked).isNull()
        assertThat(page.text).contains("Coroutines Explained")
        assertThat(page.text).contains("Sections")
        assertThat(page.text).contains("First item\n\nSecond item")
        assertThat(page.text).contains("fun main() {\n")
        assertThat(page.text).contains("println(\"hi\")")
        assertThat(page.text).contains("Final paragraph.")
        assertThat(page.text).doesNotContain("Site header")
        assertThat(page.text).doesNotContain("Home About")
        assertThat(page.text).doesNotContain("newsletter")
        assertThat(page.text).doesNotContain("Related links")
        assertThat(page.text).doesNotContain("Copyright")
    }

    @Test
    fun prefersMainAndFallsBackToBodyWhenMainIsTiny() {
        val longText = "Main content sentence that is long enough to be considered " +
            "the primary container of the page. ".repeat(4)
        val withMain = extract(
            "<div>Sidebar promotion text</div><main><h2>Main heading</h2><p>$longText</p></main>",
        )

        assertThat(withMain.text).contains("Main heading")
        assertThat(withMain.text).contains(longText.trim())
        assertThat(withMain.text).doesNotContain("Sidebar promotion text")

        val tinyMain = extract(
            "<main><p>Loading...</p></main><section><p>${"Body article text. ".repeat(25)}</p></section>",
        )
        assertThat(tinyMain.text).contains("Body article text.")
    }

    @Test
    fun keepsListsAndHeadingsAsSeparateLines() {
        val page = extract(
            "<h1>Heading</h1><p>Intro paragraph.</p><ol><li>One</li><li>Two</li></ol>" +
                "<blockquote><p>Quoted line.</p></blockquote>",
        )

        assertThat(page.text).contains("Heading\n\nIntro paragraph.\n\nOne\n\nTwo\n\nQuoted line.")
    }

    @Test
    fun flagsJavaScriptOnlyShellInsteadOfEmptyText() {
        val scripts = "<script>window.__DATA__ = \"" + "x".repeat(5_000) + "\";</script>"
        val page = extract(
            "<div id=\"root\"></div><noscript>You need to enable JavaScript.</noscript>",
            head = scripts,
        )

        assertThat(page.blocked).isEqualTo(PageBlock.JAVASCRIPT_ONLY)
        assertThat(page.text).isEqualTo(HtmlText.JAVASCRIPT_ONLY_MESSAGE)
        assertThat(page.text).contains("JS-only")
        assertThat(page.text).contains("cannot be read as text")
        assertThat(page.truncated).isFalse()
    }

    @Test
    fun flagsBotCheckPage() {
        val page = extract(
            "<div id=\"cf-challenge-running\">Checking your browser before accessing example.com.</div>" +
                "<script>window._cf_chl_opt = {};</script>",
            head = "<title>Just a moment...</title>",
        )

        assertThat(page.blocked).isEqualTo(PageBlock.BOT_CHECK)
        assertThat(page.text).isEqualTo(HtmlText.BOT_CHECK_MESSAGE)
        assertThat(page.title).isEqualTo("Just a moment...")
    }

    @Test
    fun aLongArticleMentioningCaptchaIsNotFlagged() {
        val body = "This article discusses captcha systems and how websites detect bots. ".repeat(8)
        val page = extract("<p>$body</p>", head = "<title>CAPTCHA - Wikipedia</title>")

        assertThat(page.blocked).isNull()
        assertThat(page.text).contains("captcha systems")
    }

    @Test
    fun decodesMetaCharsetFromBytes() {
        val cp1251 = Charset.forName("windows-1251")
        val html = "<html><head><meta charset=\"windows-1251\"><title>Тест</title></head>" +
            "<body><p>Привет, мир! Это страница в кодировке windows-1251, достаточно длинная для проверки.</p></body></html>"
        val page = HtmlText.extractBytes(html.toByteArray(cp1251), null, "https://example.com/", 20_000)

        assertThat(page.title).isEqualTo("Тест")
        assertThat(page.text).contains("Привет, мир!")
    }

    @Test
    fun detectsHttpEquivCharsetFromBytes() {
        val cp1251 = Charset.forName("windows-1251")
        val html = "<html><head><meta http-equiv=\"Content-Type\" content=\"text/html; charset=windows-1251\">" +
            "</head><body><p>Кириллица из http-equiv.</p></body></html>"
        val page = HtmlText.extractBytes(html.toByteArray(cp1251), null, "https://example.com/", 20_000)

        assertThat(page.text).contains("Кириллица из http-equiv.")
    }

    @Test
    fun headerCharsetWinsOverMetaTag() {
        val html = "<html><head><meta charset=\"windows-1251\"></head>" +
            "<body><p>Привет из UTF-8</p></body></html>"
        val page = HtmlText.extractBytes(
            html.toByteArray(Charsets.UTF_8),
            Charsets.UTF_8,
            "https://example.com/",
            20_000,
        )

        assertThat(page.text).contains("Привет из UTF-8")
    }

    @Test
    fun handlesUtf8AndUtf16Boms() {
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "<p>BOM text</p>".toByteArray(Charsets.UTF_8)
        val page8 = HtmlText.extractBytes(utf8, null, "https://example.com/", 20_000)
        assertThat(page8.text).contains("BOM text")
        assertThat(page8.text).doesNotContain("\uFEFF")

        val utf16Text = "<html><body><p>UTF-16 text</p></body></html>"
        val bytes16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            utf16Text.toByteArray(Charsets.UTF_16LE)
        val page16 = HtmlText.extractBytes(bytes16, null, "https://example.com/", 20_000)
        assertThat(page16.text).contains("UTF-16 text")
    }

    @Test
    fun extractRawDecodesHeaderCharsetAndStripsBom() {
        val text = "{\"name\":\"Привет\"}"
        val cp1251 = Charset.forName("windows-1251")
        val page = HtmlText.extractRaw(text.toByteArray(cp1251), cp1251, 100)

        assertThat(page.text).isEqualTo(text)
    }

    @Test
    fun collapseWhitespaceKeepsDecodedTagTextWhilePlainParsesRawHtml() {
        assertThat(HtmlText.collapseWhitespace("  HTML <script> Tag \n ")).isEqualTo("HTML <script> Tag")
        assertThat(HtmlText.plain("Raw <b>HTML</b> &amp; text")).isEqualTo("Raw HTML & text")
    }

    @Test(timeout = 2_000L)
    fun thousandsOfSiblingArticlesCompleteQuickly() {
        val paragraph = "Article body text that is long enough to be treated as a full article candidate. ".repeat(3)
        val html = buildString {
            append("<html><body>")
            repeat(3_000) { index ->
                append("<article><h2>Title $index</h2><p>$paragraph</p></article>")
            }
            append("</body></html>")
        }

        val page = HtmlText.extract(html, "https://example.com/", maxChars = 20_000)

        assertThat(page.blocked).isNull()
        assertThat(page.text).contains("Title 0")
        assertThat(page.truncated).isTrue()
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
