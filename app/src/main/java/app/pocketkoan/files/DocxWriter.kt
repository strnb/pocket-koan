package app.pocketkoan.files

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal OOXML writer. It produces a valid Word document without pulling in
 * python-docx or lxml, which matters on a phone.
 *
 * Only the parts Word actually needs are written: content types, relationships,
 * document, styles and, when there are pictures, media entries.
 */
class DocxWriter(private val imageFile: (String) -> File?) {

    private val paragraphs = StringBuilder()
    private val media = mutableListOf<Media>()
    private var mediaCounter = 0

    fun build(title: String, blocks: List<DocBlock>): ByteArray {
        paragraphs.clear()
        media.clear()
        mediaCounter = 0

        blocks.forEach(::appendBlock)
        if (paragraphs.isEmpty()) {
            appendRaw("<w:p/>")
        }

        val zip = java.io.ByteArrayOutputStream()
        ZipOutputStream(zip).use { out ->
            out.putEntry("[Content_Types].xml", contentTypes())
            out.putEntry("_rels/.rels", rootRels())
            out.putEntry("docProps/core.xml", coreProps(title))
            out.putEntry("docProps/app.xml", appProps())
            out.putEntry("word/document.xml", document())
            out.putEntry("word/styles.xml", styles())
            out.putEntry("word/_rels/document.xml.rels", documentRels())
            media.forEach { item ->
                out.putNextEntry(ZipEntry(item.path))
                out.write(item.bytes)
                out.closeEntry()
            }
        }
        return zip.toByteArray()
    }

