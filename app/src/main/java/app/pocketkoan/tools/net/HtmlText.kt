package app.pocketkoan.tools.net

import java.io.InputStream
import java.net.URI
import java.nio.charset.Charset
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** A page reduced to readable text. */
data class ExtractedPage(
    val title: String,
    val text: String,
    val truncated: Boolean,
)

/**
 * HTML to text. No readability scoring: it produces false positives on exactly the pages
 * where accuracy matters (documentation, forum threads), and tuning it needs real traffic
 * to calibrate against.
 */
object HtmlText {

    private const val MIN_USEFUL_CHARS = 200

    private const val LITTLE_TEXT_NOTE =
        "\nNote: little text extracted; the page may need JavaScript or a login."

    private val NOISE = listOf(
        "script", "style", "noscript", "iframe", "svg", "form", "nav", "footer", "aside",
        "[aria-hidden=true]",
    )

    private val BLOCK_TAGS = listOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "li", "pre", "blockquote",
        "td", "th", "dt", "dd",
    )

    private val CONTAINER_BLOCKS = listOf("div", "section")
    private val ALL_BLOCKS = (BLOCK_TAGS + CONTAINER_BLOCKS).toSet()
    private val BLOCK_SELECTOR = ALL_BLOCKS.joinToString(", ")

    private val CONTAINERS = listOf("main", "article", "[role=main]", ".content", "body")

    fun extract(html: String, baseUri: String, maxChars: Int): ExtractedPage {
        val document = Jsoup.parse(html, baseUri)
        return fromDocument(document, baseUri, maxChars)
    }

    fun extract(
        stream: InputStream,
        charset: Charset?,
        baseUri: String,
        maxChars: Int,
    ): ExtractedPage {
        // Jsoup sniffs the meta charset when none is declared, which is what we want for
        // pages that only state their encoding in the document.
        val document = Jsoup.parse(stream, charset?.name(), baseUri)
        return fromDocument(document, baseUri, maxChars)
    }

    /** Plain text, JSON, XML, CSV: no parsing, just trim and cap. */
    fun extractRaw(text: String, maxChars: Int): ExtractedPage {
        val clean = text.trim()
        val limit = maxChars.coerceAtLeast(0)
        val cut = clean.length > limit
        return ExtractedPage(
            title = "",
            text = if (cut) clean.take(limit) else clean,
            truncated = cut,
        )
    }

    private fun fromDocument(
        document: Document,
        baseUri: String,
        maxChars: Int,
    ): ExtractedPage {
        val title = titleOf(document, baseUri)

        NOISE.forEach { selector -> document.select(selector).remove() }

        val container = contentContainer(document)
        val lines = ArrayList<String>()
        collectBlocks(container, lines)

        var text = if (lines.isEmpty()) {
            container.text().collapse()
        } else {
            // One blank line between blocks, never more.
            lines.joinToString("\n\n")
        }

        if (text.length < MIN_USEFUL_CHARS) {
            text += LITTLE_TEXT_NOTE
        }

        val limit = maxChars.coerceAtLeast(0)
        val truncated = text.length > limit
        if (truncated) text = text.take(limit)
        return ExtractedPage(title, text, truncated)
    }

    private fun contentContainer(document: Document): Element {
        for (selector in CONTAINERS) {
            document.select(selector)
                .firstOrNull { it.text().isNotBlank() }
                ?.let { return it }
        }
        return document
    }

    /**
     * Keeps block boundaries. A leaf block is emitted as one line, so inline markup such as
     * `<p>Hello <b>world</b></p>` stays together. A block with nested blocks emits its own
     * text first, then the nested blocks.
     */
    private fun collectBlocks(parent: Element, out: MutableList<String>) {
        for (child in parent.children()) {
            val tag = child.tagName().lowercase()
            val isCoreBlock = tag in BLOCK_TAGS
            if (!isCoreBlock && tag !in CONTAINER_BLOCKS) {
                collectBlocks(child, out)
                continue
            }

            val nestedBlocks = child.children().any { it.tagName().lowercase() in ALL_BLOCKS }
            if (!nestedBlocks) {
                addLine(child.text(), out)
                continue
            }

            // div/section are containers only: their own text is layout, not a paragraph.
            if (isCoreBlock) {
                val own = child.clone()
                own.children().select(BLOCK_SELECTOR).remove()
                addLine(own.text(), out)
            }
            collectBlocks(child, out)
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

    /** For snippets: strip tags, decode entities, collapse whitespace. */
    fun plain(text: String): String =
        Jsoup.parse(text, "", Parser.htmlParser()).text().collapse()
}
