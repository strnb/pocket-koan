package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchQueryTest {

    @Test
    fun oneWordBecomesAPrefixTerm() {
        assertThat(ftsExpression("уравнение")).isEqualTo("уравнение*")
    }

    @Test
    fun severalWordsAreAllRequired() {
        assertThat(ftsExpression("Kotlin coroutines"))
            .isEqualTo("kotlin* coroutines*")
    }

    @Test
    fun punctuationIsStrippedAndDuplicatesCollapse() {
        assertThat(ftsExpression("what is AI, really? AI!"))
            .isEqualTo("what* is* ai* really*")
    }

    @Test
    fun ftsOperatorsCannotReachTheIndex() {
        // Lowercasing keeps AND/OR/NEAR as plain words: FTS4 treats only uppercase as
        // operators.
        assertThat(ftsExpression("AND OR NEAR")).isEqualTo("and* or* near*")
    }

    @Test
    fun oneLetterWordsYieldNothingUsable() {
        assertThat(ftsExpression("C++")).isNull()
        assertThat(ftsExpression("R")).isNull()
        assertThat(ftsExpression("  ...  ")).isNull()
    }

    @Test
    fun ftsTermsExposeTheWordsForHighlighting() {
        assertThat(ftsTerms("Kotlin coroutines")).containsExactly("kotlin", "coroutines").inOrder()
        assertThat(ftsTerms("C++")).isEmpty()
    }

    @Test
    fun longInputIsCapped() {
        val words = (1..20).joinToString(" ") { "word$it" }
        assertThat(ftsTerms(words)).hasSize(8)
    }
    @Test
    fun plainSnippetDropsMathAndEmphasis() {
        val text = "So **the** answer is ${'$'}${'$'}x = 1${'$'}${'$'} and ``code``."
        assertThat(plainSnippet(text)).isEqualTo("So the answer is and code.")
    }

    @Test
    fun plainSnippetKeepsOrdinaryTextReadable() {
        assertThat(plainSnippet("Find the eigenvalues\nof a matrix"))
            .isEqualTo("Find the eigenvalues of a matrix")
    }
    @Test
    fun dropsTheOrphanPeriodLeftByAFormula() {
        val text = "Solved with SymPy: ${'$'}${'$'}y = e^{x^2}${'$'}${'$'}. The document is ready."
        assertThat(plainSnippet(text)).isEqualTo("Solved with SymPy: The document is ready.")
    }
}