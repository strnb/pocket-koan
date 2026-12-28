package app.pocketkoan.agent

import app.pocketkoan.files.Attachment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Messages typed while a run is in flight, waiting for it to finish.
 *
 * Thread-safe because the sender is the UI thread while the pump lives on the run
 * dispatcher. The pump uses [peek] and removes a turn only after it was really taken over,
 * so a failed start keeps it queued.
 */
class TurnQueue {

    private val lock = Any()
    private val pending = MutableStateFlow<List<QueuedTurn>>(emptyList())
    private var nextId = 0

    /** Observable contents, in send order. */
    fun state(): StateFlow<List<QueuedTurn>> = pending

    fun add(
        text: String,
        attachments: List<Attachment> = emptyList(),
        rules: String? = null,
        forceVision: Boolean = false,
        interaction: InteractionMode = InteractionMode.WORK,
        /** Wall-clock instant the user pressed Send; used to drop a stale surviving draft after a crash. */
        sentAt: Long = 0L,
        /** Step budget chosen when the message was sent; 0 means unlimited. */
        stepLimit: Int = AgentLoop.DEFAULT_MAX_STEPS,
        /** Model id selected when the message was sent; null for older queue files. */
        model: String? = null,
        /** Network switch as it was when the message was sent; null means "as now". */
        networkEnabled: Boolean? = null,
        /** Access level as it was when the message was sent; null means "as now". */
        toolAccess: ToolAccess? = null,
    ): QueuedTurn {
        synchronized(lock) {
            nextId++
            val turn = QueuedTurn(
                nextId, text, attachments, rules, forceVision, interaction, sentAt, stepLimit,
                model, networkEnabled, toolAccess,
            )
            pending.value = pending.value + turn
            return turn
        }
    }

    fun remove(id: Int) {
        synchronized(lock) {
            pending.value = pending.value.filterNot { it.id == id }
        }
    }

    /**
     * Moves the turn [id] one place earlier. Its send time is swapped with the turn it
     * passes, so the scheduler (which picks the earliest send time across chats) starts
     * them in the order the user now sees. The first turn has nowhere to move.
     */
    fun moveUp(id: Int): Boolean = synchronized(lock) {
        val list = pending.value.toMutableList()
        val index = list.indexOfFirst { it.id == id }
        if (index <= 0) return false
        val current = list[index]
        val previous = list[index - 1]
        // Zero marks turns restored from older builds; they sort before timed ones, so
        // keep the moved turn untimed whenever the passed turn was (or the moved one is).
        val currentSentAt: Long
        val previousSentAt: Long
        if (previous.sentAt <= 0L) {
            currentSentAt = 0L
            previousSentAt = if (current.sentAt > 0L) current.sentAt else 0L
        } else if (current.sentAt <= 0L) {
            currentSentAt = 0L
            previousSentAt = previous.sentAt
        } else {
            currentSentAt = previous.sentAt
            previousSentAt = current.sentAt
        }
        list[index] = previous.copy(sentAt = previousSentAt)
        list[index - 1] = current.copy(sentAt = currentSentAt)
        pending.value = list
        true
    }

    fun clear() {
        synchronized(lock) { pending.value = emptyList() }
    }

    /** Looks at the oldest message without taking it out of the queue. */
    fun peek(): QueuedTurn? = synchronized(lock) { pending.value.firstOrNull() }

    val size: Int get() = pending.value.size
}

/** A message waiting for the active run to finish. */
data class QueuedTurn(
    val id: Int,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
    val rules: String? = null,
    /** The user chose "try sending images anyway" when this message was queued. */
    val forceVision: Boolean = false,
    /** Chat or Work as it was selected when the message was typed. */
    val interaction: InteractionMode = InteractionMode.WORK,
    /** Wall-clock instant the user pressed Send; zero for queues written by older builds. */
    val sentAt: Long = 0L,
    /** Step budget chosen when the message was sent; 0 means unlimited. */
    val stepLimit: Int = AgentLoop.DEFAULT_MAX_STEPS,
    /** Model id selected when the message was sent, so a queued question is not answered by another. */
    val model: String? = null,
    /** Network switch at send time: a queued turn keeps the user's choice made then. */
    val networkEnabled: Boolean? = null,
    /** Access level at send time: a queued turn keeps the permissions it was sent under. */
    val toolAccess: ToolAccess? = null,
)
