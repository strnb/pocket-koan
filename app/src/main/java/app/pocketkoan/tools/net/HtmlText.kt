package app.pocketkoan.tools.net

import java.io.InputStream
import java.net.URI
import java.nio.charset.Charset
import java.util.Collections
import java.util.IdentityHashMap
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/** Why a fetched HTML page could not be read as text. */
enum class PageBlock {
    BOT_CHECK,
    JAVASCRIPT_ONLY,
}

/** A page reduced to readable text. */
data class ExtractedPage(
    val title: String,
    val text: String,
    val truncated: Boolean,
    val blocked: PageBlock? = null,
)

/**
 * HTML to text. No readability scoring: it produces false positives on exactly the pages
 * where accuracy matters (documentation, forum threads), and tuning it needs real traffic
 * to calibrate against. It prefers `<main>`/`<article>` when they carry enough text,
 * strips page chrome, preserves block boundaries and reports bot checks / JS-only shells.
 */
object HtmlText {

    private const val MIN_USEFUL_CHARS = 200
    private const val MIN_CONTAINER_CHARS = 200
    private const val LARGE_HTML_CHARS = 4_000
    private const val CHARSET_SNIFF_BYTES = 8 * 1024

    const val BOT_CHECK_MESSAGE = "page is a bot check / captcha; cannot be read as text"
    const val JAVASCRIPT_ONLY_MESSAGE = "page is JS-only; cannot be read as text"

    private const val LITTLE_TEXT_NOTE =
        "\nNote: little text extracted; the page may need JavaScript or a login."

    private val NOISE = listOf(
        "script", "style", "noscript", "iframe", "svg", "form", "nav", "footer", "header",
        "aside", "template", "canvas", "object", "embed", "[aria-hidden=true]",
        "[role=navigation]", "[role=banner]", "[role=contentinfo]", "[role=complementary]",
        "[hidden]",
    )

