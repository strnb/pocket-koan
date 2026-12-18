package app.pocketkoan.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pocketkoan.data.db.PocketDatabase
import app.pocketkoan.files.StoredAttachment
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drafts are the only place the user's typed text lives before it is sent, and this path had
 * no test. Room in memory, on a device.
 */
@RunWith(AndroidJUnit4::class)
class DraftRepositoryTest {

    private lateinit var db: PocketDatabase
    private lateinit var drafts: DraftRepository
    private lateinit var projects: ProjectRepository
    private lateinit var sessions: SessionRepository
    private lateinit var projectId: String
    private lateinit var chatId: String

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PocketDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        drafts = DraftRepository(db.draftDao())
        projects = ProjectRepository(db.projectDao())
        sessions = SessionRepository(db.sessionDao(), db.messageDao())
        projectId = projects.create("P").id
        chatId = sessions.create(projectId, "Chat").id
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun aDraftComesBackWithTextAndAttachmentsInOrder() = runBlocking {
        drafts.save(
            sessionId = chatId,
            text = "half a question",
            attachments = listOf(
                stored("uploads/a.jpg", order = 0),
                stored("uploads/b.pdf", order = 1),
            ),
        )

        val loaded = drafts.get(chatId)!!
        assertThat(loaded.text).isEqualTo("half a question")
        assertThat(loaded.attachments.map { it.relativePath })
            .containsExactly("uploads/a.jpg", "uploads/b.pdf").inOrder()
    }

    @Test
    fun anEmptyDraftIsNotStored() = runBlocking {
        drafts.save(chatId, "   ", emptyList())

        assertThat(drafts.get(chatId)).isNull()
        assertThat(drafts.count()).isEqualTo(0)
    }

    @Test
    fun clearingRemovesOnlyThatChat() = runBlocking {
        val second = sessions.create(projectId, "Second").id

        drafts.save(chatId, "one", emptyList())
        drafts.save(second, "two", emptyList())
        drafts.clear(chatId)

        assertThat(drafts.get(chatId)).isNull()
        assertThat(drafts.get(second)!!.text).isEqualTo("two")
    }

    @Test
    fun deletingAChatRemovesItsDraft() = runBlocking {
        drafts.save(chatId, "text", emptyList())

        sessions.delete(chatId)

        assertThat(drafts.get(chatId)).isNull()
    }

    @Test
    fun clearAllRemovesEveryDraft() = runBlocking {
        val second = sessions.create(projectId, "Second").id
        drafts.save(chatId, "one", emptyList())
        drafts.save(second, "two", emptyList())

        drafts.clearAll()

        assertThat(drafts.count()).isEqualTo(0)
    }

    @Test
    fun savingAgainReplacesTheOlderDraft() = runBlocking {
        drafts.save(chatId, "first", emptyList())
        drafts.save(chatId, "second", emptyList())

        assertThat(drafts.get(chatId)!!.text).isEqualTo("second")
        assertThat(drafts.count()).isEqualTo(1)
    }

    @Test
    fun fireAndForgetSubmitWritesToTheRealDatabase() = runBlocking {
        drafts.submit(
            chatId,
            "typed just before leaving",
            listOf(stored("uploads/a.jpg", order = 0)),
        )

        val loaded = drafts.get(chatId)!!
        assertThat(loaded.text).isEqualTo("typed just before leaving")
        assertThat(loaded.attachments.single().relativePath).isEqualTo("uploads/a.jpg")
    }

    @Test
    fun clearAllDropsAStaleEpochSaveFromALiveScreen() = runBlocking {
        drafts.save(chatId, "old", emptyList())
        val staleEpoch = drafts.epoch()

        drafts.clearAll()
        drafts.submit(chatId, "old", emptyList(), staleEpoch)
        assertThat(drafts.get(chatId)).isNull()

        drafts.submit(chatId, "new", emptyList(), drafts.epoch())
        assertThat(drafts.get(chatId)!!.text).isEqualTo("new")
    }

    @Test
    fun clearAllNotifiesLiveDraftHolders() = runBlocking {
        val notified = async(start = CoroutineStart.UNDISPATCHED) { drafts.clearedAll.first() }
        drafts.save(chatId, "draft", emptyList())

        drafts.clearAll()

        notified.await()
        assertThat(drafts.count()).isEqualTo(0)
    }

    @Test
    fun sentDraftCleanupKeepsTextTypedAfterSend() = runBlocking {
        drafts.save(chatId, "sent", emptyList())
        val sentAt = drafts.ticket()

        drafts.submit(chatId, "next draft", emptyList())
        drafts.clearIfNotSavedSince(chatId, sentAt)

        assertThat(drafts.get(chatId)!!.text).isEqualTo("next draft")
    }

    @Test
    fun sentDraftCleanupRemovesTheConsumedDraftIncludingAnOlderEditedRow() = runBlocking {
        drafts.save(chatId, "stored before the last edit", emptyList())
        val sentAt = drafts.ticket()

        drafts.clearIfNotSavedSince(chatId, sentAt)

        assertThat(drafts.get(chatId)).isNull()
    }

    private fun stored(path: String, order: Int) = StoredAttachment(
        path = path,
        name = path.substringAfterLast('/'),
        mime = if (path.endsWith(".pdf")) "application/pdf" else "image/jpeg",
        size = 100,
        order = order,
    )
}
