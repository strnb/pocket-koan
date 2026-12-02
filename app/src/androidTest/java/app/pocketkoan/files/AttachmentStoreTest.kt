package app.pocketkoan.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Attachments are copied into the project and handed to the model. These tests use a real
 * FileProvider URI, the same path the system picker returns.
 */
@RunWith(AndroidJUnit4::class)
class AttachmentStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun project(): File =
        File(context.filesDir, "projects/test-${System.nanoTime()}").apply { mkdirs() }

    private fun uriOf(file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    @Test
    fun importsAFileIntoTheUploadsFolder() = runBlocking {
        val root = project()
        val source = File(root, "task.md").apply { writeText("# Условие\n\nx^2 = 4") }

        val attachment = AttachmentStore(context).import(uriOf(source), root)

        assertThat(attachment.relativePath).startsWith("uploads/")
        assertThat(attachment.name).isEqualTo("task.md")
        assertThat(attachment.mime).contains("text")
        assertThat(File(root, attachment.relativePath).readText()).contains("x^2 = 4")
        // The original stays where it was.
        assertThat(source.exists()).isTrue()
    }

    @Test
    fun secondImportWithTheSameNameDoesNotOverwrite() = runBlocking {
        val root = project()
        val source = File(root, "notes.txt").apply { writeText("first") }
        val store = AttachmentStore(context)

        val first = store.import(uriOf(source), root)
        val second = store.import(uriOf(source), root)

        assertThat(first.relativePath).isNotEqualTo(second.relativePath)
        assertThat(File(root, first.relativePath).readText()).isEqualTo("first")
        assertThat(File(root, second.relativePath).exists()).isTrue()
    }

    @Test
    fun textExcerptIsReadableByTheModel() {
        val root = project()
        val file = File(root, "task.md").apply { writeText("Реши y'' + 2y' + y = 0") }
        val attachment = Attachment("uploads/task.md", "task.md", "text/markdown", file.length())

        val excerpt = AttachmentStore.textExcerpt(file, attachment)

        assertThat(excerpt).contains("2y'")
    }

    @Test
    fun imagesBecomeDataUrls() {
        val root = project()
        val png = File(root, "plot.png")
        val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val attachment = Attachment("uploads/plot.png", "plot.png", "image/png", png.length())

        val urls = AttachmentStore.imageDataUrls(listOf(attachment to png))

        assertThat(urls).hasSize(1)
        assertThat(urls.single()).startsWith("data:image/jpeg;base64,")
    }

    @Test
    fun pdfPagesBecomeDataUrlsForVisionModels() {
        val root = project()
        val pdf = File(root, "doc.pdf")
        pdf.writeBytes(
            PdfWriter { null }.build(
                "Test",
                listOf(DocBlock.Paragraph("Первая страница")),
            ),
        )

        val urls = AttachmentStore.pdfPageDataUrls(pdf)

        assertThat(urls).isNotEmpty()
        assertThat(urls.first()).startsWith("data:image/jpeg;base64,")
    }

    @Test
    fun nonImageAttachmentsProduceNoImages() {
        val root = project()
        val file = File(root, "notes.txt").apply { writeText("text") }
        val attachment = Attachment("uploads/notes.txt", "notes.txt", "text/plain", file.length())

        assertThat(AttachmentStore.imageDataUrls(listOf(attachment to file))).isEmpty()
    }
}
