package app.pocketkoan.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY pinnedAt DESC, lastOpenedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects ORDER BY lastOpenedAt DESC LIMIT 1")
    suspend fun observeAllFirst(): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(project: ProjectEntity)

    @Query("UPDATE projects SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun touch(id: String, timestamp: Long)

    @Query("UPDATE projects SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("UPDATE projects SET pinnedAt = :pinnedAt WHERE id = :id")
    suspend fun setPinned(id: String, pinnedAt: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: String): SessionEntity?

    @Query("SELECT * FROM sessions WHERE projectId = :projectId ORDER BY updatedAt DESC LIMIT 1")
    fun observeLatest(projectId: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE projectId = :projectId ORDER BY pinnedAt DESC, updatedAt DESC")
    fun observeAll(projectId: String): Flow<List<SessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: SessionEntity)

    @Query("UPDATE sessions SET title = :title, updatedAt = :timestamp WHERE id = :id")
    suspend fun rename(id: String, title: String, timestamp: Long)

    /** Bumps the recency stamp so the chat moves to the top of the list. */
    @Query("UPDATE sessions SET updatedAt = :timestamp WHERE id = :id")
    suspend fun touch(id: String, timestamp: Long)

    @Query("UPDATE sessions SET pinnedAt = :pinnedAt WHERE id = :id")
    suspend fun setPinned(id: String, pinnedAt: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface MessageDao {
    /** Last message text per session, for the drawer preview. One query, not N. */
    @Query(
        """
        SELECT m.sessionId AS sessionId, m.content AS content
        FROM messages m
        INNER JOIN (
            SELECT sessionId, MAX(createdAt) AS ts
            FROM messages
            WHERE sessionId IN (:sessionIds)
            GROUP BY sessionId
        ) latest
        ON m.sessionId = latest.sessionId AND m.createdAt = latest.ts
        """,
    )
    suspend fun lastMessages(sessionIds: List<String>): List<SessionPreview>

    @Query(
        """
        SELECT * FROM (
            SELECT *, rowid AS _row FROM messages WHERE sessionId = :sessionId
            ORDER BY createdAt DESC, rowid DESC LIMIT :limit
        ) ORDER BY createdAt ASC, _row ASC
        """,
    )
    fun observeRecent(sessionId: String, limit: Int): Flow<List<MessageEntity>>

    /** Newest rows for the model, before the character budget trims them. */
    @Query(
        """
        SELECT * FROM (
            SELECT *, rowid AS _row FROM messages WHERE sessionId = :sessionId
            ORDER BY createdAt DESC, rowid DESC LIMIT :limit
        ) ORDER BY createdAt ASC, _row ASC
        """,
    )
    suspend fun recent(sessionId: String, limit: Int): List<MessageEntity>

    /** Everything, for exports and backup. The chat screen and the agent use the paged ones. */
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, rowid ASC")
    suspend fun list(sessionId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    @Query(
        """
        DELETE FROM messages
        WHERE sessionId = :sessionId
          AND (
            createdAt > (SELECT createdAt FROM messages WHERE id = :messageId)
            OR (
                createdAt = (SELECT createdAt FROM messages WHERE id = :messageId)
                AND rowid > (SELECT rowid FROM messages WHERE id = :messageId)
            )
          )
        """,
    )
    suspend fun deleteAfter(sessionId: String, messageId: String)

    @Query("UPDATE messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: String, content: String)

    @Query(
        "SELECT id FROM messages WHERE sessionId = :sessionId AND role = 'user' " +
            "ORDER BY createdAt DESC, rowid DESC LIMIT 1",
    )
    suspend fun lastUserMessageId(sessionId: String): String?
}

@Dao
interface DraftDao {
    /** One chat's unfinished message; null when there is no draft. */
    @Query("SELECT * FROM drafts WHERE sessionId = :sessionId")
    suspend fun get(sessionId: String): DraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: DraftEntity)

    @Query("DELETE FROM drafts WHERE sessionId = :sessionId")
    suspend fun delete(sessionId: String)

    @Query("DELETE FROM drafts")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM drafts")
    suspend fun count(): Int
}
