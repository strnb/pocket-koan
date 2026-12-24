package app.pocketkoan.ui

import app.pocketkoan.ui.chat.extractFormulas
import app.pocketkoan.ui.markdown.MdBlock
import app.pocketkoan.ui.markdown.extractFormulasFromMarkdown
import app.pocketkoan.ui.markdown.parseInline
import app.pocketkoan.ui.markdown.parseMarkdownBlocks
import app.pocketkoan.ui.markdown.tableToMarkdown
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Random

/**
 * Fuzz-style hardening tests. They do not assert a particular rendering for garbage input,
 * only that every public parser/tokenizer entry point terminates and returns a value.
 */
class MarkdownFuzzTest {

    private val alphabet = listOf(
        "#", "##", " ", "  ", "\t", "*", "**", "***", "_", "__", "~~", "`", "``", "```", "~~~",
        "$", "$$", "\\", "\\$", "\\(", "\\)", "\\[", "\\]", "\\|", "\\*", "|", "---", ":---:", "---:",
        "[", "]", "(", ")", "(", ")", "!", ">", "> ", "- ", "* ", "1. ", "2) ", "\n", "\n\n", "\r\n",
        "\r", "\u0000", "\u0007", "\uD83D\uDE00", "a", "b", "x^2", "\\frac{1}{2}", "\\begin{matrix}",
        "\\end{matrix}", "\\unknownmacro{", "{", "}", "text", "кириллица", "<b>", "&amp;", "https://a.b/c",
    )

    @Test(timeout = 20_000)
    fun randomMarkdownNeverThrows() {
        val random = Random(20261221L)
        repeat(1_200) { iteration ->
            val parts = random.nextInt(1, 28)
            val input = buildString {
                repeat(parts) { append(alphabet[random.nextInt(alphabet.size)]) }
            }
            checkInput(input, iteration)
        }
    }

    @Test(timeout = 20_000)
    fun randomCharactersIncludingSurrogatesAndControlsNeverThrow() {
        val random = Random(7L)
        repeat(500) {
            val length = random.nextInt(0, 160)
            val input = buildString(length) {
                repeat(length) {
                    val kind = random.nextInt(5)
                    when (kind) {
                        0 -> append(random.nextInt(0, 0x80).toChar())
                        1 -> append(random.nextInt(0x80, 0x800).toChar())
                        2 -> append(random.nextInt(0xD800, 0xE000).toChar())
                        else -> append(alphabet[random.nextInt(alphabet.size)])
                    }
                }
            }
            parseInline(input)
            val blocks = parseMarkdownBlocks(input)
            extractFormulas(input)
            for (block in blocks) {
                if (block is MdBlock.Table) tableToMarkdown(block)
            }
        }
    }

    @Test(timeout = 20_000)
    fun everyPrefixOfAHostileStreamingAnswerIsSafe() {
        val sample = buildString {
            append("# Title with \$inline\$ and **bold**\r\n\r\n")
            append("Paragraph with `code | pipe`, \$\\ln|y| = x\$, and a [link](https://example.com/a_(b)).\n\n")
            append("| a | b |\n|:---|---:|\n| `x | y` | \$\$|z|\$\$ |\n| \$\$\\ln|y|\$\$ | 2 |\n\n")
            append("- item one\n  - nested \$\$x^2\$\$\n- item two\n  1. ordered\n\n")
            append("> quote\n> > nested quote\n\n---\n\n")
            append("\$\$\n\\begin{aligned}\na &= b \\\\\nc &= d\n\\end{aligned}\n\$\$\n\n")
            append("\\[\nE = mc^2\n\\]\n\n")
            append("```kotlin\nfun x() = \"\$\$\"\n```\n\n")
            append("~~~\nunclosed fence never closes\n\$\$\nmore")
        }
        for (end in 0..sample.length) {
            val prefix = sample.substring(0, end)
            val blocks = parseMarkdownBlocks(prefix)
            // The streaming preview uses the same parser, so keys cannot change at completion.
            assertThat(blocks).isEqualTo(parseMarkdownBlocks(prefix))
            for (block in blocks) {
                if (block is MdBlock.Paragraph) parseInline(block.text)
                if (block is MdBlock.Heading) parseInline(block.text)
                if (block is MdBlock.Table) tableToMarkdown(block)
            }
            extractFormulas(prefix)
            if (prefix.none { it.code == 0 }) {
                // No assertion on content: just prove these calls terminate for every prefix.
                assertThat(prefix.length).isAtLeast(0)
            }
        }
    }

    @Test(timeout = 10_000)
    fun knownHostileSnippetsAreSafe() {
        val cases = listOf(
            "",
            "\u0000\u0000\u0000",
            "\$",
            "\$\$",
            "\\",
            "\\\\",
            "`",
            "````",
            "**",
            "*_*_*_*_*_*_*_*_",
            "\$\$\$\$\$\$\$\$",
            "\\begin{matrix}",
            "\\frac{",
            "\\left(",
            "a".repeat(50_000),
            ("\$a ").repeat(5_000),
            ("*a ").repeat(5_000),
            ("`a ").repeat(5_000),
            ("[a ").repeat(5_000),
            ("| a ").repeat(1_000) + "\n" + ("|---").repeat(1_000),
            ("> ").repeat(5_000) + "x",
            ("  ").repeat(2_000) + "- deep",
            "😀\u202E\u0000\u0007\r\n\\\$\$x$$",
        )
        for (input in cases) {
            val inline = parseInline(input)
            val blocks = parseMarkdownBlocks(input)
            val formulas = extractFormulasFromMarkdown(input)
            assertThat(inline).isNotNull()
            assertThat(blocks).isNotNull()
            assertThat(formulas).isNotNull()
        }
    }

    private fun checkInput(input: String, iteration: Int) {
        val tokens = parseInline(input)
        val blocks = parseMarkdownBlocks(input)
        val formulas = extractFormulas(input)
        assertThat(tokens).isNotNull()
        assertThat(blocks).isNotNull()
        assertThat(formulas).isNotNull()
        for (block in blocks) {
            when (block) {
                is MdBlock.Table -> assertThat(tableToMarkdown(block)).isNotNull()
                is MdBlock.Quote -> {
                    // Nested blocks must also be well-formed sealed values.
                    assertThat(block.blocks).isNotNull()
                }
                else -> Unit
            }
        }
        assertThat(iteration).isAtLeast(0)
    }
}
