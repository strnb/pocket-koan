package app.pocketkoan.data

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.data.db.PocketDatabase
import app.pocketkoan.data.db.ProjectEntity
import app.pocketkoan.data.db.SessionEntity
import app.pocketkoan.data.db.createSearchIndex
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Search must work on a fresh install, where Room creates the schema directly and no
 * migration ever runs. This builds the database the same way the app does and checks
 * that the index finds what is written after it exists.
 */
@RunWith(AndroidJUnit4::class)
class SearchIndexTest {

    private lateinit var database: PocketDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            PocketDatabase::class.java,
        )
            // Same DDL as the app's onCreate callback.
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        createSearchIndex(db)
                    }
                },
            )
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun freshInstallIndexFindsNewMessages() = runBlocking {
        val now = 1_700_000_000_000L
        database.projectDao().insert(
            ProjectEntity("p1", "Calculus", "p1", now, now),
        )
        database.sessionDao().insert(
            SessionEntity("s1", "p1", "Eigenvalues", now, now),
        )
        database.messageDao().insert(
            MessageEntity(
                id = "m1",
                sessionId = "s1",
                role = "user",
                content = "Find the eigenvalues of a matrix",
                createdAt = now,
            ),
        )

        val repository = SearchRepository(database.searchDao())
        val hits = repository.list("eigenvalue")

        assertThat(hits).hasSize(1)
        assertThat(hits.single().sessionTitle).isEqualTo("Eigenvalues")
        assertThat(hits.single().projectName).isEqualTo("Calculus")
    }

    @Test
    fun substringFallbackFindsTokensFtsCannotExpress() = runBlocking {
        val now = 1_700_000_000_001L
        database.projectDao().insert(ProjectEntity("p2", "Code", "p2", now, now))
        database.sessionDao().insert(SessionEntity("s2", "p2", "C++ notes", now, now))
        database.messageDao().insert(
            MessageEntity(
                id = "m2",
                sessionId = "s2",
                role = "user",
                content = "Rewrite this in C++ please",
                createdAt = now,
            ),
        )

        val repository = SearchRepository(database.searchDao())

        // "C++" has no FTS-usable word, so the repository must fall back to LIKE.
        assertThat(repository.list("C++")).hasSize(1)
        assertThat(repository.list("C++").single().messageId).isEqualTo("m2")
    }

    @Test
    fun deletedMessagesLeaveTheIndex() = runBlocking {
        val now = 1_700_000_000_002L
        database.projectDao().insert(ProjectEntity("p3", "P", "p3", now, now))
        database.sessionDao().insert(SessionEntity("s3", "p3", "T", now, now))
        database.messageDao().insert(
            MessageEntity("m3", "s3", "user", "temporary eigenvalue note", createdAt = now),
        )

        val repository = SearchRepository(database.searchDao())
        assertThat(repository.list("eigenvalue")).hasSize(1)

        // Deleting the session cascades to its messages, and the delete trigger must
        // drop them from the index too; a stale index would show hits that open nothing.
        database.sessionDao().delete("s3")

        assertThat(repository.list("eigenvalue")).isEmpty()
    }
}
