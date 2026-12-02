package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileContentTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun docxFile(xml: String): File {
        val file = File(temporaryFolder.root, "doc.docx")
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(xml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        file.writeBytes(bytes.toByteArray())
        return file
    }

    @Test
    fun extractsParagraphTextFromAWordDocument() {
        val file = docxFile(
            """
            <w:document><w:body>
              <w:p><w:r><w:t>Решение уравнения</w:t></w:r></w:p>
              <w:p><w:r><w:t>y = (C1 + C2x)e^-x</w:t></w:r></w:p>
            </w:body></w:document>
            """.trimIndent(),
        )

        val text = FileContent.docxText(file)

        assertThat(text).isEqualTo("Решение уравнения\ny = (C1 + C2x)e^-x")
    }

    @Test
    fun keepsLineBreaksAndTabs() {
        val xml = "<w:p><w:r><w:t>a</w:t><w:br/><w:t>b</w:t><w:tab/><w:t>c</w:t></w:r></w:p>"

        assertThat(FileContent.toText(xml)).isEqualTo("a\nb\tc")
    }

    @Test
    fun unescapesXmlEntities() {
        val xml = "<w:p><w:r><w:t>&lt;tag&gt; &amp; &quot;quotes&quot;</w:t></w:r></w:p>"

        assertThat(FileContent.toText(xml)).isEqualTo("<tag> & \"quotes\"")
    }

    @Test
    fun collapsesRunsOfBlankLines() {
        val xml = "<w:p/><w:p/><w:p><w:r><w:t>x</w:t></w:r></w:p><w:p/><w:p/>"

        assertThat(FileContent.toText(xml)).isEqualTo("x")
    }

    @Test
    fun returnsNullWhenTheArchiveHasNoDocumentPart() {
        val file = File(temporaryFolder.root, "broken.docx")
        file.writeBytes(byteArrayOf(1, 2, 3))

        assertThat(FileContent.docxText(file)).isNull()
    }

    @Test
    fun readsPlainTextAndCapsIt() {
        val file = File(temporaryFolder.root, "notes.md")
        file.writeText("# Заголовок\n\nТекст")

        assertThat(FileContent.text(file)).isEqualTo("# Заголовок\n\nТекст")
        assertThat(FileContent.text(file, limit = 5)).isEqualTo("# Заг")
    }

    @Test
    fun ignoresHugeTextFiles() {
        val file = File(temporaryFolder.root, "big.txt")
        file.writeText("x".repeat(3 * 1024 * 1024))

        assertThat(FileContent.text(file)).isNull()
    }
}
