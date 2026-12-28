package app.pocketkoan.agent

import java.util.Locale

/** What the active run is doing right now, for the status row and the live header. */
enum class RunPhase { THINKING, STREAMING, TOOL, STOPPING }

/** Live throughput estimate while a step streams: approximate tokens and tokens per second. */
data class LiveRate(val tokens: Long, val rate: Double)

/**
 * Pure timing and rate helpers for the run UI. No Android types, so every rule here is
 * unit-tested on the JVM.
 */
object RunTelemetry {
    /** Rough chars per token for streaming text: mixed prose, not an exact tokenizer. */
    const val STREAM_CHARS_PER_TOKEN = 4

    /** Quiet time after which the status row admits that nothing is arriving. */
    const val SILENCE_WARN_SECONDS = 5L

    /**
     * Quiet time before a thinking model is called stuck. A local or reasoning model can
     * legitimately prefill a large context for a minute or more before its first token.
     */
    const val SILENCE_STALLED_THINKING_SECONDS = 90L

    /** Once text has started flowing, a pause this long is unusual even for slow models. */
    const val SILENCE_STALLED_STREAMING_SECONDS = 30L

    /** Below this window a rate is noise: the first chunk arrives within a few dozen ms. */
    const val MIN_RATE_WINDOW_MS = 250L

    /** Approximate tokens for [chars] streamed characters; 0 for none. */
    fun approxTokens(chars: Int): Long {
        if (chars <= 0) return 0L
        return (chars.toLong() + STREAM_CHARS_PER_TOKEN - 1) / STREAM_CHARS_PER_TOKEN
    }

    /** Tokens per second for [tokens] over [elapsedMs]; 0 when not measurable. */
    fun rate(tokens: Long, elapsedMs: Long): Double {
        if (tokens <= 0 || elapsedMs < MIN_RATE_WINDOW_MS) return 0.0
        return tokens * 1000.0 / elapsedMs
    }

    /** Live estimate from the characters streamed so far in the current step. */
    fun liveRate(streamedChars: Int, firstTokenAt: Long, now: Long): LiveRate {
        val tokens = approxTokens(streamedChars)
        if (tokens <= 0 || firstTokenAt <= 0L || now <= firstTokenAt) return LiveRate(tokens, 0.0)
        return LiveRate(tokens, rate(tokens, now - firstTokenAt))
    }

    /** Exact average speed from real counts the provider reported, or 0 if not measurable. */
    fun exactRate(completionTokens: Int, durationMs: Long): Double =
        rate(completionTokens.toLong(), durationMs)

    /** "38 tok/s", "9.4 tok/s" or "1.2k tok/s"; empty when there is nothing honest to show. */
    fun formatRate(rate: Double): String = when {
        rate <= 0.0 || rate.isNaN() || rate.isInfinite() -> ""
        rate < 9.95 -> String.format(Locale.ROOT, "%.1f tok/s", rate)
        rate < 1000.0 -> String.format(Locale.ROOT, "%.0f tok/s", rate)
        else -> String.format(Locale.ROOT, "%.1fk tok/s", rate / 1000.0)
    }

    /** Seconds since the last event; 0 when unknown or the clock went backwards. */
    fun silenceSeconds(now: Long, lastEventAt: Long): Long {
        if (lastEventAt <= 0L || now <= lastEventAt) return 0L
        return (now - lastEventAt) / 1000L
    }

    /** True once the stream has been quiet long enough to mention it. */
    fun isQuiet(silenceSeconds: Long): Boolean = silenceSeconds >= SILENCE_WARN_SECONDS

    /**
     * True once the silence is long enough that the provider may be stuck in [phase].
     * Waiting for the first token gets a much longer allowance than a stalled stream.
     */
    fun looksStalled(silenceSeconds: Long, phase: RunPhase = RunPhase.THINKING): Boolean =
        silenceSeconds >= when (phase) {
            RunPhase.STREAMING -> SILENCE_STALLED_STREAMING_SECONDS
            else -> SILENCE_STALLED_THINKING_SECONDS
        }
}
