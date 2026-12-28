package app.pocketkoan.ui.chat

import app.pocketkoan.agent.RunTelemetry

/**
 * Numbers shown in the small line under a finished answer: how long the run took and how
 * fast the model wrote. Speed is real output tokens over the time the model spent
 * generating text, so tool calls, first-token wait and uploads do not slow it down. Pure,
 * so the hidden-zero and short-gap rules are tested on the JVM.
 */
data class MessageMetrics(
    val durationSeconds: Long,
    /** Formatted "38 tok/s", or empty when it cannot be computed honestly. */
    val rate: String,
)

object MessageMeta {

    /** Below this a speed is dominated by rounding and is not shown. */
    const val MIN_RATE_DURATION_MS = 1_000L

    /** Returns null when there is nothing worth printing (old rows, interrupted runs). */
    fun metrics(durationMs: Long, generationMs: Long, completionTokens: Int): MessageMetrics? {
        if (durationMs <= 0L) return null
        val safeDuration = durationMs.coerceAtLeast(0L)
        val rate = if (generationMs >= MIN_RATE_DURATION_MS && completionTokens > 0) {
            RunTelemetry.formatRate(RunTelemetry.exactRate(completionTokens, generationMs))
        } else {
            ""
        }
        return MessageMetrics(
            durationSeconds = safeDuration / 1000L,
            rate = rate,
        )
    }

    /**
     * Average output speed across the given answers, weighted by the time the model spent
     * generating them, or null when no answer has both that time and real token counts.
     * Each sample is (generationMs, completionTokens).
     */
    fun averageRate(samples: List<Pair<Long, Int>>): Double? {
        val usable = samples.filter { (generationMs, tokens) ->
            generationMs >= MIN_RATE_DURATION_MS && tokens > 0
        }
        if (usable.isEmpty()) return null
        val tokens = usable.sumOf { it.second.toLong() }
        val millis = usable.sumOf { it.first }
        val rate = RunTelemetry.exactRate(tokens.toInt(), millis)
        return rate.takeIf { it > 0.0 }
    }
}
