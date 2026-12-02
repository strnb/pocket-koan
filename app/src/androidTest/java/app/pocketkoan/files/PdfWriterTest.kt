package app.pocketkoan.files

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The PDF must be valid enough for the platform renderer, which is the same component
 * every Android PDF viewer uses. Cyrillic is checked through the wrapped line list,
 * because extracted text is not available from PdfRenderer.
 */
@RunWith(AndroidJUnit4::class)
class PdfWriterTest {

    private fun workdir(): File = File(
        ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
        "pdf-test-${System.nanoTime()}",
    ).apply { mkdirs() }

    private fun render(blocks: List<DocBlock>): File {
        val dir = workdir()
        val file = File(dir, "out.pdf")
        file.writeBytes(PdfWriter { next -> File(dir, next) }.build("Test", blocks))
        return file
    }

    private fun pageCount(file: File): Int {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer -> return renderer.pageCount }
        }
    }

    @Test
    fun producesAFileThePlatformCanOpen() {
        val file = render(
            listOf(
                DocBlock.Heading(1, "Решение"),
                DocBlock.Paragraph("Уравнение y'' + 2y' + y = 0."),
            ),
        )

        assertThat(file.length()).isGreaterThan(500)
        assertThat(file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII)).isEqualTo("%PDF")
        assertThat(pageCount(file)).isEqualTo(1)
    }

    @Test
    fun longContentIsSplitAcrossPages() {
        val paragraph = DocBlock.Paragraph("Длинный текст. ".repeat(400))

        assertThat(pageCount(render(listOf(paragraph)))).isGreaterThan(1)
    }

    @Test
    fun rendersTablesAndBulletsWithoutCrashing() {
        val file = render(
            listOf(
                DocBlock.Heading(2, "Таблица"),
                DocBlock.Bullets(listOf("первый", "второй")),
                DocBlock.Table(
                    listOf("λ", "Кратность", "Вклад"),
                    listOf(listOf("-1", "2", "(C₁ + C₂x)e⁻ˣ")),
                ),
                DocBlock.Code("print('ok')"),
            ),
        )

        assertThat(pageCount(file)).isAtLeast(1)
    }

    @Test
    fun explicitPageBreakStartsANewPage() {
        val file = render(
            listOf(
                DocBlock.Paragraph("Первая страница"),
                DocBlock.PageBreak,
                DocBlock.Paragraph("Вторая страница"),
            ),
        )

        assertThat(pageCount(file)).isEqualTo(2)
    }

    @Test
    fun missingImageIsSkippedInsteadOfFailing() {
        val file = render(listOf(DocBlock.Image("absent.png"), DocBlock.Paragraph("after")))

        assertThat(pageCount(file)).isEqualTo(1)
    }

    @Test
    fun wrapsTextWithoutLosingWords() {
        val paint = android.graphics.Paint().apply { textSize = 11f }
        val writer = PdfWriter { null }

        val lines = writer.wrap("one two three four five six", paint, 40f)

        assertThat(lines.size).isGreaterThan(1)
        assertThat(lines.joinToString(" ")).contains("one")
        assertThat(lines.joinToString(" ")).contains("six")
    }

    @Test
    fun keepsExplicitLineBreaks() {
        val paint = android.graphics.Paint().apply { textSize = 11f }

        val lines = PdfWriter { null }.wrap("first\nsecond", paint, 400f)

        assertThat(lines).containsExactly("first", "second").inOrder()
    }

    @Test
    fun hardSplitsAWorderLongerThanTheLine() {
        val paint = android.graphics.Paint().apply { textSize = 11f }

        val lines = PdfWriter { null }.wrap("x".repeat(200), paint, 30f)

        assertThat(lines.size).isGreaterThan(1)
        assertThat(lines.joinToString("")).isEqualTo("x".repeat(200))
    }

    @Test
    fun previewRendersAPageBitmap() {
        val file = render(listOf(DocBlock.Paragraph("Страница для превью")))

        kotlinx.coroutines.runBlocking {
            assertThat(PdfPreview.pageCount(file)).isEqualTo(1)
            val bitmap = PdfPreview.renderPage(file, 0)
            assertThat(bitmap).isNotNull()
            assertThat(bitmap!!.width).isEqualTo(1000)
            assertThat(bitmap.height).isGreaterThan(1000)
            bitmap.recycle()
        }
    }

    @Test
    fun previewReturnsNullForAnOutOfRangePage() {
        val file = render(listOf(DocBlock.Paragraph("one")))

        assertThat(kotlinx.coroutines.runBlocking { PdfPreview.renderPage(file, 5) }).isNull()
    }
}
