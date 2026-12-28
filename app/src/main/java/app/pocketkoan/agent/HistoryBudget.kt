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
        // A catalogue can report an absurd window (or a bug can); the char budget must stay
        // an Int and must not disable trimming by overflowing.
        val chars = tokens.toDouble() * HISTORY_SHARE * CHARS_PER_TOKEN
        return chars.coerceIn(1_000.0, MAX_HISTORY_CHARS.toDouble()).toInt()
    }

    /**
     * Chars per token for one message. Latin text is about 3, CJK is about 1, and a Chinese
     * chat estimated at 3 chars/token silently overflows the window and the provider
     * answers 400 or truncates the answer.
     */
    internal fun charsPerToken(text: String): Double {
        if (text.isEmpty()) return CHARS_PER_TOKEN.toDouble()
        var cjk = 0
        var total = 0
        for (char in text) {
            if (char.isWhitespace()) continue
            total++
            if (isCjk(char)) cjk++
        }
        if (total == 0) return CHARS_PER_TOKEN.toDouble()
        val share = cjk.toDouble() / total
        return CHARS_PER_TOKEN * (1 - share) + 1.1 * share
    }

    private fun isCjk(char: Char): Boolean {
        val code = char.code
        return (code in 0x3040..0x30FF) ||   // kana
            (code in 0x3400..0x4DBF) ||      // CJK ext A
            (code in 0x4E00..0x9FFF) ||      // CJK unified
            (code in 0xAC00..0xD7AF) ||      // hangul
            (code in 0xF900..0xFAFF)         // compatibility
    }

    /** Above this a single turn is a document, not a conversation; trimming stops helping. */
    private const val MAX_HISTORY_CHARS = 1_000_000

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

    /**
     * A turn's cost in "latin chars": CJK characters are worth more, so the budget compares
     * bytes that cost the same number of tokens.
     */
    private fun turnChars(turn: List<WireMessage>): Int = turn.sumOf(::messageCost)

    /** Cost of one wire message in "latin chars": weighted content, tool arguments, role overhead. */
    internal fun messageCost(message: WireMessage): Int {
        val content = message.content.orEmpty()
        val args = message.toolCalls?.joinToString("") { it.function.arguments }.orEmpty()
        return weightedChars(content) + weightedChars(args) + ROLE_OVERHEAD
    }

    /** Text length in "latin chars": CJK text costs more because it packs more tokens per char. */
    internal fun weightedChars(text: String): Int {
        if (text.isEmpty()) return 0
        return (text.length * (CHARS_PER_TOKEN / charsPerToken(text))).toInt()
    }

    // shortcut: approximates the tokenizer; replace with real counting if the API starts
    // rejecting requests that fit this estimate.
    private const val ROLE_OVERHEAD = 24

    /** Window assumed when the catalogue does not say, shared with the context meter. */
    internal const val DEFAULT_CONTEXT_TOKENS = 128_000L

}