    private val BLOCK_TAGS = listOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "li", "pre", "blockquote",
        "td", "th", "dt", "dd", "figcaption", "summary", "caption",
    )

    private val CONTAINER_BLOCKS = listOf(
        "div", "section", "main", "article", "ul", "ol", "dl", "table", "thead",
        "tbody", "tfoot", "tr", "figure", "details",
    )

    private val ALL_BLOCKS = (BLOCK_TAGS + CONTAINER_BLOCKS).toSet()

    private val BOT_TITLE_MARKERS = listOf(
        "just a moment",
        "attention required",
        "checking your browser",
        "checking if the site connection is secure",
        "access denied",
        "security check",
        "bot verification",
        "verify you are human",
        "are you a robot",
        "ddos-guard",
        "please wait while we verify",
        "human verification",
    )

    private val CHALLENGE_MARKERS = listOf(
        "cf-chl",
        "cf_chl",
        "cf-challenge",
        "challenge-platform",
        "cf-browser-verification",
        "cf-turnstile",
        "g-recaptcha",
        "h-captcha",
        "hcaptcha",
        "px-captcha",
        "captcha-delivery",
        "challenge-form",
        "challenge-running",
        "captcha__image",
        "datadome",
        "ddos-guard",
        "sucuri_cloudproxy",
        "geetest",
        "perimeterx",
    )

    private val META_CHARSET = Regex(
        """(?i)<meta[^>]{0,300}?charset\s*=\s*["']?\s*([a-z0-9][a-z0-9._\-]{1,39})""",
    )

    private val XML_ENCODING = Regex(
        """(?i)<\?xml[^>]{0,200}?encoding\s*=\s*["']([a-z0-9][a-z0-9._\-]{1,39})["']""",
    )

    fun extract(html: String, baseUri: String, maxChars: Int): ExtractedPage {
        val document = Jsoup.parse(html, baseUri)
        return fromDocument(document, html, baseUri, maxChars)
    }

    fun extractBytes(
        bytes: ByteArray,
        headerCharset: Charset?,
        baseUri: String,
        maxChars: Int,
    ): ExtractedPage {
        val charset = detectCharset(bytes, headerCharset, sniffHtml = true)
        val html = decode(bytes, charset)
        return extract(html, baseUri, maxChars)
    }

    fun extract(
        stream: InputStream,
        charset: Charset?,
        baseUri: String,
        maxChars: Int,
    ): ExtractedPage = extractBytes(stream.readBytes(), charset, baseUri, maxChars)

    /** Plain text, JSON, XML, CSV: no parsing, just trim and cap. */
    fun extractRaw(text: String, maxChars: Int): ExtractedPage {
        val clean = text.removePrefix("\uFEFF").trim()
        val limit = maxChars.coerceAtLeast(0)
        val cut = clean.length > limit
        return ExtractedPage(
            title = "",
            text = if (cut) clean.take(limit) else clean,
            truncated = cut,
        )
    }

    fun extractRaw(bytes: ByteArray, headerCharset: Charset?, maxChars: Int): ExtractedPage {
        val charset = detectCharset(bytes, headerCharset, sniffHtml = false)
        return extractRaw(decode(bytes, charset), maxChars)
    }

    /** BOM first, then the HTTP header charset, then HTML meta / XML prolog, else UTF-8. */
    internal fun detectCharset(bytes: ByteArray, headerCharset: Charset?, sniffHtml: Boolean): Charset {
        bomCharset(bytes)?.let { return it }
        if (headerCharset != null) return headerCharset
        if (bytes.isEmpty()) return Charsets.UTF_8
        val prefix = String(bytes, 0, minOf(bytes.size, CHARSET_SNIFF_BYTES), Charsets.ISO_8859_1)
        if (sniffHtml) {
            META_CHARSET.find(prefix)?.groupValues?.getOrNull(1)?.let { name ->
                sniffedCharset(name)?.let { return it }
            }
        }
        XML_ENCODING.find(prefix)?.groupValues?.getOrNull(1)?.let { name ->
            sniffedCharset(name)?.let { return it }
        }
        return Charsets.UTF_8
    }

    private fun sniffedCharset(name: String): Charset? {
        val charset = runCatching { Charset.forName(name.trim().lowercase()) }.getOrNull() ?: return null
        // A meta tag cannot turn an ASCII-compatible byte stream into UTF-16; BOM handles that.
        if (charset == Charsets.UTF_16 || charset == Charsets.UTF_16LE || charset == Charsets.UTF_16BE) {
            return null
        }
        return charset
    }

    private fun bomCharset(bytes: ByteArray): Charset? = when {
        bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
            Charsets.UTF_8
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            Charsets.UTF_16LE
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            Charsets.UTF_16BE
        else -> null
    }

    private fun decode(bytes: ByteArray, charset: Charset): String {
        if (bytes.isEmpty()) return ""
        val offset = when {
            charset == Charsets.UTF_8 && bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> 3
            charset == Charsets.UTF_16LE && bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> 2
            charset == Charsets.UTF_16BE && bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> 2
            else -> 0
        }
        return String(bytes, offset, bytes.size - offset, charset).removePrefix("\uFEFF")
    }

    private fun fromDocument(
        document: Document,
        rawHtml: String,
        baseUri: String,
        maxChars: Int,
    ): ExtractedPage {
        val title = titleOf(document, baseUri)

        NOISE.forEach { selector -> document.select(selector).remove() }

        val container = contentContainer(document)
        val lines = ArrayList<String>()
        collectBlocks(container, lines)
        val text = if (lines.isEmpty()) {
            container.text().collapse()
        } else {
            // One blank line between blocks, never more.
            lines.joinToString("\n\n")
        }

        detectBlock(rawHtml, title, text)?.let { block ->
            val message = when (block) {
                PageBlock.BOT_CHECK -> BOT_CHECK_MESSAGE
                PageBlock.JAVASCRIPT_ONLY -> JAVASCRIPT_ONLY_MESSAGE
            }
            return ExtractedPage(
                title = title,
                text = message,
                truncated = false,
                blocked = block,
            )
        }

        val complete = if (text.length < MIN_USEFUL_CHARS) text + LITTLE_TEXT_NOTE else text
        val limit = maxChars.coerceAtLeast(0)
        val truncated = complete.length > limit
        if (truncated) {
            return ExtractedPage(title = title, text = complete.take(limit), truncated = true)
        }
        return ExtractedPage(title = title, text = complete, truncated = false)
    }

    private fun detectBlock(rawHtml: String, title: String, extracted: String): PageBlock? {
        val lowerTitle = title.lowercase()
        val lowerHtml = rawHtml.lowercase()
        val titleLooksLikeBlock = BOT_TITLE_MARKERS.any { lowerTitle.contains(it) }
        val hasChallengeMarkup = CHALLENGE_MARKERS.any { lowerHtml.contains(it) }
        if (titleLooksLikeBlock && (extracted.length < 1_000 || hasChallengeMarkup)) {
            return PageBlock.BOT_CHECK
        }
        if (extracted.length < MIN_USEFUL_CHARS) {
            if (hasChallengeMarkup) return PageBlock.BOT_CHECK
            if (rawHtml.length >= LARGE_HTML_CHARS) return PageBlock.JAVASCRIPT_ONLY
        }
        return null
    }

    private fun contentContainer(document: Document): Element {
        document.select("main, [role=main]")
            .firstOrNull { visibleLength(it) >= MIN_CONTAINER_CHARS }
            ?.let { return it }

        val articles = document.select("article").filter { visibleLength(it) >= MIN_CONTAINER_CHARS }
        if (articles.isNotEmpty()) {
            val articleSet = Collections.newSetFromMap(IdentityHashMap<Element, Boolean>())
            articleSet.addAll(articles)
            var outermost: Element? = null
            var outermostCount = 0
            for (candidate in articles) {
                if (candidate.parents().none { parent -> parent in articleSet }) {
                    if (outermostCount == 0) outermost = candidate
                    outermostCount++
                }
            }
            if (outermostCount == 1) return outermost!!
        }

        document.select(".content, .post-content, .entry-content, .article-content, .markdown-body")
            .firstOrNull { visibleLength(it) >= MIN_CONTAINER_CHARS }
            ?.let { return it }

        val body: Element? = document.body()
        return body ?: document
    }

    private fun visibleLength(element: Element): Int = element.text().collapse().length

    /**
     * Keeps block boundaries while extracting text. Text and inline markup accumulate into
     * one line; entering or leaving a block flushes that line, so `<p>Hello <b>world</b></p>`
     * stays together while paragraphs, headings, list items and table cells become separate
     * lines. `<pre>` keeps its internal line breaks; everything else is whitespace-collapsed.
     */
    private fun collectBlocks(container: Element, out: MutableList<String>) {
        val buffer = StringBuilder()
        renderNodes(container, buffer, out)
        addLine(buffer.toString(), out)
    }

    private fun renderNodes(element: Element, buffer: StringBuilder, out: MutableList<String>) {
        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> buffer.append(node.wholeText)
                is Element -> {
                    val tag = node.tagName().lowercase()
                    when {
                        tag == "pre" -> {
                            addLine(buffer.toString(), out)
                            buffer.setLength(0)
                            addPre(node, out)
                        }
                        tag == "br" -> buffer.append(' ')
                        tag in ALL_BLOCKS -> {
                            addLine(buffer.toString(), out)
                            buffer.setLength(0)
                            renderNodes(node, buffer, out)
                            addLine(buffer.toString(), out)
                            buffer.setLength(0)
                        }
                        else -> renderNodes(node, buffer, out)
                    }
                }
            }
        }
    }

    private fun addPre(pre: Element, out: MutableList<String>) {
        val text = pre.wholeText()
            .replace('\u00A0', ' ')
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim('\n', '\r', ' ', '\t')
        if (text.isNotBlank()) {
            out += text.lines().joinToString("\n") { it.trimEnd() }
        }
    }

    private fun addLine(raw: String, out: MutableList<String>) {
        val line = raw.collapse()
        if (line.isNotEmpty()) out += line
    }

    private fun titleOf(document: Document, baseUri: String): String {
        document.select("title")
            .firstOrNull { it.text().isNotBlank() }
            ?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        document.select("meta[property]")
            .firstOrNull { it.attr("property").equals("og:title", ignoreCase = true) }
            ?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        val host = runCatching { URI(baseUri).host }.getOrNull()
        return host?.takeIf { it.isNotBlank() } ?: baseUri
    }

    private fun String.collapse(): String =
        replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()

    /** Whitespace-only cleanup for already-decoded DOM text or attributes; never parses markup. */
    fun collapseWhitespace(text: String): String = text.collapse()

    /** For raw HTML snippets: strip tags, decode entities, collapse whitespace. */
    fun plain(text: String): String =
        Jsoup.parse(text, "", Parser.htmlParser()).text().collapse()
}
