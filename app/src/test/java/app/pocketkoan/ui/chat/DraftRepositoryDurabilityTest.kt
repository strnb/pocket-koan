package app.pocketkoan.ui.chat

import app.pocketkoan.data.DraftRepository
import app.pocketkoan.data.db.DraftDao
import app.pocketkoan.data.db.DraftEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/**
 * The draft writer is what lets the last keystrokes survive a ViewModel being cleared, so
 * its ordering and clear-all guards are tested here without Room, on a fake DAO.
 */
class DraftRepositoryDurabilityTest {

    private class FakeDraftDao : DraftDao {
        val rows = mutableMapOf<String, DraftEntity>()
        val writes = mutableListOf<String>()
        var beforeUpsert: suspend (DraftEntity) -> Unit = {}

        override suspend fun get(sessionId: String): DraftEntity? = synchronized(this) {
            rows[sessionId]
        }

        override suspend fun upsert(draft: DraftEntity) {
            beforeUpsert(draft)
            synchronized(this) {
                writes += draft.text
                rows[draft.sessionId] = draft
            }
        }

        override suspend fun delete(sessionId: String) {
            synchronized(this) { rows.remove(sessionId) }
        }

        override suspend fun deleteAll() {
            synchronized(this) { rows.clear() }
        }

        override suspend fun count(): Int = synchronized(this) { rows.size }
    }

    private fun withRepository(
        block: suspend CoroutineScope.(DraftRepository, FakeDraftDao) -> Unit,
    ) = runBlocking {
        val dao = FakeDraftDao()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            block(DraftRepository(dao, scope), dao)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fireAndForgetSnapshotsAreWrittenInSubmissionOrder() = withRepository { drafts, dao ->
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        dao.beforeUpsert = { draft ->
            if (draft.text == "first") {
                entered.complete(Unit)
                release.await()
            }
        }
        val epoch = drafts.epoch()
        drafts.submit("chat", "first", emptyList(), epoch)
        withTimeout(5_000) { entered.await() }
        drafts.submit("chat", "second", emptyList(), epoch)
        drafts.submit("chat", "third", emptyList(), epoch)

        // An older snapshot that is still being written must finish before the newer ones.
        release.complete(Unit)

        assertThat(drafts.get("chat")!!.text).isEqualTo("third")
        assertThat(dao.writes).containsExactly("first", "second", "third").inOrder()
    }

    @Test
    fun aSnapshotSubmittedAfterSendSurvivesTheSentDraftCleanup() = withRepository { drafts, _ ->
        drafts.save("chat", "sent", emptyList())
        val sentAt = drafts.ticket()

        // The user already started typing the next message before the insert committed.
        drafts.submit("chat", "typed after send", emptyList(), drafts.epoch())
        drafts.clearIfNotSavedSince("chat", sentAt)

        assertThat(drafts.get("chat")!!.text).isEqualTo("typed after send")
    }

    @Test
    fun sentDraftCleanupDropsEvenAnOlderEditedVersion() = withRepository { drafts, _ ->
        // The stored row lagged behind the composer: it still holds the version before the
        // last edit that is being sent. No newer input was typed after pressing Send.
        drafts.save("chat", "old version", emptyList())
        val sentAt = drafts.ticket()

        drafts.clearIfNotSavedSince("chat", sentAt)

        assertThat(drafts.get("chat")).isNull()
    }

    @Test
    fun typingAfterTheSentDraftWasClearedIsSavedAgain() = withRepository { drafts, _ ->
        drafts.save("chat", "sent", emptyList())
        val sentAt = drafts.ticket()
        drafts.clearIfNotSavedSince("chat", sentAt)
        drafts.submit("chat", "sent", emptyList(), drafts.epoch())

        assertThat(drafts.get("chat")!!.text).isEqualTo("sent")
    }

    @Test
    fun clearAllDropsAnInFlightSaveEvenIfItAlreadyReachedTheDao() = withRepository { drafts, dao ->
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        dao.beforeUpsert = { draft ->
            if (draft.text == "slow") {
                entered.complete(Unit)
                release.await()
            }
        }
        drafts.submit("chat", "slow", emptyList(), drafts.epoch())
        withTimeout(5_000) { entered.await() }

        val clearing = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            drafts.clearAll()
            clearing.complete(Unit)
        }
        // clearAll bumps the generation before it waits for the old write to finish.
        withTimeout(5_000) {
            while (drafts.epoch() == 0L) kotlinx.coroutines.yield()
        }
        release.complete(Unit)
        withTimeout(5_000) { clearing.await() }
        job.join()

        assertThat(drafts.get("chat")).isNull()
    }

    @Test
    fun clearAllDropsStaleEpochSavesButAcceptsNewInput() = withRepository { drafts, _ ->
        drafts.save("chat", "old", emptyList())
        val staleEpoch = drafts.epoch()
        drafts.clearAll()

        // A screen that has not seen the notification yet still flushes the old composer.
        drafts.submit("chat", "old", emptyList(), staleEpoch)
        assertThat(drafts.get("chat")).isNull()

        // After observing the new generation the next draft is written normally.
        drafts.submit("chat", "new", emptyList(), drafts.epoch())
        assertThat(drafts.get("chat")!!.text).isEqualTo("new")
    }

    @Test
    fun clearAllNotifiesLiveScreensAfterDeleting() = withRepository { drafts, _ ->
        val notified = CompletableDeferred<Unit>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            drafts.clearedAll.first()
            notified.complete(Unit)
        }
        drafts.save("chat", "draft", emptyList())

        drafts.clearAll()

        withTimeout(5_000) { notified.await() }
        assertThat(drafts.count()).isEqualTo(0)
        collector.cancel()
    }

    @Test
    fun aStaleDraftLeftByACrashIsClearedAfterRestore() = withRepository { drafts, dao ->
        drafts.save("chat", "sent before crash", emptyList())
        val savedAt = dao.rows["chat"]!!.updatedAt

        drafts.clearIfNotNewerThan("chat", savedAt)

        assertThat(drafts.get("chat")).isNull()
    }

    @Test
    fun aDraftSavedAfterTheSendSurvivesStaleCleanup() = withRepository { drafts, dao ->
        drafts.save("chat", "next message", emptyList())
        val savedAt = dao.rows["chat"]!!.updatedAt

        // The restored queue turn was sent a second before this new draft was typed.
        drafts.clearIfNotNewerThan("chat", savedAt - 1_000L)

        assertThat(drafts.get("chat")!!.text).isEqualTo("next message")
    }
}
