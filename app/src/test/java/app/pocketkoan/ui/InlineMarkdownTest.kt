package app.pocketkoan.ui

import app.pocketkoan.ui.markdown.InlineToken
import app.pocketkoan.ui.markdown.inlinePlainText
import app.pocketkoan.ui.markdown.parseInline
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InlineMarkdownTest {

    @Test
    fun plainTextAndEmptyInput() {
        assertThat(parseInline("")).isEmpty()
        assertThat(parseInline("hello world")).containsExactly(InlineToken.Text("hello world"))
    }

    @Test
    fun parsesStrongEmphasisAndStrike() {
        assertThat(parseInline("hello **bold** world")).containsExactly(
            InlineToken.Text("hello "),
            InlineToken.Strong(listOf(InlineToken.Text("bold"))),
            InlineToken.Text(" world"),
        ).inOrder()
        assertThat(parseInline("~~gone~~")).containsExactly(
            InlineToken.Strike(listOf(InlineToken.Text("gone"))),
        )
        assertThat(parseInline("_italic_ and __bold__")).containsExactly(
            InlineToken.Emphasis(listOf(InlineToken.Text("italic"))),
            InlineToken.Text(" and "),
            InlineToken.Strong(listOf(InlineToken.Text("bold"))),
        ).inOrder()
    }

    @Test
    fun parsesNestedStrongWithEmphasis() {
        assertThat(parseInline("**bold *italic* bold**")).containsExactly(
            InlineToken.Strong(
                listOf(
                    InlineToken.Text("bold "),
                    InlineToken.Emphasis(listOf(InlineToken.Text("italic"))),
                    InlineToken.Text(" bold"),
                ),
            ),
        )
        assertThat(parseInline("*italic **bold** end*")).containsExactly(
            InlineToken.Emphasis(
                listOf(
                    InlineToken.Text("italic "),
                    InlineToken.Strong(listOf(InlineToken.Text("bold"))),
                    InlineToken.Text(" end"),
                ),
            ),
        )
    }

    @Test
    fun underscoreInsideWordsIsLiteral() {
        assertThat(parseInline("snake_case_name")).containsExactly(InlineToken.Text("snake_case_name"))
        assertThat(parseInline("foo__bar__baz")).containsExactly(InlineToken.Text("foo__bar__baz"))
    }

    @Test
    fun starsSurroundedBySpacesAreLiteral() {
        assertThat(parseInline("2 * 3 * 4")).containsExactly(InlineToken.Text("2 * 3 * 4"))
        assertThat(parseInline("* item")).containsExactly(InlineToken.Text("* item"))
    }

    @Test
    fun codeSpansTakePrecedenceOverMarkdownAndMath() {
        assertThat(parseInline("Use `**not bold** \$x\$` now")).containsExactly(
            InlineToken.Text("Use "),
            InlineToken.Code("**not bold** \$x\$"),
            InlineToken.Text(" now"),
        ).inOrder()
        assertThat(parseInline("`` code ` x ``")).containsExactly(InlineToken.Code("code ` x"))
    }

    @Test
    fun codeSpanNormalizesLineEndingsAndKeepsUnclosedLiteral() {
        assertThat(parseInline("`a\nb`")).containsExactly(InlineToken.Code("a b"))
        assertThat(parseInline("`not closed")).containsExactly(InlineToken.Text("`not closed"))
        assertThat(parseInline("`  `")).containsExactly(InlineToken.Code("  "))
    }

    @Test
    fun parsesInlineMathDelimiters() {
        assertThat(parseInline("Energy \$E = mc^2\$!")).containsExactly(
            InlineToken.Text("Energy "),
            InlineToken.Math("E = mc^2", closed = true),
            InlineToken.Text("!"),
        ).inOrder()
        assertThat(parseInline("a \$\$x^2\$\$ b")).containsExactly(
            InlineToken.Text("a "),
            InlineToken.Math("x^2", closed = true),
            InlineToken.Text(" b"),
        ).inOrder()
        assertThat(parseInline("\\(a_i\\) then \\[\\int_0^1 x\\,dx\\]")).containsExactly(
            InlineToken.Math("a_i", closed = true),
            InlineToken.Text(" then "),
            InlineToken.Math("\\int_0^1 x\\,dx", closed = true),
        ).inOrder()
    }

    @Test
    fun inlineMathWinsOverEmphasisDelimitersInsideIt() {
        assertThat(parseInline("*a \$x*y\$ b*")).containsExactly(
            InlineToken.Emphasis(
                listOf(
                    InlineToken.Text("a "),
                    InlineToken.Math("x*y", closed = true),
                    InlineToken.Text(" b"),
                ),
            ),
        )
    }

    @Test
    fun currencyIsNotMath() {
        assertThat(parseInline("\$5 and \$10")).containsExactly(InlineToken.Text("\$5 and \$10"))
        assertThat(parseInline("price \$x\$5")).containsExactly(InlineToken.Text("price \$x\$5"))
        assertThat(parseInline("costs \$5, then \$\$x\$\$")).containsExactly(
            InlineToken.Text("costs \$5, then "),
            InlineToken.Math("x", closed = true),
        ).inOrder()
    }

    @Test
    fun escapedDollarAndPunctuationAreLiteral() {
        assertThat(parseInline("costs \\\$5")).containsExactly(InlineToken.Text("costs \$5"))
        assertThat(parseInline("\\*not italic\\*")).containsExactly(InlineToken.Text("*not italic*"))
        assertThat(parseInline("\\`not code\\`")).containsExactly(InlineToken.Text("`not code`"))
        assertThat(parseInline("a \\\\ b")).containsExactly(InlineToken.Text("a \\ b"))
    }

    @Test
    fun unclosedDelimitersAreLiteralText() {
        assertThat(parseInline("**bold")).containsExactly(InlineToken.Text("**bold"))
        assertThat(parseInline("*italic")).containsExactly(InlineToken.Text("*italic"))
        assertThat(parseInline("~~strike")).containsExactly(InlineToken.Text("~~strike"))
        assertThat(parseInline("[link](https://example.com")).containsExactly(
            InlineToken.Text("[link](https://example.com"),
        )
        assertThat(parseInline("\$x")).containsExactly(InlineToken.Text("\$x"))
        assertThat(parseInline("\\(x")).containsExactly(InlineToken.Text("\\(x"))
    }

    @Test
    fun unclosedDoubleDollarIsOpenMathTokenForPreview() {
        assertThat(parseInline("\$\$x + 1")).containsExactly(
            InlineToken.Math("x + 1", closed = false),
        )
        assertThat(parseInline("\$\$")).containsExactly(InlineToken.Text("\$\$"))
        assertThat(parseInline("\$\$\$\$")).containsExactly(InlineToken.Text("\$\$\$\$"))
    }

    @Test
    fun parsesLinksAndKeepsFormattedLabelAsPlainText() {
        assertThat(parseInline("[OpenAI](https://openai.com)")).containsExactly(
            InlineToken.Link("OpenAI", "https://openai.com"),
        )
        assertThat(parseInline("[**bold** link](https://example.com/a_(b))")).containsExactly(
            InlineToken.Link("bold link", "https://example.com/a_(b)"),
        )
        assertThat(parseInline("[x](javascript:alert(1))")).containsExactly(
            InlineToken.Link("x", "javascript:alert(1)"),
        )
    }

    @Test
    fun integerAndControlCharactersSurviveTokenization() {
        val raw = "a\u0000b \uD83D\uDE00 \t end"
        assertThat(parseInline(raw)).containsExactly(InlineToken.Text(raw))
        assertThat(inlinePlainText(parseInline("**a** `b` \$c\$ [d](https://e.f)")))
            .isEqualTo("a b c d")
    }

    @Test
    fun nestingDepthIsBounded() {
        val tokens = parseInline("**a *b ~~c *d* e~~ f* g**")
        assertThat(maxTokenDepth(tokens)).isAtMost(4)
        assertThat(parseInline("**a *b ~~c *d* e~~ f* g**")).isNotEmpty()

        val veryDeep = "**a *b ~~c *d _e *f ~~g *h* i~~ j* k_ l* m~~ n* o**"
        assertThat(maxTokenDepth(parseInline(veryDeep))).isAtMost(4)
    }

    private fun maxTokenDepth(tokens: List<InlineToken>): Int {
        var max = 0
        for (token in tokens) {
            val depth = when (token) {
                is InlineToken.Strong -> 1 + maxTokenDepth(token.children)
                is InlineToken.Emphasis -> 1 + maxTokenDepth(token.children)
                is InlineToken.Strike -> 1 + maxTokenDepth(token.children)
                else -> 0
            }
            if (depth > max) max = depth
        }
        return max
    }
}
