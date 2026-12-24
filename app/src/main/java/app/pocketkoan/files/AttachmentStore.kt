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

    /**
     * Copies a file that already lives in the app's own storage (a camera capture or the
     * photo editor's result) straight into the project. Camera captures used to go through
     * `content://` FileProvider URIs and any failure there was swallowed, so pressing Done
     * in the editor could silently add nothing. Importing the [source] file directly does
     * not depend on the provider, grants or on the temp file outliving the call.
     */
    suspend fun importFile(
        source: File,
        projectRoot: File,
        displayName: String = source.name,
        mime: String? = null,
    ): Attachment = withContext(Dispatchers.IO) {
        if (!source.isFile) error("Nothing to import: $displayName")
        val resolvedMime = mime ?: MimeTypes.of(displayName)
        val uploads = File(projectRoot, UPLOADS_DIR).apply { mkdirs() }
        val safeName = ExportStore.sanitizeName(displayName)
        val target = uniqueTarget(uploads, safeName)
        var written = 0L
        try {
            source.inputStream().use { input ->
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
            runCatching { target.delete() }
            throw error
        }
        Attachment(
            relativePath = "$UPLOADS_DIR/${target.name}",
            name = displayName,
            mime = resolvedMime,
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
        const val MAX_BYTES = AttachmentPolicy.MAX_SOURCE_BYTES

        /**
         * Text the model can read without tools. Long files are trimmed: the agent can
         * still call read_file for the rest.
         */
        fun textExcerpt(file: File, attachment: Attachment, limit: Int = 8_000): String? {
            if (attachment.isImage || attachment.isPdf) return null
            // Every new turn used to reopen each historical attachment (a zip + XML
            // parse for each Word file). Key on the real file's size and mtime so a
            // changed file is re-read, and keep the last few excerpts in memory.
            val key = runCatching {
                ExcerptKey(file.canonicalPath, file.length(), file.lastModified(), limit)
            }.getOrNull() ?: return extractExcerpt(file, attachment, limit)
            synchronized(excerptCache) {
                if (excerptCache.containsKey(key)) return excerptCache[key]
            }
            val value = extractExcerpt(file, attachment, limit)
            synchronized(excerptCache) { excerptCache[key] = value }
            return value
        }

        private fun extractExcerpt(file: File, attachment: Attachment, limit: Int): String? =
            when (FileKinds.extension(attachment.name)) {
                "docx" -> FileContent.docxText(file, limit)
                else -> FileContent.text(file, limit)
            }

        private data class ExcerptKey(
            val path: String,
            val length: Long,
            val modified: Long,
            val limit: Int,
        )

        private const val EXCERPT_CACHE_ENTRIES = 24

        /** Access-ordered LRU of document excerpts; bounded so big chats cannot grow it forever. */
        private val excerptCache = object : LinkedHashMap<ExcerptKey, String?>(
            EXCERPT_CACHE_ENTRIES,
            0.75f,
            true,
        ) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ExcerptKey, String?>?): Boolean =
                size > EXCERPT_CACHE_ENTRIES
        }

        /** Where prepared API copies live. Inside the project, but excluded from export. */
        private const val API_CACHE_DIR = ".koan/api"

        /**
         * A prepared copy of an image, downscaled and recompressed once, then reused.
         *
         * Re-encoding on every request cost a second or two for ten photos, on every
         * follow-up and every retry. The copy lives in `.koan/api`, which the project export
         * skips, so it never travels with a backup.
         */
        suspend fun apiCopy(
            file: File,
            cacheRoot: File?,
            maxSide: Int = AttachmentPolicy.IMAGE_MAX_SIDE,
            quality: Int = AttachmentPolicy.IMAGE_QUALITY,
        ): File? = withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext null
            val cacheDir = cacheRoot?.let { File(it, API_CACHE_DIR) }
            val cached = cacheDir?.let { dir ->
                File(dir, AttachmentPolicy.cacheName(file, maxSide, quality))
            }
            if (cached != null && cached.isFile && cached.length() > 0) return@withContext cached

            val encoded = runCatching { encode(file, maxSide, quality) }.getOrNull()
                ?: return@withContext null
            if (cached == null) {
                // No cache location: hand back a throwaway file the caller deletes.
                return@withContext File.createTempFile("api-", ".jpg").apply {
                    writeBytes(encoded)
                }
            }
            runCatching {
                cacheDir.mkdirs()
                val temp = File(cacheDir, "${cached.name}.tmp")
                temp.writeBytes(encoded)
                if (!temp.renameTo(cached)) {
                    cached.delete()
                    temp.renameTo(cached)
                }
            }.getOrNull()
            cached.takeIf { it.isFile }
        }

        /**
         * Base64 size the prepared copy will occupy, without preparing it.
         *
         * The first send has no copy yet, so the plan must not use the original file size:
         * a 6 MB phone photo estimated honestly is bigger than the whole budget, and every
         * photo was dropped. A prepared 1536 px JPEG stays well under the estimate below.
         */
        fun estimatedChars(file: File, cacheRoot: File?, maxSide: Int, quality: Int): Long {
            val cacheDir = cacheRoot?.let { File(it, API_CACHE_DIR) }
            val cached = cacheDir?.let { File(it, AttachmentPolicy.cacheName(file, maxSide, quality)) }
            return AttachmentPolicy.preparedChars(file, cached)
        }

        /**
         * Data URLs for the vision models, read from the prepared copies when they exist.
         */
        suspend fun imageDataUrls(
            files: List<Pair<Attachment, File>>,
            cacheRoot: File? = null,
            maxImages: Int = AttachmentPolicy.MAX_PHOTOS,
            maxSide: Int = AttachmentPolicy.IMAGE_MAX_SIDE,
            quality: Int = AttachmentPolicy.IMAGE_QUALITY,
        ): List<String> = withContext(Dispatchers.IO) {
            files
                .filter { it.first.isImage && !it.first.isPdf && it.second.exists() }
                .take(maxImages)
                .mapNotNull { (_, file) ->
                    val copy = apiCopy(file, cacheRoot, maxSide, quality) ?: return@mapNotNull null
                    runCatching {
                        "data:image/jpeg;base64," +
                            Base64.encodeToString(copy.readBytes(), Base64.NO_WRAP)
                    }.getOrNull()
                }
        }

        /** Downscale and compress one file to JPEG bytes. */
        private fun encode(file: File, maxSide: Int, quality: Int): ByteArray {
            // Decode at a sample size instead of full resolution: a 12 MP photo is ~48 MB
            // as an ARGB bitmap, and ten of them in one message can kill the app.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= maxSide) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
                ?: error("cannot decode ${file.name}")

            val scaled = downscale(bitmap, maxSide)
            val bytes = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, bytes)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            return bytes.toByteArray()
        }

        private fun downscale(bitmap: Bitmap, maxSide: Int): Bitmap {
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
