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

data class SavedFile(val displayName: String, val location: String)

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
            val name = uniqueName(displayName)
            if (treeUri != null) {
                saveToTree(treeUri, source, name, mime)
            } else {
                saveToDownloads(source, name, mime)
            }
        }

    // Lint cannot see through the elvis into `use`; the stream is closed below.
    @Suppress("Recycle")
    private fun saveToTree(treeUri: Uri, source: File, name: String, mime: String): SavedFile {
        val tree = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("The selected folder is no longer available")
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

    /** Keeps both files when the same name is exported twice. */
    private fun uniqueName(name: String): String {
        val stamp = System.currentTimeMillis()
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) {
            "${name}-$stamp"
        } else {
            "${name.take(dot)}-$stamp${name.substring(dot)}"
        }
    }

    companion object {
        const val FOLDER_NAME = "PocketKoan"
    }
}
