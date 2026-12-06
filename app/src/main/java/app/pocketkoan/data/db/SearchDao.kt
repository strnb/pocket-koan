package app.pocketkoan.data.db

import androidx.room.Dao
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

/** One matching message with enough context to show and open it. */
data class SearchHit(
    val messageId: String,
    val sessionId: String,
    val sessionTitle: String,
    val projectId: String,
    val projectName: String,
    val role: String,
    val content: String,
    val createdAt: Long,
)

/**
 * Search over the FTS index. The table is virtual and invisible to Room, so the query
 * is built in [SearchRepository] and passed as raw SQL.
 */
@Dao
interface SearchDao {

    @RawQuery(observedEntities = [MessageEntity::class, SessionEntity::class, ProjectEntity::class])
    fun observe(query: SupportSQLiteQuery): Flow<List<SearchHit>>

    @RawQuery(observedEntities = [MessageEntity::class, SessionEntity::class, ProjectEntity::class])
    suspend fun list(query: SupportSQLiteQuery): List<SearchHit>
}
