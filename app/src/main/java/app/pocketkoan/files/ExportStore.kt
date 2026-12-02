package app.pocketkoan.files

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SavedFile(
    val displayName: String,
    val location: String,
    /** True when the chosen folder was gone and the default Downloads folder was used. */
    val fellBackToDownloads: Boolean = false,
)

/**
 * Copies a file out of the app sandbox into a place the user can find: the default
 * `Downloads/PocketKoan` folder, or a folder picked through the system tree picker.
 *
 * MediaStore is used on API 29+ so no storage permission is needed; older versions
 * write directly to the public Downloads folder.
 */
class ExportStore(private val context: Context) {

    fun defaultLocation(): String = "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER_NAME"

    suspend fun save(source: File, displayName: String, mime: String, treeUri: Uri?): SavedFile =
        withContext(Dispatchers.IO) {
            val safeName = sanitizeName(displayName)
            val tree = treeUri?.let { DocumentFile.fromTreeUri(context, it) }
            if (tree != null) {
                saveToTree(tree, source, availableName(tree, safeName), mime)
            } else {
                // The chosen folder can disappear (SD card removed, permission revoked).
                // Falling back beats an error the user cannot fix from here.
                saveToDownloads(source, availableName(null, safeName), mime)
                    .copy(fellBackToDownloads = treeUri != null)
            }
        }

    /**
     * Keeps the original name unless it is taken. A timestamp is added only on a real
     * collision, so the common case is `report.docx`, not `report-1796210770192.docx`.
     */
    private fun availableName(tree: DocumentFile?, name: String): String {
        if (!exists(tree, name)) return name
        val dot = name.lastIndexOf('.')
        val stamp = System.currentTimeMillis()
        return if (dot <= 0) "$name-$stamp" else "${name.take(dot)}-$stamp${name.substring(dot)}"
    }

    private fun exists(tree: DocumentFile?, name: String): Boolean =
        if (tree != null) {
            tree.findFile(name) != null
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(MediaStore.Downloads._ID)
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND " +
                "${MediaStore.Downloads.RELATIVE_PATH} = ?"
            val args = arrayOf(name, "${defaultLocation()}/")
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { it.count > 0 } ?: false
        } else {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "$FOLDER_NAME/$name",
            ).exists()
        }

    // Lint cannot see through the elvis into `use`; the stream is closed below.
    @Suppress("Recycle")
    private fun saveToTree(
        tree: DocumentFile,
        source: File,
        name: String,
        mime: String,
    ): SavedFile {
        val target = tree.createFile(mime, name)
            ?: error("Could not create the file in the selected folder")
        (context.contentResolver.openOutputStream(target.uri)
            ?: error("Could not write to the selected folder")).use { sink ->
            source.inputStream().use { it.copyTo(sink) }
        }
        return SavedFile(target.name ?: name, tree.name ?: "Selected folder")
    }

    private fun saveToDownloads(source: File, name: String, mime: String): SavedFile {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, defaultLocation())
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create the file in Downloads")
            try {
                resolver.openOutputStream(uri)?.use { sink ->
                    source.inputStream().use { it.copyTo(sink) }
                } ?: error("Could not write the file in Downloads")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (failure: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw failure
            }
            SavedFile(name, defaultLocation())
        } else {
            // shortcut: API 26-28 needs WRITE_EXTERNAL_STORAGE, requested by the caller.
            val folder = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                FOLDER_NAME,
            )
            if (!folder.exists() && !folder.mkdirs()) error("Could not create ${folder.path}")
            val target = File(folder, name)
            target.outputStream().use { sink -> source.inputStream().use { it.copyTo(sink) } }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(target.absolutePath),
                arrayOf(mime),
                null,
            )
            SavedFile(name, defaultLocation())
        }
    }

    companion object {
        const val FOLDER_NAME = "PocketKoan"

        /**
         * The file name may come from model output. Separators, control characters and
         * reserved characters are replaced so nothing can escape the target folder or
         * break the media store.
         */
        internal fun sanitizeName(name: String): String {
            val cleaned = name
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .filter { it.code >= 0x20 }
                .trim()
                .trim('.')
                .take(120)
            return cleaned.ifBlank { "file-${System.currentTimeMillis()}" }
        }
    }
}
