package app.pocketkoan.agent

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TurnQueueTest {

    @Test
    fun keepsOrderAndHandsOutEachTurnOnce() {
        val queue = TurnQueue()
        queue.add("first")
        queue.add("second")

        assertThat(queue.poll()?.text).isEqualTo("first")
        assertThat(queue.poll()?.text).isEqualTo("second")
        assertThat(queue.poll()).isNull()
    }

    @Test
    fun removalSkipsTheDroppedMessage() {
        val queue = TurnQueue()
        val first = queue.add("keep")
        val second = queue.add("drop")
        queue.remove(second.id)

        assertThat(queue.size).isEqualTo(1)
        assertThat(queue.poll()?.id).isEqualTo(first.id)
    }

    @Test
    fun clearEmptiesTheQueue() {
        val queue = TurnQueue()
        queue.add("a")
        queue.add("b")
        queue.clear()

        assertThat(queue.size).isEqualTo(0)
        assertThat(queue.poll()).isNull()
    }

    @Test
    fun idsAreUniqueAfterRemoval() {
        val queue = TurnQueue()
        val first = queue.add("a")
        queue.remove(first.id)
        val second = queue.add("b")

        assertThat(second.id).isNotEqualTo(first.id)
    }
}
