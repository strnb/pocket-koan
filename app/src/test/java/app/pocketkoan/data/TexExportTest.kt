package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TexExportTest {

    private fun render(markdown: String): String = TexExport.render("Doc", markdown)

    @Test
    fun headingBecomesSection() {
        val tex = render("# Hello world\n\ntext")

        assertThat(tex).contains("\\section{Hello world}")
        assertThat(tex).contains("\\begin{document}")
        assertThat(tex).contains("\\end{document}")
    }

    @Test
    fun specialCharactersInBodyTextAreEscaped() {
        val tex = render("a_b 50% & #1")

        assertThat(tex).contains("a\\_b 50\\% \\& \\#1")
    }

    @Test
    fun fencedCodeKeepsAnUnderscoreVerbatim() {
        val tex = render("```\nval a_b = 1\n```")

        assertThat(tex).contains("\\begin{verbatim}\nval a_b = 1\n\\end{verbatim}")
    }

    @Test
    fun dangerousPrimitivesFromUserTextAreNeutralised() {
        val tex = render("\\write18{rm -rf /} and \\input{/etc/passwd}")

        assertThat(tex).doesNotContain("\\write18")
        assertThat(tex).doesNotContain("\\input")
    }

    @Test
    fun displayMathPassesThroughWithTheCaretIntact() {
        val tex = render("\$\$x^2\$\$")

        assertThat(tex).contains("\\[ x^2 \\]")
    }

    @Test
    fun displayMathBlocksNeedTheirClosingFence() {
        val closed = render("\$\$\nx^2\n\$\$")
        assertThat(closed).contains("\\[\nx^2\n\\]")

        val open = render("\$\$\nplain text")
        assertThat(open).doesNotContain("\\[")
        assertThat(open).contains("plain text")
    }

    @Test
    fun boldAndItalicConvert() {
        val tex = render("**bold** and *italic*")

        assertThat(tex).contains("\\textbf{bold}")
        assertThat(tex).contains("\\emph{italic}")
    }

    @Test
    fun cyrillicSurvivesAndIsEscapedNotTransliterated() {
        val tex = render("Привет, мир_1 и 5%")

        assertThat(tex).contains("Привет, мир\\_1 и 5\\%")
    }
}
