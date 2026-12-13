package app.pocketkoan.files

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** PDF-specific result; [DocumentText] maps it to the common [DocResult]. */
sealed interface PdfResult {
    data class Text(
        val text: String,
        val pages: Int,
        val totalPages: Int,
        val truncatedTo: String?,
    ) : PdfResult

    data object NoTextLayer : PdfResult
    data object Encrypted : PdfResult
    data object Broken : PdfResult
}

/**
 * Text layer extraction with pdfbox-android. Pages are read one by one so a marker can be
 * placed before each page, which gives the model a page reference for long documents.
 */
object PdfText {

    @Volatile
    private var initialized = false

    fun extract(
        context: Context,
        file: File,
        cacheDir: File,
        maxPages: Int = DocumentText.DEFAULT_MAX_PAGES,
        maxChars: Int = DocumentText.DEFAULT_MAX_CHARS,
        firstPage: Int = 1,
        /** Wall-clock budget for text extraction; PDFBox cannot be interrupted per page. */
        maxMillis: Long = 20_000L,
    ): PdfResult {
        ensureInitialized(context)
        val document = try {
            PDDocument.load(file)
        } catch (encrypted: InvalidPasswordException) {
            return PdfResult.Encrypted
        } catch (error: Exception) {
            return PdfResult.Broken
        }

        return document.use {
            try {
                val totalPages = it.numberOfPages
                if (totalPages <= 0) return@use PdfResult.NoTextLayer
                val start = firstPage.coerceIn(1, totalPages)
                if (firstPage > totalPages) {
                    return@use PdfResult.Text("", 0, totalPages, null)
                }
                val end = (start + maxPages.coerceAtLeast(1) - 1).coerceAtMost(totalPages)

                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val full = StringBuilder()
                // The extraction runs on the caller's IO dispatcher; PDFBox itself cannot be
                // interrupted inside one page, so the deadline is checked between pages.
                // A single pathological page can still run long: the file-size and page caps
                // above are the guard against that, and this catches the many-page case.
                val deadline = System.currentTimeMillis() + maxMillis
                for (page in start..end) {
                    if (System.currentTimeMillis() > deadline) {
                        if (full.isBlank()) return@use PdfResult.Broken
                        break
                    }
                    stripper.startPage = page
                    stripper.endPage = page
                    val text = stripper.getText(it).trim()
                    full.append("--- page ").append(page).append(" ---\n")
                    full.append(text).append("\n\n")
                }

                val text = full.toString().trimEnd()
                val limit = maxChars.coerceAtLeast(1)
                if (stripperTextIsEmpty(text)) {
                    PdfResult.NoTextLayer
                } else if (text.length > limit) {
                    val cache = runCatching {
                        cacheDir.mkdirs()
                        val target = File(cacheDir, file.nameWithoutExtension.ifBlank { "document" } + ".txt")
                        target.writeText(text, Charsets.UTF_8)
                        target.absolutePath
                    }.getOrNull()
                    PdfResult.Text(text.take(limit), end - start + 1, totalPages, cache)
                } else {
                    PdfResult.Text(text, end - start + 1, totalPages, null)
                }
            } catch (error: Exception) {
                PdfResult.Broken
            }
        }
    }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            PDFBoxResourceLoader.init(context.applicationContext ?: context)
            initialized = true
        }
    }

    /** Page markers and whitespace alone are not a text layer. */
    private fun stripperTextIsEmpty(text: String): Boolean =
        text.replace(Regex("--- page \\d+ ---"), "").isBlank()
}
