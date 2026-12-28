package app.pocketkoan.data

import app.pocketkoan.data.db.MessageDao
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.data.db.SessionDao
import app.pocketkoan.data.db.SessionEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class SessionRepository(
    private val sessions: SessionDao,
    private val messages: MessageDao,
) {
    fun observeLatest(projectId: String): Flow<SessionEntity?> = sessions.observeLatest(projectId)

    fun observeAll(projectId: String): Flow<List<SessionEntity>> = sessions.observeAll(projectId)

    fun observeMessages(sessionId: String): Flow<List<MessageEntity>> =
        messages.observeRecent(sessionId, UI_MESSAGE_LIMIT)

    suspend fun rename(sessionId: String, title: String) =
        sessions.rename(sessionId, title, System.currentTimeMillis())

    suspend fun get(id: String): SessionEntity? = sessions.get(id)

    suspend fun history(sessionId: String): List<MessageEntity> = messages.list(sessionId)

    /**
     * The newest rows only. A chat can hold thousands of messages; the agent trims to a
     * character budget anyway, and loading the whole table for every turn is what made a
     * long chat quadratic.
     */
    suspend fun recentHistory(sessionId: String): List<MessageEntity> =
        messages.recent(sessionId, AGENT_MESSAGE_LIMIT)

    suspend fun create(projectId: String, title: String = ""): SessionEntity {
        val now = System.currentTimeMillis()
        val session = SessionEntity(
            id = UUID.randomUUID().toString(),
            projectId = projectId,
            title = title,
            createdAt = now,
            updatedAt = now,
        )
        sessions.insert(session)
        return session
    }

    suspend fun addUserMessage(
        sessionId: String,
        text: String,
        /** JSON list of attachment references, in the user's order. */
        attachmentsJson: String? = null,
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "user",
            content = text,
            createdAt = now,
            attachmentsJson = attachmentsJson,
        )
        messages.insert(message)
        val session = sessions.get(sessionId)
        if (session != null && session.title.isBlank()) {
            // The first non-blank line reads better than a leading blank one.
            val title = text.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.take(60)
                ?: ""
            if (title.isNotEmpty()) sessions.rename(sessionId, title, now)
        } else {
            // Without this bump a chat that receives a new message never rises to the top
            // of the drawer, and its preview line looks stale.
            sessions.touch(sessionId, now)
        }
        return message
    }

    suspend fun addAssistantMessage(
        sessionId: String,
        content: String,
        toolCallsJson: String? = null,
        model: String? = null,
        promptTokens: Int = 0,
        completionTokens: Int = 0,
        durationMs: Long = 0,
        generationMs: Long = 0,
    ): MessageEntity {
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "assistant",
            content = content,
            toolCallsJson = toolCallsJson,
            createdAt = System.currentTimeMillis(),
            model = model,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            durationMs = durationMs,
            generationMs = generationMs,
        )
        messages.insert(message)
        sessions.touch(sessionId, message.createdAt)
        return message
    }

    suspend fun addToolMessage(
        sessionId: String,
        content: String,
        toolCallId: String,
        toolName: String,
    ): MessageEntity {
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "tool",
            content = content,
            toolCallId = toolCallId,
            toolName = toolName,
            createdAt = System.currentTimeMillis(),
        )
        messages.insert(message)
        sessions.touch(sessionId, message.createdAt)
        return message
    }

    suspend fun delete(sessionId: String) = sessions.delete(sessionId)

    /** Session ids of a project, so its running turns can be stopped before deletion. */
    suspend fun idsInProject(projectId: String): List<String> = sessions.idsByProject(projectId)

    private companion object {
        /** Enough to read on a phone, small enough that a redraw is cheap. */
        const val UI_MESSAGE_LIMIT = 500
        /** The budget trims by characters; this only bounds the query. */
        const val AGENT_MESSAGE_LIMIT = 1_000
    }

    /** Toggles pinning: pinned chats sort to the top of the drawer and chat list. */
    suspend fun setPinned(sessionId: String, pinned: Boolean) {
        sessions.setPinned(sessionId, if (pinned) System.currentTimeMillis() else 0L)
    }

    /** Removes every message after [messageId]; used before regenerating an answer. */
    suspend fun deleteAfter(sessionId: String, messageId: String) =
        messages.deleteAfter(sessionId, messageId)

    /** Rewrites a user message before asking the model again. */
    suspend fun updateContent(messageId: String, content: String) =
        messages.updateContent(messageId, content)

    /**
     * Rewrites one user message of this chat and drops everything after it in a single
     * transaction. The old code ran two separate writes and started the retry regardless
     * of their outcome; a failure could leave the new text answered by the old reply.
     * Returns false when the message is missing, belongs to another chat, or is not the
     * user's own message.
     */
    suspend fun editUserMessage(sessionId: String, messageId: String, replacement: String): Boolean =
        messages.editUserMessage(sessionId, messageId, replacement)

    /** Drops the previous answer but keeps the question, so "retry" sends no new message. */
    suspend fun dropLastAnswer(sessionId: String): Boolean {
        val lastUser = messages.lastUserMessageId(sessionId) ?: return false
        messages.deleteAfter(sessionId, lastUser)
        return true
    }

    /** One-line previews for a list of sessions, keyed by session id. */
    suspend fun previews(sessionIds: List<String>): Map<String, String> {
        if (sessionIds.isEmpty()) return emptyMap()
        return messages.lastMessages(sessionIds).associate { preview ->
            preview.sessionId to plainSnippet(
                preview.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
            ).take(120)
        }
    }

    /**
     * Inserts a message restored from an export file. Keeps the original timestamp and the
     * tool fields, so a resumed conversation still has its tool pairs intact.
     */
    suspend fun addImportedMessage(
        sessionId: String,
        role: String,
        content: String,
        createdAt: Long,
        toolCallsJson: String?,
        toolCallId: String?,
        toolName: String?,
        attachmentsJson: String? = null,
        durationMs: Long = 0,
        generationMs: Long = 0,
    ) {
        messages.insert(
            MessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = role,
                content = content,
                toolCallsJson = toolCallsJson,
                toolCallId = toolCallId,
                toolName = toolName,
                createdAt = createdAt,
                attachmentsJson = attachmentsJson,
                durationMs = durationMs,
                generationMs = generationMs,
            ),
        )
    }
}
