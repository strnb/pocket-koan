package app.pocketkoan.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * A file the system camera can write into. The URI goes through the app's FileProvider,
 * so the camera app never gets a raw file path and no storage permission is needed.
 */
data class CameraTarget(
    val uri: Uri,
    val file: File,
)

/**
 * Camera captures land in a temporary folder inside the app. The caller imports the
 * result and [discard]s the temporary file.
 */
class CameraStore(private val context: Context) {

    /**
     * Fresh, already-created file for an ACTION_IMAGE_CAPTURE intent, or null when the
     * folder or the provider is unavailable. Old captures are purged first, so cancelled
     * shots do not pile up.
     */
    fun newTarget(): CameraTarget? = runCatching {
        val dir = cameraDir()
        purgeOrphans()
        // A friendly prefix: this name lands in the chat as the attachment label, and
        // "shot-9823749823.jpg" is noise the user cannot read.
        val file = File.createTempFile("photo-", ".jpg", dir)
        try {
            CameraTarget(FileProvider.getUriForFile(context, authority(), file), file)
        } catch (error: Throwable) {
            // A file without a usable URI would sit in the folder until the next purge.
            runCatching { file.delete() }
            throw error
        }
    }.getOrNull()

    /**
     * Deletes captures the user never imported, e.g. when the camera app was dismissed.
     * Only files older than a day are removed: a capture that is still being taken or
     * imported must survive.
     */
    fun purgeOrphans() {
        val cutoff = System.currentTimeMillis() - ORPHAN_MAX_AGE_MS
        runCatching {
            cameraDir().listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    /** Deletes the temporary capture after it has been copied into the project. */
    fun discard(target: CameraTarget) {
        runCatching { target.file.delete() }
    }

    /**
     * Rebuilds a target from its path after the activity was recreated while the system
     * camera was open; the result callback would otherwise see a null target and drop
     * the photo.
     */
    fun restore(path: String): CameraTarget? = runCatching {
        val file = File(path)
        CameraTarget(FileProvider.getUriForFile(context, authority(), file), file)
    }.getOrNull()

    private fun cameraDir(): File = File(context.cacheDir, "camera").apply { mkdirs() }

    private fun authority(): String = "${context.packageName}.files"

    private companion object {
        val ORPHAN_MAX_AGE_MS = TimeUnit.HOURS.toMillis(24)
    }
}
