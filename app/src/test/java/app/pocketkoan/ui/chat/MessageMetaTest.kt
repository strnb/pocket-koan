package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MessageMetaTest {

    @Test
    fun oldRowsWithoutTimingShowNothing() {
        assertThat(MessageMeta.metrics(0, 0, 0)).isNull()
        assertThat(MessageMeta.metrics(0, 0, 120)).isNull()
    }

    @Test
    fun speedUsesOnlyTheTimeTheModelSpentGeneratingText() {
        // 40.6 s wall clock, but the model wrote for only 20 s (the rest was waiting and tools):
        // 1 520 tokens / 20 s = 76 tok/s, not 1 520 / 40.6 = 37.
        val metrics = MessageMeta.metrics(40_600, 20_000, 1_520)!!
        assertThat(metrics.durationSeconds).isEqualTo(40)
        assertThat(metrics.rate).isEqualTo("76 tok/s")
    }

    @Test
    fun aTooShortGenerationDoesNotClaimASpeed() {
        val metrics = MessageMeta.metrics(600, 599, 40)!!
        assertThat(metrics.rate).isEmpty()
        assertThat(metrics.durationSeconds).isEqualTo(0)
    }

    @Test
    fun timeSpentOutsideGenerationNeverProducesASpeed() {
        // 5 s of waiting, routing or tools and no measured generation: seconds are shown, speed is not.
        val metrics = MessageMeta.metrics(5_000, 0, 120)!!
        assertThat(metrics.rate).isEmpty()
        assertThat(metrics.durationSeconds).isEqualTo(5)
    }

    @Test
    fun averageRateIsWeightedByGenerationTimeAndSkipsUnmeasuredAnswers() {
        assertThat(MessageMeta.averageRate(listOf(500L to 10, 0L to 50))).isNull()
        // 50 tokens in 2 s + 150 tokens in 2 s = 200 tokens in 4 s = 50 tok/s.
        val avg = MessageMeta.averageRate(listOf(2_000L to 50, 200L to 9_999, 2_000L to 150))!!
        assertThat(avg).isWithin(0.001).of(50.0)
    }
}
