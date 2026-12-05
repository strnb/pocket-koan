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

    fun observeMessages(sessionId: String): Flow<List<MessageEntity>> = messages.observe(sessionId)

    suspend fun messageCount(sessionId: String): Int = sessions.messageCount(sessionId)

    suspend fun rename(sessionId: String, title: String) =
        sessions.rename(sessionId, title, System.currentTimeMillis())

    suspend fun get(id: String): SessionEntity? = sessions.get(id)

    suspend fun history(sessionId: String): List<MessageEntity> = messages.list(sessionId)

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

    suspend fun addUserMessage(sessionId: String, text: String): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "user",
            content = text,
            createdAt = now,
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
        }
        return message
    }

    suspend fun addAssistantMessage(
        sessionId: String,
        content: String,
        toolCallsJson: String? = null,
    ): MessageEntity {
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "assistant",
            content = content,
            toolCallsJson = toolCallsJson,
            createdAt = System.currentTimeMillis(),
        )
        messages.insert(message)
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
        return message
    }

    suspend fun delete(sessionId: String) = sessions.delete(sessionId)

    /** One-line previews for a list of sessions, keyed by session id. */
    suspend fun previews(sessionIds: List<String>): Map<String, String> {
        if (sessionIds.isEmpty()) return emptyMap()
        return messages.lastMessages(sessionIds).associate { preview ->
            preview.sessionId to preview.content
                .lineSequence()
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.take(120)
                .orEmpty()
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
            ),
        )
    }
}
