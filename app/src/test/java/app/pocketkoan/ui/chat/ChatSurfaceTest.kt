package app.pocketkoan.ui.chat

import app.pocketkoan.agent.QueuedTurn
import app.pocketkoan.data.db.MessageEntity
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChatSurfaceTest {

    @Test
    fun queueWaitIsMeasuredFromTheOldestTimedTurn() {
        val now = 10_000L
        assertThat(QueueInfo.waitSeconds(emptyList(), now)).isNull()
        assertThat(QueueInfo.waitSeconds(listOf(QueuedTurn(1, "restored")), now)).isNull()
        val turns = listOf(
            QueuedTurn(1, "newer", sentAt = 9_000L),
            QueuedTurn(2, "older", sentAt = 5_500L),
        )
        assertThat(QueueInfo.waitSeconds(turns, now)).isEqualTo(4)
        assertThat(QueueInfo.waitSeconds(turns, 4_000L)).isEqualTo(0)
    }

    @Test
    fun theFirstSignOfADragReleasesTheListEvenWhileStillAtTheBottom() {
        // A drag just started: the list has not moved yet, so atBottom is still true.
        // Following must stop at once, otherwise the next streamed chunk scrollToEnd()
        // cancels the gesture and snaps the reader back down.
        assertThat(
            ScrollFollow.next(following = true, scrolling = true, atBottom = true, userSentNow = false),
        ).isFalse()
        assertThat(
            ScrollFollow.next(following = true, scrolling = true, atBottom = false, userSentNow = false),
        ).isFalse()
    }

    @Test
    fun followingResumesOnlyWhenTheListRestsAtTheBottomOrAfterSending() {
        // Drag released in the middle of the history: stay where the reader is.
        assertThat(
            ScrollFollow.next(following = false, scrolling = false, atBottom = false, userSentNow = false),
        ).isFalse()
        // Not scrolling and resting at the bottom again: follow the stream once more.
        assertThat(
            ScrollFollow.next(following = false, scrolling = false, atBottom = true, userSentNow = false),
        ).isTrue()
        // A reader who was already following keeps following until a drag starts.
        assertThat(
            ScrollFollow.next(following = true, scrolling = false, atBottom = false, userSentNow = false),
        ).isTrue()
        // Sending always jumps back to the tail, even while the list is still moving.
        assertThat(
            ScrollFollow.next(following = false, scrolling = true, atBottom = false, userSentNow = true),
        ).isTrue()
    }

    @Test
    fun theEndMeansTheLastItemIsVisibleNotMerelyTheBigAnswerAboveIt() {
        // Ten items, the streamed answer is item 8 and the status row is item 9.
        // Viewport parked in the middle of the answer: item 8 is the last visible one.
        assertThat(
            ScrollFollow.isAtEnd(lastVisibleIndex = 8, totalItems = 10, lastVisibleEndOffset = 2500, viewportEndOffset = 2016),
        ).isFalse()
        // The status row is cut off by the bottom edge (more than the slack): not at the end yet.
        assertThat(
            ScrollFollow.isAtEnd(lastVisibleIndex = 9, totalItems = 10, lastVisibleEndOffset = 2060, viewportEndOffset = 2016),
        ).isFalse()
        // At the tail: the last item is fully inside the viewport (within the tolerance).
        assertThat(
            ScrollFollow.isAtEnd(lastVisibleIndex = 9, totalItems = 10, lastVisibleEndOffset = 1900, viewportEndOffset = 2016),
        ).isTrue()
        assertThat(
            ScrollFollow.isAtEnd(lastVisibleIndex = 9, totalItems = 10, lastVisibleEndOffset = 2030, viewportEndOffset = 2016),
        ).isTrue()
        // Empty list or bogus offsets never count as the end.
        assertThat(ScrollFollow.isAtEnd(null, 0, 0, 2016)).isFalse()
    }

    @Test
    fun flingEndingInsideALongAnswerDoesNotRestartFollowing() {
        // During the fling the list is scrolling, so following stops.
        val duringFling = ScrollFollow.next(following = true, scrolling = true, atBottom = false, userSentNow = false)
        assertThat(duringFling).isFalse()
        // Fling ends with the middle of the big answer under the viewport: isAtEnd is false,
        // so following must stay off and the next streamed chunk must not scrollToEnd.
        val atRest = ScrollFollow.next(following = duringFling, scrolling = false, atBottom = false, userSentNow = false)
        assertThat(atRest).isFalse()
        // Only resting back at the real end resumes following.
        val backAtEnd = ScrollFollow.next(following = duringFling, scrolling = false, atBottom = true, userSentNow = false)
        assertThat(backAtEnd).isTrue()
    }

    private fun msg(role: String, content: String, id: String = role + content.hashCode()) = MessageEntity(
        id = id,
        sessionId = "s",
        role = role,
        content = content,
        createdAt = 1L,
    )

    @Test
    fun usageCountsHistoryAndReportsWhatTheSendBudgetWouldDrop() {
        val small = listOf(msg("user", "hi"), msg("assistant", "hello"))
        val fits = ContextBudget.usage(small, contextTokens = 1_000L)
        assertThat(fits.droppedTurns).isEqualTo(0)
        assertThat(fits.overHistoryBudget).isFalse()
        assertThat(fits.limitTokens).isGreaterThan(0L)
        assertThat(fits.usedTokens).isGreaterThan(0L)

        val big = listOf(
            msg("user", "a".repeat(1_000), id = "u1"),
            msg("assistant", "b".repeat(1_000), id = "a1"),
            msg("user", "c".repeat(1_000), id = "u2"),
            msg("assistant", "d".repeat(1_000), id = "a2"),
        )
        val over = ContextBudget.usage(big, contextTokens = 1_000L)
        assertThat(over.overHistoryBudget).isTrue()
        assertThat(over.droppedTurns).isAtLeast(1)
        assertThat(over.droppedTokens).isGreaterThan(0L)
        assertThat(over.share).isEqualTo(1f)
    }

    @Test
    fun usageWithoutAWindowFallsBackToTheDefault() {
        val usage = ContextBudget.usage(listOf(msg("user", "hi")), contextTokens = null)
        assertThat(usage.windowTokens).isEqualTo(ContextBudget.DEFAULT_CONTEXT_TOKENS)
        assertThat(usage.share).isLessThan(0.01f)
    }

    @Test
    fun fixedPromptOverheadCountsTowardsTheNextRequest() {
        val one = listOf(msg("user", "hi"))
        val historyOnly = ContextBudget.usage(one, contextTokens = 128_000L)
        // A 30 KB AGENTS.md plus prompt and tools is about 10 000 tokens before any message.
        val withPrompt = ContextBudget.usage(one, contextTokens = 128_000L, overheadTokens = 10_000L)

        assertThat(withPrompt.usedTokens).isEqualTo(historyOnly.usedTokens + 10_000L)
        assertThat(withPrompt.share).isGreaterThan(historyOnly.share)
        assertThat(withPrompt.share).isWithin(0.001f).of(10_000f / 128_000f)
        // The history budget itself is unchanged: overhead never drops turns by itself.
        assertThat(withPrompt.droppedTurns).isEqualTo(0)
    }

    @Test
    fun cjkTextIsCountedAtItsRealTokenWeight() {
        // 600 Chinese characters are about 545 tokens at 1.1 chars/token, not 200 at 3.
        val cjk = ContextBudget.usage(listOf(msg("user", "\u4e2d".repeat(600))), contextTokens = 128_000L)
        assertThat(cjk.usedTokens).isGreaterThan(500L)
    }

    @Test
    fun overheadTokensUseTheSameWeightedEstimatorAsHistory() {
        val latin = ContextBudget.overheadTokens(prompt = "a".repeat(3_000), toolsJson = "")
        assertThat(latin).isEqualTo(1_000L)
        val cjk = ContextBudget.overheadTokens(prompt = "\u4e2d".repeat(1_100), toolsJson = "")
        assertThat(cjk).isGreaterThan(900L)
        assertThat(ContextBudget.overheadTokens(prompt = "", toolsJson = "")).isEqualTo(0L)
    }

    @Test
    fun ringFillIsClampedAndNeverNegativeOrNaN() {
        assertThat(ContextBudget.ringFraction(0f)).isEqualTo(0f)
        assertThat(ContextBudget.ringFraction(0.42f)).isEqualTo(0.42f)
        assertThat(ContextBudget.ringFraction(1f)).isEqualTo(1f)
        assertThat(ContextBudget.ringFraction(1.7f)).isEqualTo(1f)
        assertThat(ContextBudget.ringFraction(-0.1f)).isEqualTo(0f)
        assertThat(ContextBudget.ringFraction(Float.NaN)).isEqualTo(0f)
        assertThat(ContextBudget.ringSweepDegrees(0.25f)).isEqualTo(90f)
        assertThat(ContextBudget.ringSweepDegrees(5f)).isEqualTo(360f)
        assertThat(ContextBudget.ringSweepDegrees(-1f)).isEqualTo(0f)
    }

    @Test
    fun ringTurnsToTheWarningColourAtEightyPercent() {
        assertThat(ContextBudget.isHigh(0f)).isFalse()
        assertThat(ContextBudget.isHigh(0.799f)).isFalse()
        assertThat(ContextBudget.isHigh(0.8f)).isTrue()
        assertThat(ContextBudget.isHigh(1f)).isTrue()
    }

    @Test
    fun distancePastTailIsTheRealDistanceToTheBottomOfTheLastItem() {
        // Last item's bottom is 3000 px below the viewport end: that is what is left to scroll.
        assertThat(ScrollFollow.distancePastTail(tailOffset = 1200, tailSize = 3816, viewportEndOffset = 2016))
            .isEqualTo(3000)
        // Bottom exactly at the viewport end: nothing left.
        assertThat(ScrollFollow.distancePastTail(tailOffset = 100, tailSize = 1916, viewportEndOffset = 2016))
            .isEqualTo(0)
        // Item fully inside the viewport: never a negative scroll.
        assertThat(ScrollFollow.distancePastTail(tailOffset = 0, tailSize = 400, viewportEndOffset = 2016))
            .isEqualTo(0)
        // Huge values do not overflow into a negative delta.
        assertThat(ScrollFollow.distancePastTail(Int.MAX_VALUE, Int.MAX_VALUE, 0))
            .isEqualTo(Int.MAX_VALUE)
    }

    @Test
    fun jumpButtonShowsExactlyWhenThereIsContentAndTheEndIsOutOfView() {
        assertThat(ScrollFollow.showJumpButton(totalItems = 0, atEnd = true)).isFalse()
        assertThat(ScrollFollow.showJumpButton(totalItems = 5, atEnd = true)).isFalse()
        assertThat(ScrollFollow.showJumpButton(totalItems = 5, atEnd = false)).isTrue()
        // During streaming at the bottom the button stays hidden; scrolled up it appears.
        assertThat(ScrollFollow.showJumpButton(totalItems = 3, atEnd = false)).isTrue()
    }
}
