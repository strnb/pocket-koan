package app.pocketkoan.agent

import app.pocketkoan.api.WireMessage

/**
 * Keeps a conversation inside the model's context window by dropping the oldest
 * whole turns. Cutting inside a turn would orphan a tool call, which the API rejects.
 */
internal object HistoryBudget {

    /** Rough chars-per-token for mixed English, Russian and code. */
    private const val CHARS_PER_TOKEN = 3

    /** Share of the context window the history may use. */
    private const val HISTORY_SHARE = 0.6

    fun maxChars(contextTokens: Long?): Int {
        val tokens = contextTokens ?: DEFAULT_CONTEXT_TOKENS
        return (tokens * HISTORY_SHARE * CHARS_PER_TOKEN).toInt()
    }

    /**
     * Drops the oldest turns until the rest fits. The newest turn is always kept,
     * even when it alone is larger than the budget; the API error is more honest
     * than sending a truncated question.
     */
    fun trim(messages: List<WireMessage>, maxChars: Int): List<WireMessage> {
        if (messages.isEmpty()) return messages
        val turns = splitIntoTurns(messages)
        if (turns.size <= 1) return messages

        var total = turns.sumOf { turnChars(it) }
        var firstKept = 0
        while (firstKept < turns.lastIndex && total > maxChars) {
            total -= turnChars(turns[firstKept])
            firstKept++
        }
        return turns.drop(firstKept).flatten()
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

    private const val DEFAULT_CONTEXT_TOKENS = 128_000L
}
