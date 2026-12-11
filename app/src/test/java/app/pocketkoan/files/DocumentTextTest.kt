package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Office formats are a zip of XML parts. The tests build the smallest valid archive the
 * parsers need; no binary fixtures are committed.
 */
class DocumentTextTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun document(
        name: String,
        entries: Map<String, String>,
        directory: File = temporaryFolder.root,
    ): File {
        val file = File(directory, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, content) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun readsDocxParagraphsHeadingsImagesAndTables() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Отчёт</w:t></w:r></w:p>
                <w:p>
                  <w:r><w:t>Hello</w:t><w:tab/><w:t>world</w:t><w:br/><w:t>next line</w:t></w:r>
                </w:p>
                <w:p><w:r><w:drawing/></w:r></w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>a</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>b</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>1</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>2</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
                <w:sectPr/>
              </w:body>
            </w:document>
        """.trimIndent()

        val result = DocumentText.extractOffice(document("a.docx", mapOf("word/document.xml" to xml)))

        val text = (result as DocResult.Text).text
        assertThat(text).contains("# Отчёт")
        assertThat(text).contains("Hello\tworld\nnext line")
        assertThat(text).contains("[image]")
        assertThat(text).contains("| a | b |")
        assertThat(text).contains("| --- | --- |")
        assertThat(text).contains("| 1 | 2 |")
    }

    @Test
    fun readsDocxFromCommentsAndNestedRuns() {
        val xml = """
            <w:document xmlns:w="w">
              <w:body>
                <w:p><w:r><w:t>one</w:t></w:r><!-- note --><w:r><w:t> two</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val result = DocumentText.extractOffice(document("b.docx", mapOf("word/document.xml" to xml)))

        assertThat((result as DocResult.Text).text).isEqualTo("one two")
    }

    @Test
    fun brokenZipIsBrokenNotAnException() {
        val file = File(temporaryFolder.root, "broken.docx").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        assertThat(DocumentText.extractOffice(file)).isEqualTo(DocResult.Broken)
    }

    @Test
    fun malformedXmlIsBroken() {
        val file = document("bad.docx", mapOf("word/document.xml" to "<w:document><w:body>"))

        assertThat(DocumentText.extractOffice(file)).isEqualTo(DocResult.Broken)
    }

    @Test
    fun documentWithoutTheTextPartHasNoTextLayer() {
        val file = document(
            "empty.docx",
            mapOf("[Content_Types].xml" to "<Types/>"),
        )

        assertThat(DocumentText.extractOffice(file)).isEqualTo(DocResult.NoTextLayer)
    }

    @Test
    fun refusesAnEntryClaimingAHugeSize() {
        val file = document("bomb.docx", mapOf("word/document.xml" to "<w:document/>"))
        val bytes = file.readBytes()
        val central = findCentralHeader(bytes)
        val huge = 64 * 1024 * 1024
        bytes[central + 24] = (huge and 0xFF).toByte()
        bytes[central + 25] = ((huge shr 8) and 0xFF).toByte()
        bytes[central + 26] = ((huge shr 16) and 0xFF).toByte()
        bytes[central + 27] = ((huge shr 24) and 0xFF).toByte()
        file.writeBytes(bytes)

        assertThat(DocumentText.extractOffice(file)).isEqualTo(DocResult.Broken)
    }

    @Test
    fun refusesTooManyEntries() {
        val entries = (1..4_001).associate { "e$it.xml" to "<x/>" }

        val file = document("many.docx", entries)

        assertThat(DocumentText.extractOffice(file)).isEqualTo(DocResult.Broken)
    }

    @Test
    fun readsXlsxSharedAndInlineStringsAndNumbers() {
        val workbook = """
            <workbook xmlns:r="r"><sheets>
              <sheet name="Data" sheetId="1" r:id="rId1"/>
              <sheet name="Итог" sheetId="2" r:id="rId2"/>
            </sheets></workbook>
        """.trimIndent()
        val shared = """
            <sst count="2"><si><t>Name</t></si><si><t>Alice</t></si></sst>
        """.trimIndent()
        val sheet1 = """
            <worksheet><sheetData>
              <row r="1">
                <c r="A1" t="s"><v>0</v></c>
                <c r="B1" t="inlineStr"><is><t>Age</t></is></c>
              </row>
              <row r="2">
                <c r="A2" t="s"><v>1</v></c>
                <c r="B2"><v>42</v></c>
              </row>
            </sheetData></worksheet>
        """.trimIndent()
        val sheet2 = """
            <worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>total</t></is></c></row></sheetData></worksheet>
        """.trimIndent()

        val file = document(
            "book.xlsx",
            mapOf(
                "xl/workbook.xml" to workbook,
                "xl/sharedStrings.xml" to shared,
                "xl/worksheets/sheet1.xml" to sheet1,
                "xl/worksheets/sheet2.xml" to sheet2,
            ),
        )

        val text = (DocumentText.extractOffice(file) as DocResult.Text).text
        assertThat(text).contains("## Sheet: Data")
        assertThat(text).contains("Name,Age")
        assertThat(text).contains("Alice,42")
        assertThat(text).contains("## Sheet: Итог")
        assertThat(text).contains("total")
    }

    @Test
    fun readsOdtHeadingsParagraphsAndTables() {
        val xml = """
            <office:document-content
                xmlns:office="office" xmlns:text="text" xmlns:table="table">
              <office:body><office:text>
                <text:h text:outline-level="2">Заголовок</text:h>
                <text:p>Первый <text:span>абзац</text:span></text:p>
                <table:table>
                  <table:table-row>
                    <table:table-cell><text:p>A</text:p></table:table-cell>
                    <table:table-cell><text:p>B</text:p></table:table-cell>
                  </table:table-row>
                </table:table>
              </office:text></office:body>
            </office:document-content>
        """.trimIndent()

        val file = document("text.odt", mapOf("content.xml" to xml))

        val text = (DocumentText.extractOffice(file) as DocResult.Text).text
        assertThat(text).contains("## Заголовок")
        assertThat(text).contains("Первый абзац")
        assertThat(text).contains("| A | B |")
    }

    @Test
    fun readsPptxSlidesInNumericOrder() {
        val slide = { text: String ->
            """
                <p:sld xmlns:p="p" xmlns:a="a"><p:cSld><p:spTree><p:sp><p:txBody>
                  <a:p><a:r><a:t>$text</a:t></a:r></a:p>
                </p:txBody></p:sp></p:spTree></p:cSld></p:sld>
            """.trimIndent()
        }
        val file = document(
            "deck.pptx",
            mapOf(
                "ppt/slides/slide10.xml" to slide("Tenth"),
                "ppt/slides/slide2.xml" to slide("Second"),
            ),
        )

        val text = (DocumentText.extractOffice(file) as DocResult.Text).text
        assertThat(text.indexOf("## Slide 2")).isLessThan(text.indexOf("## Slide 10"))
        assertThat(text).contains("Second")
        assertThat(text).contains("Tenth")
    }

    @Test
    fun unsupportedExtensionIsReportedAsSuch() {
        val file = File(temporaryFolder.root, "notes.txt").apply { writeText("plain") }

        assertThat(DocumentText.extractOffice(file)).isEqualTo(DocResult.Unsupported)
    }

    @Test
    fun theReadDocumentToolReturnsAHeaderAndTheText() = kotlinx.coroutines.runBlocking {
        val root = temporaryFolder.newFolder("project")
        document(
            "report.docx",
            mapOf(
                "word/document.xml" to
                    "<w:document xmlns:w=\"w\"><w:body><w:p><w:r><w:t>Hello report</w:t></w:r></w:p></w:body></w:document>",
            ),
            directory = root,
        )

        val result = app.pocketkoan.tools.ToolRegistry().execute(
            name = "read_document",
            argumentsJson = """{"path":"report.docx"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("[document] report.docx")
        assertThat(result.output).contains("Hello report")
    }

    @Test
    fun stopsAtTheCharacterLimitAndFlagsTruncation() {
        val xml = """
            <w:document xmlns:w="w"><w:body>
              <w:p><w:r><w:t>${"word ".repeat(100)}</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        val file = document("long.docx", mapOf("word/document.xml" to xml))

        val result = DocumentText.extractOffice(file, maxChars = 40) as DocResult.Text

        assertThat(result.text.length).isAtMost(40)
        assertThat(result.truncatedTo).isNotNull()
        assertThat(result.truncatedTo).isEmpty()
    }

    private fun findCentralHeader(bytes: ByteArray): Int {
        for (index in 0..bytes.size - 4) {
            if (bytes[index] == 0x50.toByte() && bytes[index + 1] == 0x4b.toByte() &&
                bytes[index + 2] == 0x01.toByte() && bytes[index + 3] == 0x02.toByte()
            ) {
                return index
            }
        }
        error("no central directory header found")
    }
}
