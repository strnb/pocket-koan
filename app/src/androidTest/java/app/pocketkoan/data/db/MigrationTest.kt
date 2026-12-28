package app.pocketkoan.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the real migrations on a device, not against a hand-written schema.
 *
 * The 6→7 step adds `messages.attachmentsJson` and the `drafts` table; a wrong SQL string
 * would only show up when an installed app updates, which is the worst place to find it.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PocketDatabase::class.java,
    )

    private val migrations = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
    )

    @Test
    fun fromFiveToSevenKeepsMessages() {
        helper.createDatabase(TEST_DB, 5).apply {
            execSQL(
                "INSERT INTO projects (id, name, dirName, createdAt, lastOpenedAt, pinnedAt) " +
                    "VALUES ('p', 'P', 'p', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO sessions (id, projectId, title, createdAt, updatedAt, pinnedAt) " +
                    "VALUES ('s', 'p', 'S', 1, 1, 0)",
            )
            // Version 5 has no token columns yet: they arrive in the 5→6 step.
            execSQL(
                "INSERT INTO messages (id, sessionId, role, content, createdAt, model) " +
                    "VALUES ('m', 's', 'user', 'hello', 1, NULL)",
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 9, false, *migrations)

        val cursor = migrated.query("SELECT content, attachmentsJson FROM messages WHERE id = 'm'")
        cursor.use {
            assertThat(it.moveToFirst()).isTrue()
            assertThat(it.getString(0)).isEqualTo("hello")
            // Old rows keep a null attachment list; the UI reads them with the note parser.
            assertThat(it.isNull(1)).isTrue()
        }
        migrated.close()
    }

    @Test
    fun theDraftsTableCascadesWithItsSession() {
        helper.createDatabase(TEST_DB, 6).apply { close() }
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 9, false, *migrations)
        migrated.apply {
            execSQL("PRAGMA foreign_keys = ON")
            execSQL(
                "INSERT INTO projects (id, name, dirName, createdAt, lastOpenedAt, pinnedAt) " +
                    "VALUES ('p', 'P', 'p', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO sessions (id, projectId, title, createdAt, updatedAt, pinnedAt) " +
                    "VALUES ('s', 'p', 'S', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO drafts (sessionId, text, attachmentsJson, updatedAt) " +
                    "VALUES ('s', 'draft', NULL, 1)",
            )
            execSQL("DELETE FROM sessions WHERE id = 's'")

            val cursor = query("SELECT COUNT(*) FROM drafts")
            cursor.use {
                it.moveToFirst()
                // A deleted chat must not leave its draft behind.
                assertThat(it.getInt(0)).isEqualTo(0)
            }
            close()
        }
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }

    @Test
    fun searchFindsCyrillicWordsAfterTheUpgrade() {
        // Version 7 used the simple tokenizer, which only folds Latin case: "теорема"
        // never matched "Теорема". The 7→8 migration rebuilds the index with unicode61.
        helper.createDatabase(TEST_DB, 7).apply { close() }
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 9, false, *migrations)
        migrated.apply {
            execSQL(
                "INSERT INTO projects (id, name, dirName, createdAt, lastOpenedAt, pinnedAt) " +
                    "VALUES ('p', 'P', 'p', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO sessions (id, projectId, title, createdAt, updatedAt, pinnedAt) " +
                    "VALUES ('s', 'p', 'S', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO messages (id, sessionId, role, content, createdAt, model, promptTokens, completionTokens) " +
                    "VALUES ('m', 's', 'user', 'Теорема Ферма', 1, NULL, 0, 0)",
            )
            val cursor = query(
                "SELECT m.id FROM messages_fts f JOIN messages m ON m.rowid = f.docid " +
                    "WHERE messages_fts MATCH 'теорема*' AND m.sessionId = 's'",
            )
            cursor.use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getString(0)).isEqualTo("m")
            }
        }
        migrated.close()
    }

    @Test
    fun timingColumnsArriveWithZeroDefaultsForOldAnswers() {
        helper.createDatabase(TEST_DB, 8).apply { close() }
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 9, false, *migrations)
        migrated.apply {
            execSQL(
                "INSERT INTO projects (id, name, dirName, createdAt, lastOpenedAt, pinnedAt) " +
                    "VALUES ('p', 'P', 'p', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO sessions (id, projectId, title, createdAt, updatedAt, pinnedAt) " +
                    "VALUES ('s', 'p', 'S', 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO messages (id, sessionId, role, content, createdAt, model, promptTokens, completionTokens) " +
                    "VALUES ('m', 's', 'assistant', 'old answer', 1, NULL, 10, 5)",
            )
            val cursor = query("SELECT durationMs, generationMs FROM messages WHERE id = 'm'")
            cursor.use {
                assertThat(it.moveToFirst()).isTrue()
                // Old answers have no timing: the meta line stays hidden, nothing crashes.
                assertThat(it.getLong(0)).isEqualTo(0L)
                assertThat(it.getLong(1)).isEqualTo(0L)
            }
        }
        migrated.close()
    }
}
