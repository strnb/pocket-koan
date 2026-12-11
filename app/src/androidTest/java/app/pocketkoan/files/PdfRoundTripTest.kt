package app.pocketkoan.files

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The PDF path was never exercised on a real file: it compiled, but nothing proved that a
 * document written by the app can be read back. This builds a PDF with [PdfWriter] and
 * extracts it with [PdfText], so both halves of the round trip run on a device.
 */
@RunWith(AndroidJUnit4::class)
class PdfRoundTripTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun aWrittenPdfCanBeReadBack() {
        val marker = "KOAN-PDF-ROUNDTRIP-MARKER"
        val bytes = PdfWriter { null }.build(
            "Round trip",
            listOf(
                DocBlock.Heading(1, "Report"),
                DocBlock.Paragraph("$marker first line."),
                DocBlock.Paragraph("Second paragraph with a number: 42."),
            ),
        )
        val file = File(context.cacheDir, "roundtrip.pdf")
        file.writeBytes(bytes)
        try {
            val result = PdfText.extract(context, file, context.cacheDir)
            assertThat(result).isInstanceOf(PdfResult.Text::class.java)
            val text = (result as PdfResult.Text).text
            assertThat(text).contains(marker)
            assertThat(text).contains("42")
            assertThat(result.totalPages).isAtLeast(1)
            // Page markers exist so the model can cite a page.
            assertThat(text).contains("page")
        } finally {
            file.delete()
        }
    }

    @Test
    fun aBrokenFileIsReportedNotThrown() {
        val file = File(context.cacheDir, "broken.pdf")
        file.writeBytes(ByteArray(64) { 0x41 })
        try {
            assertThat(PdfText.extract(context, file, context.cacheDir))
                .isEqualTo(PdfResult.Broken)
        } finally {
            file.delete()
        }
    }

    @Test
    fun pageLimitIsHonoured() {
        val bytes = PdfWriter { null }.build(
            "Long",
            buildList {
                repeat(4) { index ->
                    add(DocBlock.Paragraph("Paragraph $index"))
                    if (index < 3) add(DocBlock.PageBreak)
                }
            },
        )
        val file = File(context.cacheDir, "pages.pdf")
        file.writeBytes(bytes)
        try {
            val result = PdfText.extract(context, file, context.cacheDir, maxPages = 2) as PdfResult.Text
            assertThat(result.pages).isAtMost(2)
            assertThat(result.totalPages).isAtLeast(2)
        } finally {
            file.delete()
        }
    }
}
