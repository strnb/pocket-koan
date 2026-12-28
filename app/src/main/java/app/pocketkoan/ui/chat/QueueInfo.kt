package app.pocketkoan.ui.chat

import app.pocketkoan.agent.QueuedTurn

/** Pure rules for the queue summary line above the composer. */
object QueueInfo {

    /**
     * How long the oldest waiting turn (by send time) has been waiting, in seconds; null
     * when no waiting turn has a send time (restored from an older build).
     */
    fun waitSeconds(turns: List<QueuedTurn>, now: Long): Long? {
        val oldest = turns
            .filter { it.sentAt > 0L }
            .minByOrNull { it.sentAt }
            ?: return null
        if (now <= oldest.sentAt) return 0L
        return (now - oldest.sentAt) / 1000L
    }
}
