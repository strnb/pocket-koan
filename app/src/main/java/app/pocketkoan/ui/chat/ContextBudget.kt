package app.pocketkoan.ui.chat

import app.pocketkoan.agent.toWireMessage
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Rough size of a chat inside the model's context window. Pure, so the numbers
 * shown in the info sheet can be tested without Compose or a device.
 */
object ContextBudget {

    /** Same estimate as HistoryBudget: mixed English, Russian and code. */
    const val CHARS_PER_TOKEN = app.pocketkoan.agent.HistoryBudget.CHARS_PER_TOKEN

    /** Window assumed when the model does not report one. */
    const val DEFAULT_CONTEXT_TOKENS = app.pocketkoan.agent.HistoryBudget.DEFAULT_CONTEXT_TOKENS

    /** Tokens for [chars] characters, rounded up; 0 only for an empty chat. */
    fun estimateTokens(chars: Int): Long {
        if (chars <= 0) return 0L
        return (chars.toLong() + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
    }

    /** Share of the window used, clamped to 0f..1f. */
    fun usedShare(chars: Int, contextTokens: Long?): Float =
        usedShare(estimateTokens(chars), contextTokens)

    /** Same share for a token count that was already estimated. */
    fun usedShare(usedTokens: Long, contextTokens: Long?): Float {
        val window = (contextTokens ?: DEFAULT_CONTEXT_TOKENS).coerceAtLeast(1L)
        return (usedTokens.toFloat() / window).coerceIn(0f, 1f)
    }

    /** Short form for an info row: "999", "12.4k", "1.3M". */
    fun formatTokens(tokens: Long): String {
        val safe = tokens.coerceAtLeast(0L)
        return when {
            safe < 1_000L -> safe.toString()
            // Promote before rounding would print "1000.0k".
            safe < 999_950L -> String.format(Locale.ROOT, "%.1fk", safe / 1_000.0)
            else -> String.format(Locale.ROOT, "%.1fM", safe / 1_000_000.0)
        }
    }

    /** Whole-percent label: 0.36 -> "36%". */
    fun formatPercent(share: Float): String = "${(share * 100f).roundToInt()}%"

    /** Share at which the UI starts warning that the context window is filling up. */
    const val HIGH_SHARE = 0.8f

    /**
     * Filled part of the round context ring: 0..1, clamped, NaN treated as empty. Kept
     * separate from [usedShare] so the drawing code never has to guard the value itself.
     */
    fun ringFraction(share: Float): Float = if (share.isNaN()) 0f else share.coerceIn(0f, 1f)

    /** Sweep of the ring in degrees, clockwise from the top: 0..360. */
    fun ringSweepDegrees(share: Float): Float = 360f * ringFraction(share)

    /** True when the ring and its number switch to the warning colour. */
    fun isHigh(share: Float): Boolean = share >= HIGH_SHARE

    /**
     * What one chat costs in its window right now: estimated tokens of the next request
     * (fixed prompt plus the whole stored history), the window, and how many oldest turns
     * the send budget would drop. Pure, so the header badge and the info sheet can be
     * tested without a device.
     */
    data class Usage(
        val usedTokens: Long,
        val windowTokens: Long,
        val share: Float,
        /** Tokens the history may use before the oldest turns are dropped. */
        val limitTokens: Long,
        val droppedTurns: Int,
        val droppedTokens: Long,
        /** True when the stored history alone exceeds the history budget. */
        val overHistoryBudget: Boolean,
    )

    /**
     * Tokens of everything sent before the history: the system prompt, project rules,
     * memory and the JSON of the offered tool schemas. Counted with the same weighted
     * estimator as the history, so the badge cannot disagree with the real request.
     */
    fun overheadTokens(prompt: String, toolsJson: String): Long {
        val history = app.pocketkoan.agent.HistoryBudget
        return estimateTokens(history.weightedChars(prompt) + history.weightedChars(toolsJson))
    }

    fun usage(
        messages: List<app.pocketkoan.data.db.MessageEntity>,
        contextTokens: Long?,
        /** Fixed part of the request (see [overheadTokens]); 0 shows the history alone. */
        overheadTokens: Long = 0L,
    ): Usage {
        val history = app.pocketkoan.agent.HistoryBudget
        val wire = messages.mapNotNull { it.toWireMessage() }
        val totalChars = wire.sumOf(history::messageCost)
        val usedTokens = estimateTokens(totalChars) + overheadTokens.coerceAtLeast(0L)
        val window = (contextTokens ?: DEFAULT_CONTEXT_TOKENS).coerceAtLeast(1L)
        val limitChars = history.maxChars(contextTokens)
        val trimmed = history.trimDetailed(wire, limitChars)
        val keptChars = trimmed.messages.sumOf(history::messageCost)
        val dropped = (totalChars - keptChars).coerceAtLeast(0)
        return Usage(
            usedTokens = usedTokens,
            windowTokens = window,
            share = usedShare(usedTokens, window),
            limitTokens = estimateTokens(limitChars),
            droppedTurns = trimmed.droppedTurns,
            droppedTokens = estimateTokens(dropped),
            overHistoryBudget = trimmed.droppedTurns > 0,
        )
    }
}
