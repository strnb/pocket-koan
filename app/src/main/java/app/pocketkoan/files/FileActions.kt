package app.pocketkoan.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Sharing and opening project files through FileProvider. */
object FileActions {

    fun share(context: Context, file: File) {
        val intent = buildIntent(Intent.ACTION_SEND, context, file)
        context.startActivity(Intent.createChooser(intent, file.name))
    }

    /**
     * Opens with a viewer when one is installed. Returns false when nothing can handle
     * the file, so the caller can point the user at Save instead of an empty chooser.
     *
     * The system resolves the intent itself, which also works under Android 11 package
     * visibility rules; querying for viewers would need a `<queries>` entry per MIME type.
     */
    fun open(context: Context, file: File): Boolean {
        val intent = buildIntent(Intent.ACTION_VIEW, context, file)
        return try {
            context.startActivity(intent)
            true
        } catch (notFound: ActivityNotFoundException) {
            false
        } catch (other: Exception) {
            // A broken viewer must not crash the chat.
            false
        }
    }

    private fun buildIntent(action: String, context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return Intent(action).apply {
            type = MimeTypes.of(file)
            if (action == Intent.ACTION_SEND) {
                putExtra(Intent.EXTRA_STREAM, uri)
            } else {
                setDataAndType(uri, MimeTypes.of(file))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
