package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Document

/**
 * A .docx is a zip of XML parts. These tests check the parts Word needs, that all XML is
 * well-formed, and that user text cannot break out of an element.
 */
class DocxWriterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun bytes(blocks: List<DocBlock>, title: String = "Test"): ByteArray =
        DocxWriter { path -> File(temporaryFolder.root, path) }.build(title, blocks)

    private fun entries(archive: ByteArray): Map<String, ByteArray> {
        val result = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                result[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        return result
    }

    private fun xml(archive: ByteArray, name: String): Document {
        val raw = entries(archive)[name] ?: error("missing $name")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(raw))
    }

    private fun textOf(archive: ByteArray): String =
        String(entries(archive)["word/document.xml"] ?: ByteArray(0), Charsets.UTF_8)

    @Test
    fun writesEveryPartWordNeeds() {
        val archive = bytes(listOf(DocBlock.Heading(1, "Решение")))

        assertThat(entries(archive).keys).containsAtLeast(
            "[Content_Types].xml",
            "_rels/.rels",
            "docProps/core.xml",
            "docProps/app.xml",
            "word/document.xml",
            "word/styles.xml",
            "word/_rels/document.xml.rels",
        )
    }

    @Test
    fun allXmlPartsAreWellFormed() {
        val archive = bytes(
            listOf(
                DocBlock.Heading(1, "Заголовок"),
                DocBlock.Paragraph("Текст"),
                DocBlock.Table(listOf("λ", "Кратность"), listOf(listOf("-1", "2"))),
            ),
        )

        entries(archive).filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }
            .forEach { (name, _) -> xml(archive, name) }
    }

    @Test
    fun keepsCyrillicAndSpecialCharacters() {
        val archive = bytes(listOf(DocBlock.Paragraph("y = (C₁ + C₂x)·e⁻ˣ & <тест>")))

        val document = textOf(archive)
        assertThat(document).contains("C₁")
        assertThat(document).contains("&amp;")
        assertThat(document).contains("&lt;тест&gt;")
    }

    @Test
    fun rendersHeadingsWithTheirStyle() {
        val archive = bytes(
            listOf(
                DocBlock.Heading(1, "H1"),
                DocBlock.Heading(2, "H2"),
            ),
        )

        val document = textOf(archive)
        assertThat(document).contains("""w:val="Heading1"""")
        assertThat(document).contains("""w:val="Heading2"""")
    }

    @Test
    fun buildsTablesWithBordersAndHeaders() {
        val archive = bytes(
            listOf(DocBlock.Table(listOf("a", "b"), listOf(listOf("1", "2"), listOf("3", "4")))),
        )

        val document = textOf(archive)
        assertThat(document).contains("<w:tbl>")
        assertThat(document).contains("""w:color="D4D4D8"""")
        assertThat(document.split("<w:tr>")).hasSize(4)
    }

    @Test
    fun rendersBulletsAndCode() {
        val archive = bytes(
            listOf(
                DocBlock.Bullets(listOf("первый", "второй")),
                DocBlock.Code("print(1)"),
            ),
        )

        val document = textOf(archive)
        assertThat(document).contains("""<w:numId w:val="1"/>""")
        assertThat(document).contains("Consolas")
    }

    @Test
    fun embedsAPngWithCorrectRelationship() {
        val png = File(temporaryFolder.root, "plot.png")
        png.writeBytes(pngBytes(120, 60))

        val archive = bytes(
            listOf(DocBlock.Image("plot.png", widthCm = 10.0)),
        )

        val parts = entries(archive)
        assertThat(parts.keys).contains("word/media/image1.png")
        assertThat(String(parts["word/_rels/document.xml.rels"]!!, Charsets.UTF_8))
            .contains("media/image1.png")
        val document = textOf(archive)
        assertThat(document).contains("r:embed=\"rIdImg1\"")
        // 10 cm = 3 600 000 EMU wide, and the aspect ratio of the 120x60 image is kept.
        assertThat(document).contains("cx=\"3600000\" cy=\"1800000\"")
    }

    @Test
    fun skipsImagesThatCannotBeRead() {
        val archive = bytes(listOf(DocBlock.Image("absent.png")))

        assertThat(entries(archive).keys.none { it.startsWith("word/media/") }).isTrue()
    }

    @Test
    fun pageBreakIsWritten() {
        val document = textOf(bytes(listOf(DocBlock.PageBreak)))

        assertThat(document).contains("w:type=\"page\"")
    }

    @Test
    fun emptyDocumentStillProducesAValidBody() {
        val archive = bytes(emptyList())

        val document = xml(archive, "word/document.xml")
        assertThat(document.getElementsByTagName("w:body").length).isEqualTo(1)
        assertThat(document.getElementsByTagName("w:sectPr").length).isEqualTo(1)
    }

    @Test
    fun uselessBlocksAreRejectedByTheParser() {
        val raw = kotlinx.serialization.json.Json.parseToJsonElement(
            """
            [
              {"type":"heading","level":1,"text":"Заголовок"},
              {"type":"nonsense","text":"x"},
              {"type":"paragraph"},
              {"type":"bullets","items":["a","b"]},
              {"type":"table","headers":["h"],"rows":[["c"]]},
              {"type":"image","path":"a.png","width_cm":999}
            ]
            """.trimIndent(),
        ) as kotlinx.serialization.json.JsonArray

        val blocks = DocBlocks.parse(raw)

        assertThat(blocks).hasSize(4)
        assertThat(blocks[0]).isInstanceOf(DocBlock.Heading::class.java)
        assertThat((blocks[2] as DocBlock.Table).headers).containsExactly("h")
        // Width is clamped to the page.
        assertThat((blocks[3] as DocBlock.Image).widthCm).isEqualTo(17.0)
    }

    /** Minimal but valid PNG header with a declared size. */
    private fun pngBytes(width: Int, height: Int): ByteArray {
        val signature = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
        val ihdr = byteArrayOf(
            0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52,
            (width shr 24).toByte(), (width shr 16).toByte(), (width shr 8).toByte(), width.toByte(),
            (height shr 24).toByte(), (height shr 16).toByte(), (height shr 8).toByte(), height.toByte(),
            8, 2, 0, 0, 0, 0, 0, 0, 0,
        )
        return signature + ihdr
    }

    /**
     * Writes a realistic document to build/docx-fixtures so it can be opened in Word by
     * hand or by a script. Not an assertion; the other tests cover correctness.
     */
    @Test
    fun writesASampleDocumentForManualCheck() {
        val outDir = File("build/docx-fixtures").apply { mkdirs() }
        val png = File(outDir, "plot.png").apply { writeBytes(pngBytes(400, 200)) }
        val archive = DocxWriter { path -> if (path == "plot.png") png else null }.build(
            title = "Решение дифференциального уравнения",
            blocks = listOf(
                DocBlock.Heading(1, "Условие"),
                DocBlock.Paragraph("Найти общее решение уравнения y'' + 2y' + y = 0."),
                DocBlock.Heading(2, "Решение"),
                DocBlock.Paragraph("Характеристическое уравнение: λ² + 2λ + 1 = 0, корень λ = −1 кратности 2."),
                DocBlock.Bullets(
                    listOf(
                        "Корень действительный и кратный.",
                        "Общее решение: y = (C₁ + C₂x)·e⁻ˣ.",
                    ),
                ),
                DocBlock.Table(
                    headers = listOf("λ", "Кратность", "Вклад"),
                    rows = listOf(
                        listOf("−1", "2", "(C₁ + C₂x)e⁻ˣ"),
                    ),
                ),
                DocBlock.Heading(2, "Проверка"),
                DocBlock.Paragraph("Подстановка в исходное уравнение даёт тождественный ноль."),
                DocBlock.Code("import sympy as sp\nx = sp.symbols('x')\nprint(sp.dsolve(sp.Function('y')(x).diff(x,2) + 2*sp.Function('y')(x).diff(x) + sp.Function('y')(x)))"),
                DocBlock.Image("plot.png", widthCm = 12.0),
                DocBlock.Paragraph("Тест экранирования: <tag> & \"quotes\" — кириллица.", italic = true),
            ),
        )
        File(outDir, "sample.docx").writeBytes(archive)
    }
}
