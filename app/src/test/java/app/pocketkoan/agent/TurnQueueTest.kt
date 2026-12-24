package app.pocketkoan.agent

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TurnQueueTest {

    /** Production takes the head with [TurnQueue.peek] and removes it by id once committed. */
    private fun TurnQueue.takeHead(): QueuedTurn? = peek()?.also { remove(it.id) }

    @Test
    fun keepsOrderAndHandsOutEachTurnOnce() {
        val queue = TurnQueue()
        queue.add("first")
        queue.add("second")

        assertThat(queue.takeHead()?.text).isEqualTo("first")
        assertThat(queue.takeHead()?.text).isEqualTo("second")
        assertThat(queue.takeHead()).isNull()
    }

    @Test
    fun removalSkipsTheDroppedMessage() {
        val queue = TurnQueue()
        val first = queue.add("keep")
        val second = queue.add("drop")
        queue.remove(second.id)

        assertThat(queue.size).isEqualTo(1)
        assertThat(queue.takeHead()?.id).isEqualTo(first.id)
    }

    @Test
    fun clearEmptiesTheQueue() {
        val queue = TurnQueue()
        queue.add("a")
        queue.add("b")
        queue.clear()

        assertThat(queue.size).isEqualTo(0)
        assertThat(queue.takeHead()).isNull()
    }

    @Test
    fun idsAreUniqueAfterRemoval() {
        val queue = TurnQueue()
        val first = queue.add("a")
        queue.remove(first.id)
        val second = queue.add("b")

        assertThat(second.id).isNotEqualTo(first.id)
    }

    @Test
    fun keepsRulesAndStepBudgetTheMessageWasTypedUnder() {
        val queue = TurnQueue()
        queue.add("work", rules = "answer in Russian", stepLimit = 64)

        val turn = queue.takeHead()

        assertThat(turn?.stepLimit).isEqualTo(64)
        assertThat(turn?.rules).isEqualTo("answer in Russian")
    }

    @Test
    fun defaultsToWorkWithTheDefaultBudgetAndNoRules() {
        val turn = TurnQueue().add("hi")

        assertThat(turn.stepLimit).isEqualTo(AgentLoop.DEFAULT_MAX_STEPS)
        assertThat(turn.rules).isNull()
        assertThat(turn.interaction).isEqualTo(InteractionMode.WORK)
        assertThat(turn.forceVision).isFalse()
    }

    @Test
    fun anUnlimitedBudgetIsKeptAsZeroNotTreatedAsMissing() {
        val turn = TurnQueue().add("forever", stepLimit = 0)

        assertThat(turn.stepLimit).isEqualTo(0)
    }

    @Test
    fun peekLooksAtTheHeadWithoutTakingIt() {
        val queue = TurnQueue()
        queue.add("first")
        queue.add("second")

        assertThat(queue.peek()?.text).isEqualTo("first")
        assertThat(queue.peek()?.text).isEqualTo("first")
        assertThat(queue.size).isEqualTo(2)
    }

    @Test
    fun removingTheHeadExposesTheNextTurn() {
        val queue = TurnQueue()
        val first = queue.add("first")
        val second = queue.add("second")

        // A queued turn is removed only after its user row is committed; if the first is
        // dropped explicitly, the next one is still there and is handed out once.
        queue.remove(first.id)

        assertThat(queue.peek()?.id).isEqualTo(second.id)
        assertThat(queue.takeHead()?.id).isEqualTo(second.id)
        assertThat(queue.peek()).isNull()
    }

    @Test
    fun aClaimedHeadCanBeRemovedWithoutTouchingLaterTurns() {
        val queue = TurnQueue()
        queue.add("first")
        val second = queue.add("second")
        val third = queue.add("third")

        val head = queue.peek()!!
        queue.remove(head.id)

        assertThat(queue.takeHead()?.id).isEqualTo(second.id)
        assertThat(queue.takeHead()?.id).isEqualTo(third.id)
        assertThat(queue.takeHead()).isNull()
    }

    @Test
    fun keepsTheInteractionAndVisionChoiceTheMessageWasTypedUnder() {
        val queue = TurnQueue()
        queue.add("chat please", forceVision = true, interaction = InteractionMode.CHAT)

        val turn = queue.takeHead()

        assertThat(turn?.interaction).isEqualTo(InteractionMode.CHAT)
        assertThat(turn?.forceVision).isTrue()
    }

    @Test
    fun keepsTheSendTimeUsedToDropAStaleDraftAfterCrash() {
        val queue = TurnQueue()
        queue.add("queued", sentAt = 1_700_000_000_000L)
        queue.add("older build")

        assertThat(queue.takeHead()?.sentAt).isEqualTo(1_700_000_000_000L)
        // Turns written before the field existed read as zero and simply skip cleanup.
        assertThat(queue.takeHead()?.sentAt).isEqualTo(0L)
    }
}
