package app.pocketkoan.files

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * On-device text recognition for photos, backed by the bundled ML Kit model.
 *
 * The bundled model recognises Latin script only. Cyrillic, Greek and CJK text come
 * back as garbage or not at all, because this model has no other scripts built in.
 */
object Ocr {

    /**
     * Recognised text of the image, or null when nothing was found or the image
     * cannot be read. Latin script only: the bundled ML Kit model has no Cyrillic.
     */
    suspend fun recognize(context: Context, uri: Uri): String? {
        // fromFilePath decodes the bitmap, so keep it off the main thread. A missing
        // read permission or an unreadable URI fails here, hence runCatching.
        val image = withContext(Dispatchers.IO) {
            runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
        } ?: return null

        val recognizer = runCatching {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }.getOrNull() ?: return null

        return try {
            val raw = suspendCancellableCoroutine<String?> { continuation ->
                val task = runCatching { recognizer.process(image) }.getOrNull()
                if (task == null) {
                    continuation.resume(null)
                } else {
                    task.addOnSuccessListener { text ->
                        if (continuation.isActive) continuation.resume(clean(text.text))
                    }.addOnFailureListener {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            }
            raw?.takeIf { it.isNotBlank() }
        } finally {
            // Cheap per call; a singleton would hold the caller's context alive.
            recognizer.close()
        }
    }

    /**
     * Collapses crude recognition output: trims each line, drops empty lines, rejoins.
     *
     * Kept text stays at or below 20 000 characters before a `\n…` cut marker. A single
     * line longer than the limit is cut at 20 000 exactly, with no marker.
     */
    internal fun clean(raw: String): String {
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) return ""

        val kept = StringBuilder()
        for (line in lines) {
            val separator = if (kept.isEmpty()) 0 else 1
            if (kept.length + separator + line.length > MAX_CHARS) {
                if (kept.isEmpty()) return line.take(MAX_CHARS)
                return kept.append("\n…").toString()
            }
            if (separator == 1) kept.append('\n')
            kept.append(line)
        }
        return kept.toString()
    }

    private const val MAX_CHARS = 20_000
}
