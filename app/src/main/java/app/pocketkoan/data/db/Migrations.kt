package app.pocketkoan.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds a pin timestamp to projects and chats, both defaulting to "not pinned". */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE projects ADD COLUMN pinnedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN pinnedAt INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Full-text search over messages.
 *
 * `messages_fts` is a virtual table, so Room never sees it as an entity; search goes
 * through a raw query. `docid` is the implicit `rowid` of `messages`, which keeps the
 * index in sync without storing a second copy of the text key.
 *
 * A fresh install creates the schema through [createSearchIndex], not through a
 * migration, so the DDL lives in one place and cannot drift.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        createSearchIndex(db)
        // Existing chats become searchable immediately, not just messages written later.
        db.execSQL(
            "INSERT INTO messages_fts(docid, content, sessionId) " +
                "SELECT rowid, content, sessionId FROM messages",
        )
    }
}

/**
 * Adds the model that produced each assistant message. It powers the "model changed"
 * divider in the chat and makes old answers honest about what wrote them.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN model TEXT")
    }
}

/**
 * Records the token counts a provider reports, so a chat can show what it cost.
 *
 * Providers that stream usage in a final chunk with an empty `choices` array were the reason
 * these counts were always zero; the parser now emits `Completed` for that chunk too, and
 * this is where the numbers land.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN promptTokens INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN completionTokens INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Structured attachments on a message and persistent per-chat drafts.
 *
 * Attachments are a JSON list of references, not pixels: the files already sit in the
 * project folder, and base64 in SQLite would multiply the database size. Old rows keep a
 * null column and are displayed through the legacy note parser, so nothing is rewritten and
 * no history is lost.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN attachmentsJson TEXT")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS drafts (
                sessionId TEXT NOT NULL PRIMARY KEY,
                text TEXT NOT NULL,
                attachmentsJson TEXT,
                updatedAt INTEGER NOT NULL,
                FOREIGN KEY(sessionId) REFERENCES sessions(id)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_drafts_sessionId ON drafts(sessionId)")
    }
}

/**
 * Replaces the single-column foreign-key indices with composites that also cover the sort
 * orders: sessions are listed by project and recency, messages by chat and creation time.
 * Without them every chat open runs a temporary B-tree sort over all its rows.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS index_sessions_projectId")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_sessions_projectId_updatedAt " +
                "ON sessions(projectId, updatedAt)",
        )
        db.execSQL("DROP INDEX IF EXISTS index_messages_sessionId")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_sessionId_createdAt " +
                "ON messages(sessionId, createdAt)",
        )
    }
}

/**
 * Builds the search table and the triggers that keep it in sync with `messages`.
 * Called both by [MIGRATION_2_3] and by the Room `onCreate` callback.
 */
fun createSearchIndex(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts4(
            content,
            sessionId,
            tokenize=unicode61,
            notindexed=sessionId
        )
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS messages_fts_insert AFTER INSERT ON messages BEGIN
            INSERT INTO messages_fts(docid, content, sessionId)
            VALUES (new.rowid, new.content, new.sessionId);
        END
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS messages_fts_delete AFTER DELETE ON messages BEGIN
            DELETE FROM messages_fts WHERE docid = old.rowid;
        END
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS messages_fts_update AFTER UPDATE ON messages BEGIN
            DELETE FROM messages_fts WHERE docid = old.rowid;
            INSERT INTO messages_fts(docid, content, sessionId)
            VALUES (new.rowid, new.content, new.sessionId);
        END
        """.trimIndent(),
    )
}

/**
 * Search learns about Cyrillic case. FTS4 `simple` folds case for ASCII only, so a query
 * for "теорема" never found "Теорема"; `unicode61` folds both. The virtual table is
 * rebuilt and refilled from `messages`, and Room's schema (table definitions) is unchanged.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TRIGGER IF EXISTS messages_fts_insert")
        db.execSQL("DROP TRIGGER IF EXISTS messages_fts_delete")
        db.execSQL("DROP TRIGGER IF EXISTS messages_fts_update")
        db.execSQL("DROP TABLE IF EXISTS messages_fts")
        createSearchIndex(db)
        db.execSQL(
            "INSERT INTO messages_fts(docid, content, sessionId) " +
                "SELECT rowid, content, sessionId FROM messages",
        )
    }
}

/**
 * Timing of the run behind an answer, in milliseconds: total wall-clock duration and the
 * time the model spent generating text (for tokens per second). Old rows read 0 and simply
 * show no timing line.
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN durationMs INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN generationMs INTEGER NOT NULL DEFAULT 0")
    }
}