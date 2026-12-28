package app.pocketkoan.ui.chat

/**
 * Follow-the-tail rule of the chat list. While the reader scrolls, following resumes only
 * when they rest at the very end of the list; sending a question always jumps back to the
 * tail. Pure so the rule is unit-tested without Compose.
 */
object ScrollFollow {

    /**
     * Slack in pixels for "the end is visible": ContentPadding and rounding can leave the
     * last row a few pixels short of the viewport edge when the list is at its end.
     */
    const val END_TOLERANCE_PX = 24

    /**
     * @param following whether the list currently follows new content
     * @param scrolling the user is dragging or flinging right now
     * @param atBottom the last row is fully (or nearly) visible
     * @param userSentNow a new question of this user just appeared
     */
    fun next(following: Boolean, scrolling: Boolean, atBottom: Boolean, userSentNow: Boolean): Boolean =
        when {
            // Sending is an explicit "take me to the answer".
            userSentNow -> true
            // A finger on the list takes control at once: at the first sign of a drag the
            // list is still at the bottom, so "atBottom" must not keep following alive.
            scrolling -> false
            // Not scrolling: follow again only when the list rests at the bottom.
            atBottom -> true
            else -> following
        }

    /**
     * True only when the list rests at its very end: the last item is on screen and its
     * bottom edge reached the viewport. Indices alone are not enough — a long streamed
     * answer is a single list item, so a viewport showing the middle of that item would
     * otherwise count as "near the end" and be pulled back to the tail.
     *
     * @param lastVisibleIndex index of the last item on screen, null for an empty list
     * @param totalItems number of items in the list
     * @param lastVisibleEndOffset bottom edge of that item, in viewport coordinates
     * @param viewportEndOffset bottom edge of the viewport, same coordinates
     */
    fun isAtEnd(
        lastVisibleIndex: Int?,
        totalItems: Int,
        lastVisibleEndOffset: Int,
        viewportEndOffset: Int,
        tolerancePx: Int = END_TOLERANCE_PX,
    ): Boolean {
        if (lastVisibleIndex == null || totalItems <= 0) return false
        if (lastVisibleIndex < totalItems - 1) return false
        return lastVisibleEndOffset <= viewportEndOffset + tolerancePx
    }

    /**
     * Pixels left to scroll to reach the true end, given the bottom edge of the last item
     * ([tailOffset] + [tailSize]) and the end of the viewport. Never negative: an item
     * ending inside the viewport (or beyond its end offset because of padding) means the
     * list is already at its end.
     */
    fun distancePastTail(tailOffset: Int, tailSize: Int, viewportEndOffset: Int): Int =
        (tailOffset.toLong() + tailSize - viewportEndOffset).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /**
     * Whether the jump-to-bottom button should be on screen: there are rows and the end
     * of the list is not in view. A tall last answer counts as "not at the end" while its
     * bottom is below the viewport, even though its index is on screen.
     */
    fun showJumpButton(totalItems: Int, atEnd: Boolean): Boolean = totalItems > 0 && !atEnd
}
