package app.pocketkoan.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val dirName: String,
    val createdAt: Long,
    val lastOpenedAt: Long,
    /** Pinned projects sort above everything else. */
    val pinnedAt: Long = 0,
)

@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    // Composite, not just the foreign key: every session list sorts by updatedAt within
    // a project, and the composite covers the FK lookup as its prefix.
    indices = [Index("projectId", "updatedAt")],
)
data class SessionEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Pinned chats sort above the rest. */
    val pinnedAt: Long = 0,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    // Covers both the per-chat query and its ORDER BY createdAt; a separate sessionId
    // index would be a duplicate prefix.
    indices = [Index("sessionId", "createdAt")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val toolCallsJson: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val createdAt: Long,
    /** Model that produced this message; null for user and tool rows. */
    val model: String? = null,
    /** Input tokens the provider reported for this turn; 0 when it reports none. */
    val promptTokens: Int = 0,
    /** Output tokens the provider reported for this turn; 0 when it reports none. */
    val completionTokens: Int = 0,
    /**
     * Attachments of this message as JSON, in the user's chosen order.
     *
     * A reference, never the pixels: the file lives in the project folder, and Room stays
     * small. Null for messages written before this column existed, which the UI reads with
     * the legacy note parser.
     */
    val attachmentsJson: String? = null,
    /** Wall-clock duration of the run that produced this final answer; 0 for old rows. */
    val durationMs: Long = 0,
    /** Time the model spent actually writing text across steps; 0 for old rows. */
    val generationMs: Long = 0,
)

/** Projection for the drawer preview: one line of the newest message per session. */
data class SessionPreview(
    val sessionId: String,
    val content: String,
)

/**
 * The user's unfinished message in one chat: text and attachments, in order.
 *
 * It lives in Room, not in `rememberSaveable`: a draft must survive process death, and the
 * attachments are files, so a string in the saved-state bundle is not enough.
 */
@Entity(
    tableName = "drafts",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId")],
)
data class DraftEntity(
    @PrimaryKey val sessionId: String,
    val text: String,
    val attachmentsJson: String? = null,
    val updatedAt: Long,
)
