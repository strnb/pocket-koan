package app.pocketkoan.agent

import app.pocketkoan.api.WireMessage

/**
 * Keeps a conversation inside the model's context window by dropping the oldest
 * whole turns. Cutting inside a turn would orphan a tool call, which the API rejects.
 */
internal object HistoryBudget {

    /** Rough chars-per-token for mixed English, Russian and code. */
    internal const val CHARS_PER_TOKEN = 3

    /** Share of the context window the history may use. */
    private const val HISTORY_SHARE = 0.6

    data class Result(
        val messages: List<WireMessage>,
        val droppedTurns: Int,
    )

    fun maxChars(contextTokens: Long?): Int {
        val tokens = contextTokens ?: DEFAULT_CONTEXT_TOKENS
        return (tokens * HISTORY_SHARE * CHARS_PER_TOKEN).toInt()
    }

    /**
     * Drops the oldest turns until the rest fits. The newest turn is always kept,
     * even when it alone is larger than the budget; the API error is more honest
     * than sending a truncated question.
     */
    fun trim(messages: List<WireMessage>, maxChars: Int): List<WireMessage> =
        trimDetailed(messages, maxChars).messages

    fun trimDetailed(messages: List<WireMessage>, maxChars: Int): Result {
        if (messages.isEmpty()) return Result(messages, 0)
        val turns = splitIntoTurns(messages)
        if (turns.size <= 1) return Result(messages, 0)

        var total = turns.sumOf { turnChars(it) }
        var firstKept = 0
        while (firstKept < turns.lastIndex && total > maxChars) {
            total -= turnChars(turns[firstKept])
            firstKept++
        }
        if (firstKept == 0) return Result(messages, 0)

        return Result(
            messages = turns.drop(firstKept).flatten(),
            droppedTurns = firstKept,
        )
    }

    /**
     * A short notice for the model that the earliest turns were removed, so it can ask
     * again instead of silently answering the wrong question.
     */
    fun noticeFor(droppedTurns: Int, firstDropped: List<WireMessage>): String? {
        if (droppedTurns == 0) return null
        val gist = firstDropped
            .firstOrNull { it.role == "user" }
            ?.content
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(200)
            .orEmpty()
        val suffix = if (gist.isBlank()) "" else " The first request was: \"$gist\"."
        return "Context note: $droppedTurns earlier turn(s) were removed to fit the window." +
            suffix + " If that information is needed, ask the user again."
    }

    /** A turn starts at a user message and runs until the next one. */
    private fun splitIntoTurns(messages: List<WireMessage>): List<List<WireMessage>> {
        val turns = mutableListOf<MutableList<WireMessage>>()
        for (message in messages) {
            if (message.role == "user" || turns.isEmpty()) {
                turns += mutableListOf(message)
            } else {
                turns.last() += message
            }
        }
        return turns
    }

    private fun turnChars(turn: List<WireMessage>): Int = turn.sumOf { message ->
        (message.content?.length ?: 0) +
            (message.toolCalls?.sumOf { it.function.arguments.length } ?: 0) +
            ROLE_OVERHEAD
    }

    // shortcut: approximates the tokenizer; replace with real counting if the API starts
    // rejecting requests that fit this estimate.
    private const val ROLE_OVERHEAD = 24

    /** Window assumed when the catalogue does not say, shared with the context meter. */
    internal const val DEFAULT_CONTEXT_TOKENS = 128_000L

}
