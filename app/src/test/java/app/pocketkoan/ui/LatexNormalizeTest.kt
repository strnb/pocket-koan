package app.pocketkoan.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LatexNormalizeTest {

    @Test
    fun rewritesInlineMathToDoubleDollar() {
        assertThat(normalizeInlineLatex("Уравнение \$y=0\$ верно"))
            .isEqualTo("Уравнение \$\$y=0\$\$ верно")
    }

    @Test
    fun keepsExistingBlocks() {
        val input = "Блок:\n\n\$\$\ny = e^{-x}\n\$\$\n\nконец"
        assertThat(normalizeInlineLatex(input)).isEqualTo(input)
    }

    @Test
    fun handlesBothInlineAndBlock() {
        val input = "Сначала \$a+b\$, потом \$\$c=d\$\$."
        assertThat(normalizeInlineLatex(input))
            .isEqualTo("Сначала \$\$a+b\$\$, потом \$\$c=d\$\$.")
    }

    @Test
    fun handlesSeveralInlineFormulas() {
        assertThat(normalizeInlineLatex("\$a\$ и \$b\$"))
            .isEqualTo("\$\$a\$\$ и \$\$b\$\$")
    }

    @Test
    fun leavesTextWithoutDollarsUntouched() {
        val input = "Обычный текст без формул."
        assertThat(normalizeInlineLatex(input)).isEqualTo(input)
    }

    @Test
    fun escapesPipesInsideMathInTableRows() {
        val input = "| 2 | \$\\ln|y| = x^2 + C\$ | result |"
        assertThat(normalizeInlineLatex(input))
            .isEqualTo("| 2 | \$\$\\ln\\|y\\| = x^2 + C\$\$ | result |")
    }

    @Test
    fun keepsAlreadyEscapedPipes() {
        val input = "| 2 | \$\\ln\\|y\\|\$ | result |"
        assertThat(normalizeInlineLatex(input))
            .isEqualTo("| 2 | \$\$\\ln\\|y\\|\$\$ | result |")
    }

    @Test
    fun leavesPipesOutsideTableMathAlone() {
        val input = "Обычная строка с \$x\$ и | разделителем"
        assertThat(normalizeInlineLatex(input))
            .isEqualTo("Обычная строка с \$\$x\$\$ и | разделителем")
    }

    @Test
    fun rewritesInlineMathWithLatexCommands() {
        assertThat(normalizeInlineLatex("Площадь: \$S = \\pi r^2\$"))
            .isEqualTo("Площадь: \$\$S = \\pi r^2\$\$")
    }

    @Test
    fun escapesCurrencyInsteadOfPairingIt() {
        assertThat(normalizeInlineLatex("Цена \$5 и \$10."))
            .isEqualTo("Цена \\\$5 и \\\$10.")
    }

    @Test
    fun strayDollarDoesNotSwallowFollowingText() {
        assertThat(normalizeInlineLatex("costs \$5, then \$\$x\$\$"))
            .isEqualTo("costs \\\$5, then \$\$x\$\$")
    }

    @Test
    fun keepsExistingDoubleDollarBlock() {
        val input = "Result: \$\$x\$\$."
        assertThat(normalizeInlineLatex(input)).isEqualTo(input)
    }

    @Test
    fun convertsParenAndBracketDelimiters() {
        assertThat(normalizeInlineLatex("\\(x^2\\) and \\[x^2\\]"))
            .isEqualTo("\$\$x^2\$\$ and \$\$x^2\$\$")
    }

    @Test
    fun escapesPipesInSingleDollarMathOnTableRow() {
        assertThat(normalizeInlineLatex("| \$\\ln|y|\$ |"))
            .isEqualTo("| \$\$\\ln\\|y\\|\$\$ |")
    }

    @Test
    fun leavesInlineCodeUntouched() {
        val input = "Use `\$HOME` for the path"
        assertThat(normalizeInlineLatex(input)).isEqualTo(input)
    }

    @Test
    fun leavesFencedCodeUntouched() {
        val input = "```\n| a | b |\n|---|---|\n| \$x\$ | y |\n```"
        assertThat(normalizeInlineLatex(input)).isEqualTo(input)
    }

    @Test
    fun keepsEscapedDollar() {
        val input = "costs \\\$5"
        assertThat(normalizeInlineLatex(input)).isEqualTo(input)
    }
}
