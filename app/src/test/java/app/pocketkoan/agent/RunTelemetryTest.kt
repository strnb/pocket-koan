package app.pocketkoan.agent

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RunTelemetryTest {

    @Test
    fun approximateTokensRoundUpAndIgnoreEmptyText() {
        assertThat(RunTelemetry.approxTokens(0)).isEqualTo(0)
        assertThat(RunTelemetry.approxTokens(1)).isEqualTo(1)
        assertThat(RunTelemetry.approxTokens(4)).isEqualTo(1)
        assertThat(RunTelemetry.approxTokens(5)).isEqualTo(2)
    }

    @Test
    fun aRateIsNotComputedFromNothingOrAWindowTooShortToMeasure() {
        assertThat(RunTelemetry.rate(0, 5_000)).isEqualTo(0.0)
        assertThat(RunTelemetry.rate(100, 0)).isEqualTo(0.0)
        assertThat(RunTelemetry.rate(100, RunTelemetry.MIN_RATE_WINDOW_MS - 1)).isEqualTo(0.0)
        assertThat(RunTelemetry.rate(100, 2_000)).isWithin(0.001).of(50.0)
    }

    @Test
    fun liveRateCountsFromTheFirstTokenAndStaysQuietBeforeIt() {
        assertThat(RunTelemetry.liveRate(0, 0, 1_000).tokens).isEqualTo(0)
        assertThat(RunTelemetry.liveRate(400, 0, 1_000).rate).isEqualTo(0.0)
        // 400 chars = 100 tokens over 2 s = 50 tok/s.
        val live = RunTelemetry.liveRate(400, 1_000, 3_000)
        assertThat(live.tokens).isEqualTo(100)
        assertThat(live.rate).isWithin(0.001).of(50.0)
    }

    @Test
    fun formattedRateUsesAnHonestPrecision() {
        assertThat(RunTelemetry.formatRate(0.0)).isEmpty()
        assertThat(RunTelemetry.formatRate(Double.NaN)).isEmpty()
        assertThat(RunTelemetry.formatRate(9.4)).isEqualTo("9.4 tok/s")
        assertThat(RunTelemetry.formatRate(38.0)).isEqualTo("38 tok/s")
        assertThat(RunTelemetry.formatRate(1_250.0)).isEqualTo("1.3k tok/s")
    }

    @Test
    fun silenceMeasuresFromTheLastEventAndHasThresholds() {
        assertThat(RunTelemetry.silenceSeconds(10_000, 0)).isEqualTo(0)
        assertThat(RunTelemetry.silenceSeconds(9_000, 10_000)).isEqualTo(0)
        assertThat(RunTelemetry.silenceSeconds(14_999, 10_000)).isEqualTo(4)
        assertThat(RunTelemetry.isQuiet(4)).isFalse()
        assertThat(RunTelemetry.isQuiet(5)).isTrue()
        // A slow local or reasoning model may think for over a minute before its first
        // token; only a long silence counts as stalled, and sooner once text is flowing.
        assertThat(RunTelemetry.looksStalled(89)).isFalse()
        assertThat(RunTelemetry.looksStalled(90)).isTrue()
        assertThat(RunTelemetry.looksStalled(89, RunPhase.STREAMING)).isTrue()
        assertThat(RunTelemetry.looksStalled(29, RunPhase.STREAMING)).isFalse()
        assertThat(RunTelemetry.looksStalled(30, RunPhase.STREAMING)).isTrue()
        // The neutral "quiet" note keeps its early, non-alarming threshold.
        assertThat(RunTelemetry.isQuiet(5)).isTrue()
    }
}
