package app.pocketkoan.data

import app.pocketkoan.data.db.DraftDao
import app.pocketkoan.data.db.DraftEntity
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.StoredAttachment
import app.pocketkoan.files.StoredAttachments

/** A stored draft as the chat screen needs it. */
data class Draft(
    val text: String,
    val attachments: List<Attachment>,
)

/**
 * The text and attachments of an unfinished message, one per chat.
 *
 * It is in Room so it survives process death: `rememberSaveable` and the ViewModel both die
 * with the process, and the files are already on disk.
 */
class DraftRepository(private val drafts: DraftDao) {

    suspend fun get(sessionId: String): Draft? = drafts.get(sessionId)?.let { entity ->
        Draft(
            text = entity.text,
            attachments = StoredAttachments.toAttachments(
                StoredAttachments.decode(entity.attachmentsJson),
            ),
        )
    }

    suspend fun save(sessionId: String, text: String, attachments: List<StoredAttachment>) {
        if (text.isBlank() && attachments.isEmpty()) {
            // An empty draft is not a draft; keeping it would make "clear all" report work
            // it does not have.
            drafts.delete(sessionId)
            return
        }
        drafts.upsert(
            DraftEntity(
                sessionId = sessionId,
                text = text,
                attachmentsJson = StoredAttachments.encode(attachments),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Called only after the user message and its attachments are stored durably. */
    suspend fun clear(sessionId: String) = drafts.delete(sessionId)

    suspend fun clearAll() = drafts.deleteAll()

    suspend fun count(): Int = drafts.count()
}
