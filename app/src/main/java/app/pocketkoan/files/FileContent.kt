package app.pocketkoan.files

import java.io.File
import java.util.zip.ZipInputStream

/**
 * Text-level previews that work without any rendering library: Word documents are read
 * from their `word/document.xml`, plain text and Markdown are read directly.
 *
 * This is what the in-app preview shows; it is not a layout-accurate renderer, so the
 * "Open" action is still offered for the real viewer.
 */
object FileContent {

    /** Small enough to keep the dialog responsive on a phone. */
    const val MAX_PREVIEW_CHARS = 20_000

    fun docxText(file: File, limit: Int = MAX_PREVIEW_CHARS): String? = runCatching {
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "word/document.xml") {
                    return@runCatching toText(String(zip.readBytes(), Charsets.UTF_8), limit)
                }
            }
            null
        }
    }.getOrNull()

    fun text(file: File, limit: Int = MAX_PREVIEW_CHARS): String? = runCatching {
        if (file.length() > MAX_TEXT_BYTES) return@runCatching null
        file.readText(Charsets.UTF_8).take(limit)
    }.getOrNull()

    /** OOXML to readable text: paragraphs and breaks become newlines, tags are stripped. */
    internal fun toText(xml: String, limit: Int = MAX_PREVIEW_CHARS): String {
        // Word field instructions are metadata, not document text.
        val withoutFields = xml.replace(
            Regex("<w:instrText[^>]*>.*?</w:instrText>", RegexOption.DOT_MATCHES_ALL),
            "",
        )
        val withBreaks = withoutFields
            .replace("</w:p>", "\n")
            .replace("<w:br/>", "\n")
            .replace("<w:br />", "\n")
            .replace("<w:tab/>", "\t")
        val stripped = withBreaks.replace(Regex("<[^>]+>"), "")
        val unescaped = stripped
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
        return unescaped
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .take(limit)
    }

    private const val MAX_TEXT_BYTES = 2L * 1024 * 1024
}
