package app.pocketkoan.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A file the user attached to a message, stored inside the project folder. */
data class Attachment(
    /** Path relative to the project root, e.g. `uploads/171234-task.md`. */
    val relativePath: String,
    val name: String,
    val mime: String,
    val size: Long,
) {
    val isImage: Boolean get() = mime.startsWith("image/")
    val isPdf: Boolean get() = mime == "application/pdf"
}

/**
 * Copies picked files into the project so the agent can read them with the normal tools,
 * and prepares them for the request: text excerpts for documents, data URLs for images.
 */
class AttachmentStore(private val context: Context) {

    suspend fun import(uri: Uri, projectRoot: File): Attachment = withContext(Dispatchers.IO) {
        val displayName = queryName(uri) ?: "file"
        val mime = context.contentResolver.getType(uri) ?: MimeTypes.of(displayName)
        val uploads = File(projectRoot, UPLOADS_DIR).apply { mkdirs() }
        val safeName = ExportStore.sanitizeName(displayName)
        val target = uniqueTarget(uploads, safeName)

        val copied = context.contentResolver.openInputStream(uri)
            ?: error("Could not open $displayName")
        // The cap lives here, not at the call sites: the gallery and the camera both
        // import directly, and a 60 MB photo must not fill the project folder.
        var written = 0L
        try {
            copied.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        written += read
                        if (written > MAX_BYTES) {
                            throw java.io.IOException(
                                "$displayName is larger than ${MAX_BYTES / (1024 * 1024)} MB",
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
        } catch (error: Throwable) {
            // A half-copied file would look like a working attachment; remove it.
            runCatching { target.delete() }
            throw error
        }

        Attachment(
            relativePath = "$UPLOADS_DIR/${target.name}",
            name = displayName,
            mime = mime,
            size = target.length(),
        )
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        val suffix = if (ext.isEmpty()) "" else ".$ext"
        var index = 2
        while (candidate.exists()) {
            candidate = File(dir, "$base-$index$suffix")
            index++
        }
        return candidate
    }

    private fun queryName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    companion object {
        const val UPLOADS_DIR = "uploads"
        const val MAX_BYTES = 20L * 1024 * 1024

        /**
         * Text the model can read without tools. Long files are trimmed: the agent can
         * still call read_file for the rest.
         */
        fun textExcerpt(file: File, attachment: Attachment, limit: Int = 8_000): String? =
            when {
                attachment.isImage || attachment.isPdf -> null
                FileKinds.extension(attachment.name) == "docx" ->
                    FileContent.docxText(file, limit)
                else -> FileContent.text(file, limit)
            }

        /**
         * Data URLs for the vision models. Downscaled and recompressed: a phone photo is
         * several megabytes and would blow both the request size and the token budget.
         */
        fun imageDataUrls(
            files: List<Pair<Attachment, File>>,
            maxImages: Int = 4,
        ): List<String> = files
            .filter { it.first.isImage && !it.first.isPdf && it.second.exists() }
            .take(maxImages)
            .mapNotNull { (_, file) -> dataUrl(file) }

        /** First pages of a PDF rendered to images, for models that accept images. */
        fun pdfPageDataUrls(file: File, maxPages: Int = 2): List<String> = runCatching {
            val count = kotlinx.coroutines.runBlocking {
                PdfPreview.pageCount(file).coerceAtMost(maxPages)
            }
            (0 until count).mapNotNull { index ->
                kotlinx.coroutines.runBlocking { PdfPreview.renderPage(file, index) }?.let(::dataUrl)
            }
        }.getOrDefault(emptyList())

        private fun dataUrl(bitmap: Bitmap): String? = runCatching {
            val scaled = downscale(bitmap)
            val bytes = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, bytes)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()

        private fun dataUrl(file: File): String? = runCatching {
            // Decode at a sample size instead of full resolution: a 12 MP photo is ~48 MB
            // as an ARGB bitmap, and four of them in one message can kill the app.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= 1_536) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            dataUrl(bitmap)
        }.getOrNull()

        private fun downscale(bitmap: Bitmap, maxSide: Int = 1_536): Bitmap {
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest <= maxSide) return bitmap
            val scale = maxSide.toFloat() / longest
            return Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        }
    }
}