    private fun appendBlock(block: DocBlock) {
        when (block) {
            is DocBlock.Heading -> appendHeading(block)
            is DocBlock.Paragraph -> appendParagraph(block)
            is DocBlock.Bullets -> block.items.forEach { appendBullet(it) }
            is DocBlock.Code -> appendCode(block.text)
            is DocBlock.Table -> appendTable(block)
            is DocBlock.Image -> appendImage(block)
            DocBlock.PageBreak -> appendRaw("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        }
    }

    private fun appendHeading(block: DocBlock.Heading) {
        val level = block.level.coerceIn(1, 3)
        appendRaw(
            """<w:p><w:pPr><w:pStyle w:val="Heading$level"/></w:pPr>""" +
                run(block.text, bold = true, size = headingHalfPoints(level)) +
                "</w:p>",
        )
    }

    private fun appendParagraph(block: DocBlock.Paragraph) {
        if (block.text.isEmpty()) {
            appendRaw("<w:p/>")
            return
        }
        appendRaw(
            "<w:p>" + run(block.text, bold = block.bold, italic = block.italic) + "</w:p>",
        )
    }

    private fun appendBullet(text: String) {
        appendRaw(
            """<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr>""" +
                """<w:ind w:left="720" w:hanging="360"/></w:pPr>""" +
                run(text) + "</w:p>",
        )
    }

    private fun appendCode(text: String) {
        text.lines().forEach { line ->
            appendRaw(
                """<w:p><w:pPr><w:shd w:val="clear" w:fill="F4F4F5"/>""" +
                    """<w:spacing w:before="0" w:after="0"/></w:pPr>""" +
                    run(line.ifEmpty { " " }, font = "Consolas", size = 18) +
                    "</w:p>",
            )
        }
    }

    private fun appendTable(table: DocBlock.Table) {
        if (table.headers.isEmpty() && table.rows.isEmpty()) return
        val columns = table.headers.size.coerceAtLeast(table.rows.maxOfOrNull { it.size } ?: 0)
        val width = PAGE_TEXT_WIDTH / columns.coerceAtLeast(1)
        val xml = StringBuilder()

        xml.append("<w:tbl><w:tblPr>")
        xml.append("""<w:tblStyle w:val="TableGrid"/>""")
        xml.append("""<w:tblW w:w="0" w:type="auto"/>""")
        xml.append(
            "<w:tblBorders>" +
                border("top") + border("left") + border("bottom") +
                border("right") + border("insideH") + border("insideV") +
                "</w:tblBorders>",
        )
        xml.append("</w:tblPr><w:tblGrid>")
        repeat(columns) { xml.append("""<w:gridCol w:w="$width"/>""") }
        xml.append("</w:tblGrid>")

        if (table.headers.isNotEmpty()) {
            xml.append("<w:tr>")
            repeat(columns) { index ->
                xml.append("<w:tc><w:tcPr>")
                xml.append("""<w:tcW w:w="$width" w:type="dxa"/>""")
                xml.append("""<w:shd w:val="clear" w:fill="F4F4F5"/>""")
                xml.append("</w:tcPr>")
                xml.append("<w:p>")
                xml.append(run(table.headers.getOrElse(index) { "" }, bold = true))
                xml.append("</w:p></w:tc>")
            }
            xml.append("</w:tr>")
        }

        table.rows.forEach { row ->
            xml.append("<w:tr>")
            repeat(columns) { index ->
                xml.append("<w:tc><w:tcPr>")
                xml.append("""<w:tcW w:w="$width" w:type="dxa"/>""")
                xml.append("</w:tcPr><w:p>")
                xml.append(run(row.getOrElse(index) { "" }))
                xml.append("</w:p></w:tc>")
            }
            xml.append("</w:tr>")
        }
        xml.append("</w:tbl>")
        // Word needs a paragraph after a table, otherwise the next block merges with it.
        xml.append("<w:p/>")
        appendRaw(xml.toString())
    }

    private fun appendImage(block: DocBlock.Image) {
        val source = imageFile(block.path) ?: return
        if (!source.exists() || source.length() > MAX_IMAGE_BYTES) return
        val size = ImageHeaders.read(source) ?: return
        val extension = source.name.substringAfterLast('.', "").lowercase()
        val mediaExt = if (extension in setOf("png", "jpg", "jpeg")) extension else return

        mediaCounter++
        val name = "image$mediaCounter.$mediaExt"
        val relationshipId = "rIdImg$mediaCounter"
        media += Media(
            path = "word/media/$name",
            bytes = source.readBytes(),
            relationshipId = relationshipId,
            name = name,
        )

        val widthEmu = (block.widthCm * EMU_PER_CM).toLong()
        val heightEmu = widthEmu * size.safeHeight / size.width.coerceAtLeast(1)

        appendRaw(
            "<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing>" +
                "<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
                """<wp:extent cx="$widthEmu" cy="$heightEmu"/>""" +
                """<wp:docPr id="$mediaCounter" name="Picture $mediaCounter"/>""" +
                "<a:graphic><a:graphicData " +
                "uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                "<pic:pic>" +
                """<pic:nvPicPr><pic:cNvPr id="$mediaCounter" name="$name"/><pic:cNvPicPr/></pic:nvPicPr>""" +
                """<pic:blipFill><a:blip r:embed="$relationshipId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
                "<pic:spPr>" +
                """<a:xfrm><a:off x="0" y="0"/><a:ext cx="$widthEmu" cy="$heightEmu"/></a:xfrm>""" +
                "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>" +
                "</pic:spPr></pic:pic></a:graphicData></a:graphic>" +
                "</wp:inline></w:drawing></w:r></w:p>",
        )
    }

    /** One run of text with optional formatting and an explicit font. */
    private fun run(
        text: String,
        bold: Boolean = false,
        italic: Boolean = false,
        size: Int? = null,
        font: String? = null,
    ): String {
        val properties = buildString {
            if (font != null) {
                append("""<w:rFonts w:ascii="$font" w:hAnsi="$font" w:cs="$font"/>""")
            }
            if (bold) append("<w:b/>")
            if (italic) append("<w:i/>")
            if (size != null) append("""<w:sz w:val="$size"/><w:szCs w:val="$size"/>""")
        }
        val textXml = escape(text).replace("\n", "</w:t><w:br/><w:t xml:space=\"preserve\">")
        return if (properties.isEmpty()) {
            """<w:r><w:t xml:space="preserve">$textXml</w:t></w:r>"""
        } else {
            """<w:r><w:rPr>$properties</w:rPr><w:t xml:space="preserve">$textXml</w:t></w:r>"""
        }
    }

    private fun appendRaw(xml: String) {
        paragraphs.append(xml)
    }

    private fun document(): ByteArray = (
        XML_DECLARATION +
            "<w:document" +
            " xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"" +
            " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"" +
            " xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\"" +
            " xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"" +
            " xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<w:body>" + paragraphs +
            "<w:sectPr>" +
            """<w:pgSz w:w="11906" w:h="16838"/>""" +
            """<w:pgMar w:top="1418" w:right="1418" w:bottom="1418" w:left="1418" """ +
            """w:header="708" w:footer="708" w:gutter="0"/>""" +
            """<w:docGrid w:linePitch="360"/>""" +
            "</w:sectPr></w:body></w:document>"
        ).toByteArray(Charsets.UTF_8)

    private fun styles(): ByteArray = (
        XML_DECLARATION +
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:docDefaults><w:rPrDefault><w:rPr>""" +
            """<w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>""" +
            """<w:sz w:val="22"/><w:szCs w:val="22"/>""" +
            """<w:lang w:val="en-US" w:eastAsia="en-US" w:bidi="ar-SA"/>""" +
            "</w:rPr></w:rPrDefault>" +
            """<w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="276" w:lineRule="auto"/>""" +
            "</w:pPr></w:pPrDefault></w:docDefaults>" +
            paragraphStyle("Normal", "Normal", 22, bold = false, outline = null) +
            paragraphStyle("Heading1", "heading 1", 32, bold = true, outline = 0) +
            paragraphStyle("Heading2", "heading 2", 28, bold = true, outline = 1) +
            paragraphStyle("Heading3", "heading 3", 24, bold = true, outline = 2) +
            tableStyle() +
            "</w:styles>"
        ).toByteArray(Charsets.UTF_8)

    private fun paragraphStyle(
        id: String,
        name: String,
        size: Int,
        bold: Boolean,
        outline: Int?,
    ): String = buildString {
        append("""<w:style w:type="paragraph" w:styleId="$id">""")
        append("""<w:name w:val="$name"/>""")
        append("""<w:basedOn w:val="Normal"/>""")
        append("<w:pPr>")
        if (id != "Normal") append("""<w:keepNext/>""")
        outline?.let { append("""<w:outlineLvl w:val="$it"/>""") }
        append("</w:pPr><w:rPr>")
        if (bold) append("<w:b/>")
        append("""<w:sz w:val="$size"/><w:szCs w:val="$size"/>""")
        append("</w:rPr></w:style>")
    }

    private fun tableStyle(): String =
        """<w:style w:type="table" w:styleId="TableGrid"><w:name w:val="Table Grid"/>""" +
            "<w:tblPr>" +
            "<w:tblBorders>" +
            border("top") + border("left") + border("bottom") +
            border("right") + border("insideH") + border("insideV") +
            "</w:tblBorders></w:tblPr></w:style>"

    private fun border(side: String): String =
        """<w:$side w:val="single" w:sz="4" w:space="0" w:color="D4D4D8"/>"""

    private fun contentTypes(): ByteArray = (
        XML_DECLARATION +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Default Extension="png" ContentType="image/png"/>""" +
            """<Default Extension="jpg" ContentType="image/jpeg"/>""" +
            """<Default Extension="jpeg" ContentType="image/jpeg"/>""" +
            """<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
            """<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""" +
            """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""" +
            """<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""" +
            "</Types>"
        ).toByteArray(Charsets.UTF_8)

    private fun rootRels(): ByteArray = (
        XML_DECLARATION +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
            "</Relationships>"
        ).toByteArray(Charsets.UTF_8)

    private fun documentRels(): ByteArray = buildString {
        append(XML_DECLARATION)
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append(
            """<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""",
        )
        media.forEach { item ->
            append(
                """<Relationship Id="${item.relationshipId}" """ +
                    """Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" """ +
                    """Target="media/${item.name}"/>""",
            )
        }
        append("</Relationships>")
    }.toByteArray(Charsets.UTF_8)

    private fun coreProps(title: String): ByteArray = (
        XML_DECLARATION +
            """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" """ +
            """xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" """ +
            """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
            "<dc:title>${escape(title)}</dc:title>" +
            "<dc:creator>Pocket Koan</dc:creator>" +
            "<cp:lastModifiedBy>Pocket Koan</cp:lastModifiedBy>" +
            "</cp:coreProperties>"
        ).toByteArray(Charsets.UTF_8)

    private fun appProps(): ByteArray = (
        XML_DECLARATION +
            """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">""" +
            "<Application>Pocket Koan</Application></Properties>"
        ).toByteArray(Charsets.UTF_8)

    private fun headingHalfPoints(level: Int): Int = when (level) {
        1 -> 32
        2 -> 28
        else -> 24
    }

    private fun escape(text: String): String = buildString(text.length) {
        text.forEach { char ->
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                // Control characters are illegal in XML and make Word reject the file.
                else -> if (char.code < 0x20 && char != '\n' && char != '\t') {
                    append(' ')
                } else {
                    append(char)
                }
            }
        }
    }

    private fun ZipOutputStream.putEntry(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name).apply { time = FIXED_TIME })
        write(bytes)
        closeEntry()
    }

    private data class Media(
        val path: String,
        val bytes: ByteArray,
        val relationshipId: String,
        val name: String,
    )

    private companion object {
        const val XML_DECLARATION = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
        const val EMU_PER_CM = 360_000.0
        const val PAGE_TEXT_WIDTH = 9_070
        const val MAX_IMAGE_BYTES = 20L * 1024 * 1024

        // Reproducible archives make the unit test stable.
        val FIXED_TIME = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.JANUARY, 1, 0, 0, 0)
        }.timeInMillis
    }
}
