package app.pocketkoan.data

import app.pocketkoan.data.db.DraftDao
import app.pocketkoan.data.db.DraftEntity
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.StoredAttachment
import app.pocketkoan.files.StoredAttachments
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** A stored draft as the chat screen needs it. */
data class Draft(
    val text: String,
    val attachments: List<Attachment>,
    /** Wall-clock save time; compares against a message to spot a draft left by a crash. */
    val updatedAt: Long = 0L,
)

/**
 * The text and attachments of an unfinished message, one per chat.
 *
 * It is in Room so it survives process death: `rememberSaveable` and the ViewModel both die
 * with the process, and the files are already on disk.
 *
 * Every read and write goes through one FIFO writer on an application-wide scope, so a
 * snapshot handed over just before a ViewModel died still lands, and an older snapshot can
 * never overwrite a newer one. Saves carry the [epoch] the caller last saw and a clear-all
 * bumps it, so stale saves are dropped; a sent draft is cleared only when no newer draft
 * was submitted after the send's [ticket].
 */
class DraftRepository(
    private val drafts: DraftDao,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val sync = Any()
    private val ops = Channel<DraftOp>(Channel.UNLIMITED)
    private var nextTicket = 0L

    /** Bumped by [clearAll]; saves submitted under an older epoch are dropped. */
    @Volatile
    private var generation = 0L

    /** Ticket of the latest executed save per chat; touched only by the writer. */
    private val latestSave = mutableMapOf<String, Long>()

    private val _clearedAll = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits after [clearAll] deleted every stored draft, so live screens can clear too. */
    val clearedAll: SharedFlow<Unit> = _clearedAll.asSharedFlow()

    init {
        scope.launch {
            for (op in ops) {
                try {
                    execute(op)
                    op.done?.complete(Unit)
                } catch (failure: Throwable) {
                    when (op) {
                        is DraftOp.Get -> op.result.completeExceptionally(failure)
                        is DraftOp.Count -> op.result.completeExceptionally(failure)
                        else -> op.done?.completeExceptionally(failure)
                    }
                }
            }
        }
    }

    /** Generation of the draft store; tag snapshots with it via [submit]. */
    fun epoch(): Long = synchronized(sync) { generation }

    /** Ticket of the latest submitted draft change; capture it before sending. */
    fun ticket(): Long = synchronized(sync) { nextTicket }

    suspend fun get(sessionId: String): Draft? {
        val result = CompletableDeferred<Draft?>()
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(DraftOp.Get(ticket, sessionId, result))
        }
        return result.await()
    }

    /**
     * Writes a draft snapshot on the app-wide writer. Never tied to the caller's scope and
     * never suspends the caller: leaving the chat cannot cancel the last flush.
     */
    fun submit(
        sessionId: String,
        text: String,
        attachments: List<StoredAttachment>,
        epoch: Long = this.epoch(),
    ) {
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(
                DraftOp.Save(ticket, sessionId, text, attachments.toList(), epoch),
            )
        }
    }

    suspend fun save(sessionId: String, text: String, attachments: List<StoredAttachment>) {
        val done = CompletableDeferred<Unit>()
        val epoch = epoch()
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(DraftOp.Save(ticket, sessionId, text, attachments.toList(), epoch, done))
        }
        done.await()
    }

    /** Called only after the user message and its attachments are stored durably. */
    suspend fun clear(sessionId: String) {
        val done = CompletableDeferred<Unit>()
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(DraftOp.Clear(ticket, sessionId, done))
        }
        done.await()
    }

    /**
     * Clears the draft a send just consumed. If the user already submitted newer input
     * after [sentAt], that newer draft owns the row and is left alone. Fire-and-forget:
     * the ordering inside the writer is what makes the condition reliable.
     */
    fun clearIfNotSavedSince(sessionId: String, sentAt: Long) {
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(DraftOp.ClearIfNotSavedSince(ticket, sessionId, sentAt))
        }
    }

    /**
     * Deletes a stored draft only when it is no newer than [timestamp]. Used after a crash
     * for a restored queued turn and for a draft that matches an already committed message:
     * the user may already have typed a new one, which is always kept. Runs on the same FIFO
     * writer as reads, and is safe to call before any screen reads the draft.
     */
    fun clearIfNotNewerThan(sessionId: String, timestamp: Long) {
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(DraftOp.ClearIfNotNewerThan(ticket, sessionId, timestamp))
        }
    }

    /**
     * Deletes every draft. Saves submitted before this call, or by a screen that has not
     * seen the notification yet (older [epoch]), are dropped even if they are still in
     * flight, so they cannot resurrect a draft the user just cleared.
     */
    suspend fun clearAll() {
        val done = CompletableDeferred<Unit>()
        synchronized(sync) {
            val ticket = ++nextTicket
            generation++
            ops.trySend(DraftOp.ClearAll(ticket, done))
        }
        done.await()
        _clearedAll.emit(Unit)
    }

    suspend fun count(): Int {
        val result = CompletableDeferred<Int>()
        synchronized(sync) {
            val ticket = ++nextTicket
            ops.trySend(DraftOp.Count(ticket, result))
        }
        return result.await()
    }

    private suspend fun execute(op: DraftOp) {
        when (op) {
            is DraftOp.Save -> {
                // The epoch covers both saves already queued before clear-all and a live
                // screen flushing after it: both carry the generation from before the bump.
                if (op.epoch < generation) return
                if (op.text.isBlank() && op.attachments.isEmpty()) {
                    // An empty draft is not a draft; keeping it would make "clear all" report
                    // work it does not have.
                    drafts.delete(op.sessionId)
                } else {
                    drafts.upsert(
                        DraftEntity(
                            sessionId = op.sessionId,
                            text = op.text,
                            attachmentsJson = StoredAttachments.encode(op.attachments),
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
                latestSave[op.sessionId] = op.ticket
            }
            is DraftOp.Clear -> {
                drafts.delete(op.sessionId)
                latestSave.remove(op.sessionId)
            }
            is DraftOp.ClearIfNotSavedSince -> {
                if ((latestSave[op.sessionId] ?: 0L) <= op.sentAt) {
                    drafts.delete(op.sessionId)
                    latestSave.remove(op.sessionId)
                }
            }
            is DraftOp.ClearIfNotNewerThan -> {
                val stored = drafts.get(op.sessionId)
                // Only an older copy is spent. A draft saved after that instant belongs
                // to the user's next message and must survive.
                if (stored != null && stored.updatedAt <= op.timestamp) {
                    drafts.delete(op.sessionId)
                    latestSave.remove(op.sessionId)
                }
            }
            is DraftOp.ClearAll -> {
                drafts.deleteAll()
                latestSave.clear()
            }
            is DraftOp.Get -> {
                val entity = drafts.get(op.sessionId)
                op.result.complete(
                    entity?.let {
                        Draft(
                            text = it.text,
                            attachments = StoredAttachments.toAttachments(
                                StoredAttachments.decode(it.attachmentsJson),
                            ),
                            updatedAt = it.updatedAt,
                        )
                    },
                )
            }
            is DraftOp.Count -> op.result.complete(drafts.count())
        }
    }

    private sealed interface DraftOp {
        val ticket: Long
        val done: CompletableDeferred<Unit>? get() = null

        data class Save(
            override val ticket: Long,
            val sessionId: String,
            val text: String,
            val attachments: List<StoredAttachment>,
            val epoch: Long,
            override val done: CompletableDeferred<Unit>? = null,
        ) : DraftOp

        data class Clear(
            override val ticket: Long,
            val sessionId: String,
            override val done: CompletableDeferred<Unit>? = null,
        ) : DraftOp

        data class ClearIfNotSavedSince(
            override val ticket: Long,
            val sessionId: String,
            val sentAt: Long,
            override val done: CompletableDeferred<Unit>? = null,
        ) : DraftOp

        data class ClearIfNotNewerThan(
            override val ticket: Long,
            val sessionId: String,
            val timestamp: Long,
        ) : DraftOp

        data class ClearAll(
            override val ticket: Long,
            override val done: CompletableDeferred<Unit>? = null,
        ) : DraftOp

        data class Get(
            override val ticket: Long,
            val sessionId: String,
            val result: CompletableDeferred<Draft?>,
        ) : DraftOp

        data class Count(
            override val ticket: Long,
            val result: CompletableDeferred<Int>,
        ) : DraftOp
    }
}
