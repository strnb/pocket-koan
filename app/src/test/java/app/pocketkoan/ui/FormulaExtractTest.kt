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

    @Test
    fun includesSingleDollarInlineFormulas() {
        assertThat(extractFormulas("Energy \$E = mc^2\$ and \$\\pi r^2\$."))
            .containsExactly("E = mc^2", "\\pi r^2")
            .inOrder()
    }

    @Test
    fun includesParenAndBracketDelimiters() {
        assertThat(extractFormulas("Inline \\(a_i\\) then \\[\\int_0^1 x\\,dx\\]."))
            .containsExactly("a_i", "\\int_0^1 x\\,dx")
            .inOrder()
    }

    @Test
    fun includesMultilineDisplayAndBracketBlocks() {
        val md = "\$\$\n\\frac{a}{b}\n= c\n\$\$\n\n\\[\nE = mc^2\n\\]"
        assertThat(extractFormulas(md)).containsExactly("\\frac{a}{b}\n= c", "E = mc^2").inOrder()
    }

    @Test
    fun ignoresCurrencyAndEscapedDollars() {
        assertThat(extractFormulas("Costs \$5 and \$10, or \\\$20 for \$x\$."))
            .containsExactly("x")
    }

    @Test
    fun doesNotListTheSameFormulaTwice() {
        assertThat(extractFormulas("\$x\$ and \$\$x\$\$ and \$y\$ and \$x\$"))
            .containsExactly("x", "y")
            .inOrder()
    }

    @Test
    fun ignoresUnclosedMath() {
        assertThat(extractFormulas("broken \$\$x^2 + 1\n\nnext \$y")).isEmpty()
    }

    @Test
    fun findsFormulasInListsQuotesAndTables() {
        val md = """
            - item ${'$'}a_1${'$'}
              - nested ${'$'}a_2${'$'}
            > quote ${'$'}q${'$'}

            | col | formula |
            | --- | --- |
            | x | ${'$'}f(x) = x^2${'$'} |
        """.trimIndent()
        assertThat(extractFormulas(md))
            .containsExactly("a_1", "a_2", "q", "f(x) = x^2")
            .inOrder()
    }

    @Test
    fun handlesCrlfAndUnclosedFence() {
        val crlf = "Intro\r\n\r\n\$\$z = 0\$\$\r\n\r\n\$\$dangling"
        assertThat(extractFormulas(crlf)).containsExactly("z = 0")
    }
}
