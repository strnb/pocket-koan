package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ContextBudgetTest {

    @Test
    fun estimateTokensRoundsUp() {
        assertThat(ContextBudget.estimateTokens(1)).isEqualTo(1L)
        assertThat(ContextBudget.estimateTokens(3)).isEqualTo(1L)
        assertThat(ContextBudget.estimateTokens(4)).isEqualTo(2L)
    }

    @Test
    fun estimateTokensIsNeverZeroForANonEmptyChat() {
        assertThat(ContextBudget.estimateTokens(1)).isAtLeast(1L)
    }

    @Test
    fun estimateTokensIsZeroForAnEmptyChat() {
        assertThat(ContextBudget.estimateTokens(0)).isEqualTo(0L)
    }

    @Test
    fun usedShareFallsBackToTheDefaultWindow() {
        assertThat(ContextBudget.usedShare(3 * 128_000, null)).isEqualTo(1f)
        assertThat(ContextBudget.usedShare(3_840, null))
            .isWithin(0.000_001f)
            .of(0.01f)
    }

    @Test
    fun usedShareUsesTheGivenWindow() {
        assertThat(ContextBudget.usedShare(3_840, 128_000L))
            .isWithin(0.000_001f)
            .of(0.01f)
        assertThat(ContextBudget.usedShare(3_840, 64_000L))
            .isWithin(0.000_001f)
            .of(0.02f)
    }

    @Test
    fun usedShareClampsAtOne() {
        assertThat(ContextBudget.usedShare(10_000_000, 128_000L)).isEqualTo(1f)
    }

    @Test
    fun usedShareIsZeroForAnEmptyChat() {
        assertThat(ContextBudget.usedShare(0, 128_000L)).isEqualTo(0f)
    }

    @Test
    fun formatTokensBoundaries() {
        assertThat(ContextBudget.formatTokens(999)).isEqualTo("999")
        assertThat(ContextBudget.formatTokens(1_000)).isEqualTo("1.0k")
        assertThat(ContextBudget.formatTokens(999_999)).isEqualTo("1.0M")
        assertThat(ContextBudget.formatTokens(1_000_000)).isEqualTo("1.0M")
    }

    @Test
    fun formatTokensRoundsToOneDecimal() {
        assertThat(ContextBudget.formatTokens(12_400)).isEqualTo("12.4k")
        assertThat(ContextBudget.formatTokens(1_250_000)).isEqualTo("1.3M")
    }

    @Test
    fun formatPercentRoundsToWholePercent() {
        assertThat(ContextBudget.formatPercent(0f)).isEqualTo("0%")
        assertThat(ContextBudget.formatPercent(0.005f)).isEqualTo("1%")
        assertThat(ContextBudget.formatPercent(0.36f)).isEqualTo("36%")
        assertThat(ContextBudget.formatPercent(1f)).isEqualTo("100%")
    }

    @Test
    fun tokenShareMatchesTheCharacterShare() {
        // 300 characters is about 100 tokens, one thousandth of a 100k window.
        val fromChars = ContextBudget.usedShare(chars = 300, contextTokens = 100_000)
        val fromTokens = ContextBudget.usedShare(usedTokens = 100, contextTokens = 100_000)

        assertThat(fromChars).isEqualTo(0.001f)
        assertThat(fromTokens).isEqualTo(0.001f)
    }

    @Test
    fun tokenShareClampsOversizedChats() {
        // The token overload is picked explicitly: positional Int arguments would select
        // the character overload and quietly divide by three.
        assertThat(ContextBudget.usedShare(usedTokens = 250_000, contextTokens = 128_000))
            .isEqualTo(1f)
        assertThat(ContextBudget.usedShare(usedTokens = 64_000, contextTokens = 0))
            .isEqualTo(1f)
    }
}
