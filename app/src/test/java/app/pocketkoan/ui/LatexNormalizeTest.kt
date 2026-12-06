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
}
