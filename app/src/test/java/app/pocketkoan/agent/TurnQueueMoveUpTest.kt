package app.pocketkoan.agent

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TurnQueueMoveUpTest {

    @Test
    fun movingUpSwapsTheSendTimesSoTheSchedulerFollowsTheNewOrder() {
        val queue = TurnQueue()
        val first = queue.add("first", sentAt = 1_000L)
        val second = queue.add("second", sentAt = 2_000L)
        val third = queue.add("third", sentAt = 3_000L)

        assertThat(queue.moveUp(third.id)).isTrue()

        val texts = queue.state().value.map { it.text }
        assertThat(texts).containsExactly("first", "third", "second").inOrder()
        // The scheduler picks the smallest send time across chats: third passed second
        // and must now start before it, while first still goes first.
        assertThat(queue.state().value.first { it.text == "third" }.sentAt).isEqualTo(2_000L)
        assertThat(queue.state().value.first { it.text == "second" }.sentAt).isEqualTo(3_000L)
        assertThat(queue.peek()?.id).isEqualTo(first.id)
    }

    @Test
    fun theHeadAndUnknownIdsStayWhereTheyAre() {
        val queue = TurnQueue()
        val first = queue.add("first", sentAt = 1_000L)
        queue.add("second", sentAt = 2_000L)

        assertThat(queue.moveUp(first.id)).isFalse()
        assertThat(queue.moveUp(9_999)).isFalse()
        assertThat(queue.state().value.map { it.text }).containsExactly("first", "second").inOrder()
    }

    @Test
    fun restoredTurnsWithoutSendTimeKeepSortingFirst() {
        val queue = TurnQueue()
        queue.add("timed", sentAt = 1_000L)
        val restored = queue.add("restored")
        val other = queue.add("other-timed", sentAt = 2_000L)

        assertThat(queue.moveUp(other.id)).isTrue()

        val restoredAfter = queue.state().value.first { it.text == "restored" }
        assertThat(restoredAfter.sentAt).isEqualTo(2_000L)
        val moved = queue.state().value.first { it.text == "other-timed" }
        assertThat(moved.sentAt).isEqualTo(0L)
        assertThat(queue.state().value.map { it.text })
            .containsExactly("timed", "other-timed", "restored").inOrder()
        assertThat(moved.id).isNotEqualTo(restored.id)
        // "timed" stays at the head of this chat; the raised turn sits right after it.
        assertThat(nextQueuedTurn(mapOf("chat" to queue), emptyMap())?.second?.text)
            .isEqualTo("timed")
    }
}
