package app.pocketkoan.files

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Renders PDF pages to bitmaps with the platform renderer, so no library is needed. */
object PdfPreview {

    /** Above this the bitmap would be larger than a phone screen is useful at. */
    private const val TARGET_WIDTH_PX = 1000

    data class Page(val index: Int, val bitmap: Bitmap)

    suspend fun pageCount(file: File): Int = withContext(Dispatchers.IO) {
        open(file)?.use { it.pageCount } ?: 0
    }

    suspend fun renderPage(file: File, index: Int): Bitmap? = withContext(Dispatchers.IO) {
        open(file)?.use { renderer ->
            if (index !in 0 until renderer.pageCount) return@withContext null
            renderer.openPage(index).use { page ->
                val scale = TARGET_WIDTH_PX.toFloat() / page.width
                val bitmap = androidx.core.graphics.createBitmap(
                    TARGET_WIDTH_PX,
                    (page.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                // A white background keeps text readable instead of transparent black.
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    private fun open(file: File): PdfRenderer? = runCatching {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        PdfRenderer(descriptor)
    }.getOrNull()
}
