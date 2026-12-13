package app.pocketkoan.ui

import app.pocketkoan.ui.chat.extractFormulas
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormulaExtractTest {

    @Test
    fun keepsTwoInlineFormulasInOrder() {
        assertThat(extractFormulas("First \$\$a+b\$\$, then \$\$c=d\$\$."))
            .containsExactly("a+b", "c=d")
            .inOrder()
    }

    @Test
    fun findsFormulaOnItsOwnLineInMultilineText() {
        assertThat(extractFormulas("Intro\n\n\$\$x^2 + y^2\$\$\n\nOutro"))
            .containsExactly("x^2 + y^2")
    }

    @Test
    fun skipsEmptyFormula() {
        assertThat(extractFormulas("empty \$\$\$\$ here")).isEmpty()
    }

    @Test
    fun ignoresFormulaInsideFencedCodeBlock() {
        val input = "```\n\$\$a\$\$\n```\n\$\$b\$\$"
        assertThat(extractFormulas(input)).containsExactly("b")
    }

    @Test
    fun ignoresFormulaInsideInlineCode() {
        assertThat(extractFormulas("`\$\$a\$\$` and \$\$b\$\$")).containsExactly("b")
    }

    @Test
    fun capsAtFiftyFormulas() {
        val input = buildString {
            repeat(60) { append("\$\$x").append(it).append("\$\$ ") }
        }
        val formulas = extractFormulas(input)
        assertThat(formulas).hasSize(50)
        assertThat(formulas.first()).isEqualTo("x0")
        assertThat(formulas.last()).isEqualTo("x49")
    }

    @Test
    fun capsLongFormulaAtTwoThousandChars() {
        val formulas = extractFormulas("\$\$" + "x".repeat(2_500) + "\$\$")
        assertThat(formulas).hasSize(1)
        assertThat(formulas.first()).hasLength(2_000)
    }
}
