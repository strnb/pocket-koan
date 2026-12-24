package app.pocketkoan.agent

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Ordering and stall handling of the one-run queue, without Android. */
class AgentQueueSelectionTest {

    @Test
    fun theEarliestSendTimeWinsAcrossChatsRegardlessOfMapOrder() {
        val older = TurnQueue().apply { add(text = "first sent", sentAt = 1_000L) }
        val newer = TurnQueue().apply { add(text = "later", sentAt = 2_000L) }
        val queues = linkedMapOf("newer-chat" to newer, "older-chat" to older)

        val next = nextQueuedTurn(queues, emptyMap())

        assertThat(next?.first).isEqualTo("older-chat")
        assertThat(next?.second?.text).isEqualTo("first sent")
    }

    @Test
    fun aRestoredTurnWithNoSendTimeRunsBeforeNewerTurns() {
        val legacy = TurnQueue().apply { add(text = "restored") }
        val newer = TurnQueue().apply { add(text = "later", sentAt = 2_000L) }

        val next = nextQueuedTurn(linkedMapOf("a" to newer, "b" to legacy), emptyMap())

        assertThat(next?.first).isEqualTo("b")
        assertThat(next?.second?.text).isEqualTo("restored")
    }

    @Test
    fun aStalledHeadIsSkippedUntilTheUserRetriesIt() {
        val older = TurnQueue().apply { add(text = "stuck", sentAt = 1_000L) }
        val newer = TurnQueue().apply { add(text = "ready", sentAt = 2_000L) }
        val queues = linkedMapOf("older-chat" to older, "newer-chat" to newer)
        val stalled = mapOf("older-chat" to older.peek()!!.id)

        assertThat(nextQueuedTurn(queues, stalled)?.first).isEqualTo("newer-chat")
        assertThat(nextQueuedTurn(queues, stalled, retryStalled = true)?.first)
            .isEqualTo("older-chat")
    }

    @Test
    fun noWaitingTurnsMeansNothingStarts() {
        assertThat(nextQueuedTurn(emptyMap(), emptyMap())).isNull()
        assertThat(nextQueuedTurn(mapOf("empty" to TurnQueue()), emptyMap())).isNull()
    }
}
