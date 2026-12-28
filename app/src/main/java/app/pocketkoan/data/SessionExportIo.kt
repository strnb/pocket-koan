package app.pocketkoan.data

import android.content.Context
import android.net.Uri
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies a session out through the system file picker and back in.
 *
 * The codec in [SessionExport] owns validation; this class only moves bytes, so a broken
 * or hostile file cannot reach Room without passing [ImportResult].
 */
class SessionExportIo(private val context: Context) {

    sealed interface WriteResult {
        data class Ok(val fileName: String, val bytes: Int) : WriteResult
        data class Failed(val reason: String) : WriteResult
    }

    /** Writes to a uri the user picked. Returns the suggested file name for the toast. */
    suspend fun write(
        uri: Uri,
        title: String,
        messages: List<ExportedMessage>,
        appVersion: String,
    ): WriteResult = withContext(Dispatchers.IO) {
        val payload = SessionExport.encode(
            title = title,
            messages = messages,
            app = "pocket-koan/$appVersion",
            now = java.time.Instant.now(),
        )
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
            } ?: error("the file could not be opened for writing")
            WriteResult.Ok(
                fileName = SessionExport.fileName(title, LocalDate.now()),
                bytes = payload.toByteArray(Charsets.UTF_8).size,
            )
        }.getOrElse { WriteResult.Failed(it.message ?: "could not write the file") }
    }

    /** Reads up to [SessionExport.MAX_BYTES] and hands the text to the codec. */
    suspend fun read(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(SessionExport.MAX_BYTES + 1)
                var total = 0
                while (total < buffer.size) {
                    val read = stream.read(buffer, total, buffer.size - total)
                    if (read <= 0) break
                    total += read
                }
                buffer.copyOf(total)
            } ?: return@withContext ImportResult.Invalid(ImportResult.Reason.NOT_JSON)
        }.getOrElse {
            return@withContext ImportResult.Invalid(ImportResult.Reason.NOT_JSON)
        }
        // The byte cap is checked by the codec too, but stopping here avoids a 10 MB string.
        if (bytes.size > SessionExport.MAX_BYTES) {
            return@withContext ImportResult.Invalid(ImportResult.Reason.TOO_LARGE)
        }
        SessionExport.decode(String(bytes, Charsets.UTF_8))
    }

    /** Maps a session's stored messages into the export shape. */
    fun toExportMessages(messages: List<app.pocketkoan.data.db.MessageEntity>): List<ExportedMessage> =
        messages.map {
            ExportedMessage(
                role = it.role,
                content = it.content,
                createdAt = it.createdAt,
                toolCallsJson = it.toolCallsJson,
                toolCallId = it.toolCallId,
                toolName = it.toolName,
                attachments = app.pocketkoan.files.StoredAttachments.decode(it.attachmentsJson)
                    .map(ExportedAttachment::from),
                durationMs = it.durationMs,
                generationMs = it.generationMs,
            )
        }

    /** Suggests a readable name, so the picker is not pre-filled with a uuid. */
    fun suggestedName(title: String): String =
        SessionExport.fileName(title, LocalDate.now(ZoneId.systemDefault()))
}
