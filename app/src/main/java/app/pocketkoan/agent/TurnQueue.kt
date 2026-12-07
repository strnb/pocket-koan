package app.pocketkoan.agent

import app.pocketkoan.files.Attachment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Messages typed while a run is in flight, waiting for it to finish.
 *
 * Thread-safe because the sender is the UI thread while the pump lives on the run
 * dispatcher; [poll] must hand out each message exactly once.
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
        mode: AgentMode = AgentMode.BUILD,
        rules: String? = null,
    ): QueuedTurn {
        synchronized(lock) {
            nextId++
            val turn = QueuedTurn(nextId, text, attachments, mode, rules)
            pending.value = pending.value + turn
            return turn
        }
    }

    fun remove(id: Int) {
        synchronized(lock) {
            pending.value = pending.value.filterNot { it.id == id }
        }
    }

    fun clear() {
        synchronized(lock) { pending.value = emptyList() }
    }

    /** Takes the oldest message, or null when the queue is empty. */
    fun poll(): QueuedTurn? = synchronized(lock) {
        val current = pending.value
        if (current.isEmpty()) return null
        pending.value = current.drop(1)
        current.first()
    }

    val size: Int get() = pending.value.size
}

/** A message waiting for the active run to finish. */
data class QueuedTurn(
    val id: Int,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
    val mode: AgentMode = AgentMode.BUILD,
    val rules: String? = null,
)
