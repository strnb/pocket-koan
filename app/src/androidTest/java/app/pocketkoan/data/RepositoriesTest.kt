package app.pocketkoan.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pocketkoan.data.db.PocketDatabase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoriesTest {

    private lateinit var database: PocketDatabase
    private lateinit var projects: ProjectRepository
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            PocketDatabase::class.java,
        ).allowMainThreadQueries().build()
        projects = ProjectRepository(database.projectDao())
        sessions = SessionRepository(database.sessionDao(), database.messageDao())
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun sessionTitleComesFromFirstUserMessage() = runBlocking {
        val project = projects.create("Math")
        val session = sessions.create(project.id)

        sessions.addUserMessage(session.id, "Реши y'' + 2y' + y = 0\nи проверь подстановкой")

        val stored = sessions.get(session.id)
        assertThat(stored?.title).isEqualTo("Реши y'' + 2y' + y = 0")
    }

    @Test
    fun laterMessagesDoNotRenameSession() = runBlocking {
        val project = projects.create("Crypto")
        val session = sessions.create(project.id)

        sessions.addUserMessage(session.id, "first")
        sessions.addUserMessage(session.id, "second")

        assertThat(sessions.get(session.id)?.title).isEqualTo("first")
    }

    @Test
    fun historyKeepsOrderAndRoles() = runBlocking {
        val project = projects.create("Docs")
        val session = sessions.create(project.id)

        sessions.addUserMessage(session.id, "hi")
        sessions.addAssistantMessage(session.id, "hello")
        sessions.addToolMessage(session.id, "done", "call_1", "write_file")

        val roles = sessions.history(session.id).map { it.role }
        assertThat(roles).containsExactly("user", "assistant", "tool").inOrder()
    }

    @Test
    fun deletingProjectRemovesSessionsAndMessages() = runBlocking {
        val project = projects.create("Temp")
        val session = sessions.create(project.id)
        sessions.addUserMessage(session.id, "will be deleted")

        projects.delete(project.id)

        assertThat(sessions.get(session.id)).isNull()
        assertThat(sessions.history(session.id)).isEmpty()
        assertThat(projects.observeAll().first()).isEmpty()
    }

    @Test
    fun latestSessionIsTheMostRecentlyUpdated() = runBlocking {
        val project = projects.create("Multi")
        val first = sessions.create(project.id, title = "old")
        // shortcut: 10 ms is enough for a distinct updatedAt; replace with an injectable clock if needed.
        Thread.sleep(10)
        val second = sessions.create(project.id, title = "new")

        assertThat(sessions.observeLatest(project.id).first()?.id).isEqualTo(second.id)
        assertThat(sessions.observeLatest(project.id).first()?.id).isNotEqualTo(first.id)
    }
}
