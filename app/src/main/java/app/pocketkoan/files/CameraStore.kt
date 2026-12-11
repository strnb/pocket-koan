package app.pocketkoan.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * A file the system camera can write into. The URI goes through the app's FileProvider,
 * so the camera app never gets a raw file path and no storage permission is needed.
 */
data class CameraTarget(
    val uri: Uri,
    val file: File,
)

/**
 * Camera captures land in a temporary folder inside the app; [importIntoTemp] moves the
 * result into the project like any other attachment.
 */
class CameraStore(private val context: Context) {

    /** Fresh file for an ACTION_IMAGE_CAPTURE intent, or null when the provider is missing. */
    fun newTarget(): CameraTarget? = runCatching {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "shot-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, authority(), file)
        CameraTarget(uri, file)
    }.getOrNull()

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

    private fun authority(): String = "${context.packageName}.files"
}
