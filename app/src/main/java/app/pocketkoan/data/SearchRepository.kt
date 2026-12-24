package app.pocketkoan.data

import androidx.sqlite.db.SimpleSQLiteQuery
import app.pocketkoan.data.db.SearchDao
import app.pocketkoan.data.db.SearchHit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Message search over the FTS index. The DAO is raw SQL because `messages_fts` is a
 * virtual table that Room cannot model.
 */
class SearchRepository(private val dao: SearchDao) {

    /** Live results for a query as the index changes. Empty flow for unusable input. */
    fun observe(
        query: String,
        limit: Int = DEFAULT_LIMIT,
        sessionId: String? = null,
    ): Flow<List<SearchHit>> {
        val expression = ftsExpression(query)
            ?: return substringFlow(query, limit, sessionId)
        val scope = sessionId.orEmpty()
        return dao.observe(SimpleSQLiteQuery(SQL, arrayOf<Any>(expression, scope, scope, limit)))
    }

    /** One-shot results, for screens that do not need to follow updates. */
    suspend fun list(
        query: String,
        limit: Int = DEFAULT_LIMIT,
        sessionId: String? = null,
    ): List<SearchHit> {
        val expression = ftsExpression(query)
            ?: return substringList(query, limit, sessionId)
        val scope = sessionId.orEmpty()
        return dao.list(SimpleSQLiteQuery(SQL, arrayOf<Any>(expression, scope, scope, limit)))
    }

    /**
     * FTS cannot express a token like `C++` because it has no usable word. A plain
     * substring search still finds it, which beats telling the user "nothing found"
     * about text that is right there.
     */
    private fun substringFlow(
        query: String,
        limit: Int,
        sessionId: String?,
    ): Flow<List<SearchHit>> {
        if (query.isBlank() || isTooShortForScan(query)) return flowOf(emptyList())
        val pattern = "%${escapeLike(query.trim())}%"
        val scope = sessionId.orEmpty()
        return dao.observe(
            SimpleSQLiteQuery(SUBSTRING_SQL, arrayOf<Any>(pattern, scope, scope, limit)),
        )
    }

    private suspend fun substringList(
        query: String,
        limit: Int,
        sessionId: String?,
    ): List<SearchHit> {
        if (query.isBlank() || isTooShortForScan(query)) return emptyList()
        val pattern = "%${escapeLike(query.trim())}%"
        val scope = sessionId.orEmpty()
        return dao.list(
            SimpleSQLiteQuery(SUBSTRING_SQL, arrayOf<Any>(pattern, scope, scope, limit)),
        )
    }

    /**
     * One letter is not a search: a LIKE '%c%' has no index to use and runs over every
     * message body on each debounce tick. `C++` still goes through, because its scan
     * cannot be avoided and the result is meaningful.
     */
    private fun isTooShortForScan(query: String): Boolean {
        val text = query.trim()
        return text.length == 1 && text[0].isLetterOrDigit()
    }



    private companion object {
        const val DEFAULT_LIMIT = 100

        val SQL = """
            SELECT m.id AS messageId,
                   m.sessionId AS sessionId,
                   s.title AS sessionTitle,
                   s.projectId AS projectId,
                   p.name AS projectName,
                   m.role AS role,
                   m.content AS content,
                   m.createdAt AS createdAt
            FROM messages_fts f
            JOIN messages m ON m.rowid = f.docid
            JOIN sessions s ON s.id = m.sessionId
            JOIN projects p ON p.id = s.projectId
            WHERE messages_fts MATCH ?
              -- Tool results and prompts are not messages the chat feed can scroll to.
              AND m.role IN ('user', 'assistant')
              AND (? = '' OR m.sessionId = ?)
            ORDER BY m.createdAt DESC
            LIMIT ?
        """.trimIndent()

        /** Used only when the query has no FTS-usable words, e.g. `C++`. */
        val SUBSTRING_SQL = """
            SELECT m.id AS messageId,
                   m.sessionId AS sessionId,
                   s.title AS sessionTitle,
                   s.projectId AS projectId,
                   p.name AS projectName,
                   m.role AS role,
                   m.content AS content,
                   m.createdAt AS createdAt
            FROM messages m
            JOIN sessions s ON s.id = m.sessionId
            JOIN projects p ON p.id = s.projectId
            WHERE m.content LIKE ? ESCAPE '\'
              AND m.role IN ('user', 'assistant')
              AND (? = '' OR m.sessionId = ?)
            ORDER BY m.createdAt DESC
            LIMIT ?
        """.trimIndent()
    }
}
/**
 * `%` and `_` are wildcards inside LIKE. A search for `100%` must find the literal text,
 * not every message containing 100. The SQL uses `ESCAPE '\'`.
 */
internal fun escapeLike(text: String): String = text
    .replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")