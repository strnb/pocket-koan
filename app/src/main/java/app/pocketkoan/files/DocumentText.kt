package app.pocketkoan.files

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** What a document read produced. Format-specific problems never escape as exceptions. */
sealed interface DocResult {
    data class Text(
        val text: String,
        val pages: Int?,
        val totalPages: Int?,
        val truncatedTo: String?,
    ) : DocResult

    data object NoTextLayer : DocResult
    data object Encrypted : DocResult
    data object Broken : DocResult
    data object Unsupported : DocResult
}

/**
 * Reads the text of office documents (zip + XML, no libraries) and delegates PDFs to
 * [PdfText]. Every failure maps to a [DocResult]; callers never see an exception.
 */
object DocumentText {

    val supported = setOf("pdf", "docx", "xlsx", "odt", "pptx")

    const val DEFAULT_MAX_PAGES = 20
    const val DEFAULT_MAX_CHARS = 50_000

    /** Zip-bomb guard: a phone cannot afford a 400 MB document pretending to be a table. */
    private const val MAX_ARCHIVE_BYTES = 40L * 1024 * 1024
    private const val MAX_ENTRIES = 4_000
    private const val MAX_XML_BYTES = 20 * 1024 * 1024

    suspend fun extract(
        context: Context,
        file: File,
        cacheDir: File,
        maxPages: Int = DEFAULT_MAX_PAGES,
        maxChars: Int = DEFAULT_MAX_CHARS,
        firstPage: Int = 1,
    ): DocResult = withContext(Dispatchers.IO) {
        val extension = extension(file)
        if (extension !in supported) return@withContext DocResult.Unsupported
        // The PDF port is the last release of an abandoned library and has no update path;
        // a size cap keeps a crafted file from running it on hundreds of megabytes.
        if (file.length() > MAX_ARCHIVE_BYTES) return@withContext DocResult.Broken
        try {
            if (extension == "pdf") {
                fromPdf(
                    PdfText.extract(
                        context = context.applicationContext ?: context,
                        file = file,
                        cacheDir = cacheDir,
                        maxPages = maxPages,
                        maxChars = maxChars,
                        firstPage = firstPage,
                    ),
                )
            } else {
                extractOffice(file, maxChars)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            DocResult.Broken
        }
    }

    /** Office formats are plain Kotlin, so unit tests reach them without an Android runtime. */
    internal fun extractOffice(file: File, maxChars: Int = DEFAULT_MAX_CHARS): DocResult {
        val extension = extension(file)
        if (extension !in supported || extension == "pdf") return DocResult.Unsupported
        if (file.length() > MAX_ARCHIVE_BYTES) return DocResult.Broken
        return try {
            ZipFile(file).use { zip ->
                if (zip.size() > MAX_ENTRIES) return DocResult.Broken
                val sink = Sink(maxChars.coerceAtLeast(1))
                when (extension) {
                    "docx" -> readDocx(zip, sink)
                    "xlsx" -> readXlsx(zip, sink)
                    "odt" -> readOdt(zip, sink)
                    "pptx" -> readPptx(zip, sink)
                    else -> return DocResult.Unsupported
                }
                val text = sink.text.trim()
                if (text.isEmpty()) {
                    DocResult.NoTextLayer
                } else {
                    DocResult.Text(
                        text = text,
                        pages = null,
                        totalPages = null,
                        truncatedTo = if (sink.truncated) "" else null,
                    )
                }
            }
        } catch (error: Exception) {
            DocResult.Broken
        }
    }

    private fun fromPdf(result: PdfResult): DocResult = when (result) {
        is PdfResult.Text -> DocResult.Text(
            text = result.text,
            pages = result.pages,
            totalPages = result.totalPages,
            truncatedTo = result.truncatedTo,
        )
        PdfResult.NoTextLayer -> DocResult.NoTextLayer
        PdfResult.Encrypted -> DocResult.Encrypted
        PdfResult.Broken -> DocResult.Broken
    }

    // ---------------------------------------------------------------- docx

    private fun readDocx(zip: ZipFile, sink: Sink) {
        val xml = readEntry(zip, "word/document.xml") ?: return
        val parser = parserFor(xml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.localName()) {
                    "p" -> appendWordParagraph(parser, sink)
                    "tbl" -> appendWordTable(parser, sink)
                }
            }
            event = parser.next()
        }
    }

    private fun appendWordParagraph(parser: XmlPullParser, sink: Sink) {
        val (text, style) = readWordParagraph(parser)
        if (text.isBlank()) return
        val level = headingLevel(style)
        sink.put(if (level > 0) "#".repeat(level) + " " + text.trim() else text.trim())
        sink.newline()
    }

    private fun readWordParagraph(parser: XmlPullParser): Pair<String, String?> {
        val start = parser.depth
        val text = StringBuilder()
        var style: String? = null
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event != XmlPullParser.START_TAG) continue
            when (parser.localName()) {
                "pPr" -> style = readWordStyle(parser) ?: style
                "t" -> text.append(parser.nextText())
                "tab" -> text.append('\t')
                "br", "cr" -> text.append('\n')
                "drawing", "pict" -> text.append("[image]")
                // Metadata, deleted revisions: not document text.
                "instrText", "delText", "del" -> parser.skipElement()
            }
        }
        return text.toString() to style
    }

    private fun readWordStyle(parser: XmlPullParser): String? {
        val start = parser.depth
        var style: String? = null
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event != XmlPullParser.START_TAG) continue
            if (parser.localName() == "pStyle") {
                style = parser.attribute("val")
            } else {
                parser.skipElement()
            }
        }
        return style
    }

    private fun appendWordTable(parser: XmlPullParser, sink: Sink) {
        val start = parser.depth
        var firstRow = true
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event != XmlPullParser.START_TAG || parser.localName() != "tr") continue
            val cells = readWordRow(parser)
            if (cells.isEmpty()) continue
            sink.put(gfmRow(cells))
            sink.newline()
            if (firstRow) {
                sink.put(gfmRow(cells.map { "---" }))
                sink.newline()
                firstRow = false
            }
        }
    }

    private fun readWordRow(parser: XmlPullParser): List<String> {
        val start = parser.depth
        val cells = mutableListOf<String>()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event == XmlPullParser.START_TAG && parser.localName() == "tc") {
                cells += readWordCell(parser)
            }
        }
        return cells
    }

    private fun readWordCell(parser: XmlPullParser): String {
        val start = parser.depth
        val text = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event == XmlPullParser.START_TAG && parser.localName() == "p") {
                val (paragraph, _) = readWordParagraph(parser)
                if (paragraph.isNotBlank()) {
                    if (text.isNotEmpty()) text.append(' ')
                    text.append(paragraph.trim())
                }
            }
        }
        return text.toString()
    }

    // ---------------------------------------------------------------- xlsx

    private fun readXlsx(zip: ZipFile, sink: Sink) {
        val shared = readSharedStrings(zip)
        val names = readSheetNames(zip)
        val sheets = zip.entries().toList()
            .filter { SHEET_ENTRY.matches(it.name) }
            .sortedBy { it.name.suffixNumber() }
        sheets.forEachIndexed { index, entry ->
            if (sink.truncated) return
            // Sheet names follow workbook order; the parts are sheet1.xml, sheet2.xml, ...
            sink.put("## Sheet: " + (names.getOrNull(index) ?: "Sheet ${index + 1}"))
            sink.newline()
            val xml = readEntry(zip, entry.name)
            if (xml != null) readSheet(xml, shared, sink)
            sink.newline()
        }
    }

    private fun readSheetNames(zip: ZipFile): List<String> {
        val xml = readEntry(zip, "xl/workbook.xml") ?: return emptyList()
        val parser = parserFor(xml)
        val names = mutableListOf<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.localName() == "sheet") {
                parser.attribute("name")?.let(names::add)
            }
            event = parser.next()
        }
        return names
    }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val xml = readEntry(zip, "xl/sharedStrings.xml") ?: return emptyList()
        val parser = parserFor(xml)
        val strings = mutableListOf<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.localName() == "si") {
                strings += readTextRuns(parser)
            }
            event = parser.next()
        }
        return strings
    }

    private fun readSheet(xml: String, shared: List<String>, sink: Sink) {
        val parser = parserFor(xml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.localName() == "row") {
                val row = readSheetRow(parser, shared)
                if (row.any { it.isNotBlank() }) {
                    sink.put(row.joinToString(",") { csv(it) })
                    sink.newline()
                }
            }
            event = parser.next()
        }
    }

    private fun readSheetRow(parser: XmlPullParser, shared: List<String>): List<String> {
        val start = parser.depth
        val row = mutableListOf<String>()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event == XmlPullParser.START_TAG && parser.localName() == "c") {
                row += readCell(parser, shared)
            }
        }
        return row
    }

    private fun readCell(parser: XmlPullParser, shared: List<String>): String {
        val start = parser.depth
        val type = parser.attribute("t")
        var value: String? = null
        val inline = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event != XmlPullParser.START_TAG) continue
            when (parser.localName()) {
                "v" -> value = parser.nextText().trim()
                "t" -> inline.append(parser.nextText())
                "rPh" -> parser.skipElement()
            }
        }
        return when (type) {
            "s" -> value?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "inlineStr" -> inline.toString().trim()
            else -> value.orEmpty()
        }
    }

    // ---------------------------------------------------------------- odt

    private fun readOdt(zip: ZipFile, sink: Sink) {
        val xml = readEntry(zip, "content.xml") ?: return
        val parser = parserFor(xml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.localName()) {
                    "p" -> {
                        val text = readOdtParagraph(parser)
                        if (text.isNotBlank()) {
                            sink.put(text.trim())
                            sink.newline()
                        }
                    }
                    "h" -> {
                        val level = parser.attribute("outline-level")?.toIntOrNull() ?: 1
                        val text = readOdtParagraph(parser)
                        if (text.isNotBlank()) {
                            sink.put("#".repeat(level.coerceIn(1, 6)) + " " + text.trim())
                            sink.newline()
                        }
                    }
                    "table" -> appendOdtTable(parser, sink)
                }
            }
            event = parser.next()
        }
    }

    private fun readOdtParagraph(parser: XmlPullParser): String {
        val start = parser.depth
        val text = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            when (event) {
                XmlPullParser.TEXT -> text.append(parser.text)
                XmlPullParser.START_TAG -> when (parser.localName()) {
                    "tab" -> text.append('\t')
                    "line-break" -> text.append('\n')
                    "s" -> text.append(" ".repeat((parser.attribute("c")?.toIntOrNull() ?: 1).coerceIn(1, 100)))
                    "image" -> text.append("[image]")
                    "note" -> parser.skipElement()
                }
            }
        }
        return text.toString()
    }

    private fun appendOdtTable(parser: XmlPullParser, sink: Sink) {
        val start = parser.depth
        var firstRow = true
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event != XmlPullParser.START_TAG || parser.localName() != "table-row") continue
            val cells = readOdtRow(parser)
            if (cells.isEmpty()) continue
            sink.put(gfmRow(cells))
            sink.newline()
            if (firstRow) {
                sink.put(gfmRow(cells.map { "---" }))
                sink.newline()
                firstRow = false
            }
        }
    }

    private fun readOdtRow(parser: XmlPullParser): List<String> {
        val start = parser.depth
        val cells = mutableListOf<String>()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event != XmlPullParser.START_TAG) continue
            if (parser.localName() == "table-cell" || parser.localName() == "covered-table-cell") {
                cells += readOdtCell(parser)
            }
        }
        return cells
    }

    private fun readOdtCell(parser: XmlPullParser): String {
        val start = parser.depth
        val text = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            when (event) {
                XmlPullParser.TEXT -> text.append(parser.text)
                XmlPullParser.START_TAG -> when (parser.localName()) {
                    "p" -> {
                        val paragraph = readOdtParagraph(parser)
                        if (paragraph.isNotBlank()) {
                            if (text.isNotEmpty()) text.append(' ')
                            text.append(paragraph.trim())
                        }
                    }
                    "tab" -> text.append('\t')
                    "line-break" -> text.append('\n')
                    "s" -> text.append(" ".repeat((parser.attribute("c")?.toIntOrNull() ?: 1).coerceIn(1, 100)))
                }
            }
        }
        return text.toString()
    }

    // ---------------------------------------------------------------- pptx

    private fun readPptx(zip: ZipFile, sink: Sink) {
        val slides = zip.entries().toList()
            .filter { SLIDE_ENTRY.matches(it.name) }
            .sortedBy { it.name.suffixNumber() }
        for (entry in slides) {
            if (sink.truncated) return
            // The file number is the slide number: slide10.xml belongs after slide2.xml.
            sink.put("## Slide " + entry.name.suffixNumber())
            sink.newline()
            val xml = readEntry(zip, entry.name) ?: continue
            val parser = parserFor(xml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.localName() == "p") {
                    val text = readTextRuns(parser)
                    if (text.isNotBlank()) {
                        sink.put(text.trim())
                        sink.newline()
                    }
                }
                event = parser.next()
            }
            sink.newline()
        }
    }

    // ---------------------------------------------------------------- shared

    /** Collects every `t` text run until the end of the container element. */
    private fun readTextRuns(parser: XmlPullParser): String {
        val start = parser.depth
        val text = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == start) break
            if (event == XmlPullParser.START_TAG && parser.localName() == "t") {
                text.append(parser.nextText())
            }
        }
        return text.toString()
    }

    private fun readEntry(zip: ZipFile, name: String): String? {
        val entry = zip.getEntry(name) ?: return null
        if (entry.isDirectory) return null
        if (entry.size > MAX_XML_BYTES) throw BrokenDocument()
        val bytes = zip.getInputStream(entry).use { readCapped(it) }
        val xml = String(bytes, Charsets.UTF_8)
        verifyWellFormed(xml)
        return xml
    }

    /**
     * Android's pull parser silently reports END_DOCUMENT for an XML file that stops inside
     * an open element, so a truncated document would look empty. Walk it once and refuse.
     */
    private fun verifyWellFormed(xml: String) {
        val parser = parserFor(xml)
        var depth = 0
        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> {
                    if (depth != 0) throw BrokenDocument()
                    return
                }
            }
        }
    }

    private fun readCapped(input: InputStream): ByteArray {
        val limit = MAX_XML_BYTES
        val out = java.io.ByteArrayOutputStream(8 * 1024)
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw BrokenDocument()
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun parserFor(xml: String): XmlPullParser {
        val parser = runCatching {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            factory.newPullParser()
        }.getOrNull() ?: runCatching {
            // Desktops have no pull parser; kxml2 (the parser Android ships) is a test-only
            // dependency, so this branch is never used in the app.
            val type = Class.forName("org.kxml2.io.KXmlParser")
            type.getDeclaredConstructor().newInstance() as XmlPullParser
        }.getOrElse { throw IllegalStateException("no XML parser available") }
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        return parser
    }

    private fun XmlPullParser.localName(): String = name?.substringAfter(':').orEmpty()

    private fun XmlPullParser.attribute(localName: String): String? {
        for (index in 0 until attributeCount) {
            if (getAttributeName(index).substringAfter(':') == localName) {
                return getAttributeValue(index)
            }
        }
        return null
    }

    /** Call at a START_TAG; consumes the whole element including its end tag. */
    private fun XmlPullParser.skipElement() {
        val start = depth
        while (true) {
            val event = next()
            if (event == XmlPullParser.END_DOCUMENT) return
            if (event == XmlPullParser.END_TAG && depth == start) return
        }
    }

    private fun headingLevel(style: String?): Int {
        if (style == null || !style.startsWith("Heading", ignoreCase = true)) return 0
        return style.removePrefix("Heading").removePrefix("heading").toIntOrNull()?.coerceIn(1, 6) ?: 1
    }

    private fun gfmRow(cells: List<String>): String =
        cells.joinToString(" | ", prefix = "| ", postfix = " |") {
            it.replace('|', '/').replace('\n', ' ').replace('\r', ' ').trim()
        }

    private fun csv(value: String): String {
        val clean = value.trim()
        if (clean.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return clean
        return "\"" + clean.replace("\"", "\"\"") + "\""
    }

    private fun extension(file: File): String =
        file.name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    private fun String.suffixNumber(): Int =
        Regex("(\\d+)\\.xml$").find(this)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE

    private class BrokenDocument : Exception()

    /** Bounded output: stops at [limit] characters and remembers that it stopped. */
    private class Sink(private val limit: Int) {
        private val builder = StringBuilder()
        var truncated = false
            private set

        val text: String get() = builder.toString()

        fun put(value: String) {
            if (value.isEmpty()) return
            val room = limit - builder.length
            if (room <= 0) {
                truncated = true
                return
            }
            if (value.length > room) {
                builder.append(value, 0, room)
                truncated = true
            } else {
                builder.append(value)
            }
        }

        fun newline() {
            if (builder.isNotEmpty() && builder.last() != '\n') {
                if (builder.length < limit) builder.append('\n') else truncated = true
            }
        }
    }

    private val SHEET_ENTRY = Regex("xl/worksheets/sheet\\d+\\.xml")
    private val SLIDE_ENTRY = Regex("ppt/slides/slide\\d+\\.xml")
}
