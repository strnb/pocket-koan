package app.pocketkoan.ui

import app.pocketkoan.ui.markdown.MdBlock
import app.pocketkoan.ui.markdown.parseInline
import app.pocketkoan.ui.markdown.parseMarkdownBlocks
import app.pocketkoan.ui.markdown.streamPreviewBlocks
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownBlocksTest {

    @Test
    fun parsesAtxHeadingsAndTrimsClosingHashes() {
        assertThat(parseMarkdownBlocks("# Title")).containsExactly(MdBlock.Heading(1, "Title"))
        assertThat(parseMarkdownBlocks("### Title ###")).containsExactly(MdBlock.Heading(3, "Title"))
        assertThat(parseMarkdownBlocks("## C#")).containsExactly(MdBlock.Heading(2, "C#"))
        assertThat(parseMarkdownBlocks("####### seven")).containsExactly(MdBlock.Paragraph("####### seven"))
        assertThat(parseMarkdownBlocks("#no-space")).containsExactly(MdBlock.Paragraph("#no-space"))
        assertThat(parseMarkdownBlocks("   ###### Deep")).containsExactly(MdBlock.Heading(6, "Deep"))
    }

    @Test
    fun keepsParagraphLinesAndSeparatesOnBlankLines() {
        val blocks = parseMarkdownBlocks("line one\nline two\n\nsecond para")
        assertThat(blocks).containsExactly(
            MdBlock.Paragraph("line one\nline two"),
            MdBlock.Paragraph("second para"),
        ).inOrder()
    }

    @Test
    fun normalizesCrlfAndLoneCr() {
        val blocks = parseMarkdownBlocks("# A\r\n\r\ntext\r\n\r\nmore\rnext")
        assertThat(blocks).containsExactly(
            MdBlock.Heading(1, "A"),
            MdBlock.Paragraph("text"),
            MdBlock.Paragraph("more\nnext"),
        ).inOrder()
    }

    @Test
    fun parsesFenceWithLanguage() {
        val md = "```kotlin\nfun main() {\n    println(1)\n}\n```\nAfter"
        assertThat(parseMarkdownBlocks(md)).containsExactly(
            MdBlock.CodeBlock("kotlin", "fun main() {\n    println(1)\n}", closed = true),
            MdBlock.Paragraph("After"),
        ).inOrder()
    }

    @Test
    fun parsesTildeFenceAndClosingFenceMustBeLongEnough() {
        assertThat(parseMarkdownBlocks("~~~python\nprint(1)\n~~~"))
            .containsExactly(MdBlock.CodeBlock("python", "print(1)", closed = true))
        val four = "````\n```\ninner\n```\n````"
        assertThat(parseMarkdownBlocks(four))
            .containsExactly(MdBlock.CodeBlock("", "```\ninner\n```", closed = true))
    }

    @Test
    fun unclosedFenceConsumesTheRestAsCode() {
        val md = "Intro\n\n```js\nlet a = 1;\n\nlet b = **not bold**"
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).hasSize(2)
        assertThat(blocks[0]).isEqualTo(MdBlock.Paragraph("Intro"))
        val code = blocks[1] as MdBlock.CodeBlock
        assertThat(code.language).isEqualTo("js")
        assertThat(code.closed).isFalse()
        assertThat(code.code).isEqualTo("let a = 1;\n\nlet b = **not bold**")
    }

    @Test
    fun parsesIndentedCodeBlocks() {
        val md = "    x = 1\n    y = 2\n\ntext"
        assertThat(parseMarkdownBlocks(md)).containsExactly(
            MdBlock.CodeBlock("", "x = 1\ny = 2", closed = true),
            MdBlock.Paragraph("text"),
        ).inOrder()
        assertThat(parseMarkdownBlocks("\tcode")).containsExactly(MdBlock.CodeBlock("", "code", closed = true))
    }

    @Test
    fun codeBlockIsNeverParsedAsMarkdown() {
        val md = "```\n# not heading\n- not list\n\$\$not math\$\$\n| a | b |\n|---|---|\n```"
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).hasSize(1)
        val code = blocks.single() as MdBlock.CodeBlock
        assertThat(code.code).contains("# not heading")
        assertThat(code.code).contains("- not list")
        assertThat(code.code).contains("\$\$not math\$\$")
    }

    @Test
    fun parsesUnorderedAndOrderedLists() {
        assertThat(parseMarkdownBlocks("- one\n- two\n* three")).containsExactly(
            MdBlock.ListBlock(ordered = false, start = 1, items = listOf("one", "two", "three")),
        )
        assertThat(parseMarkdownBlocks("1. one\n2. two")).containsExactly(
            MdBlock.ListBlock(ordered = true, start = 1, items = listOf("one", "two")),
        )
        assertThat(parseMarkdownBlocks("3) three\n4) four")).containsExactly(
            MdBlock.ListBlock(ordered = true, start = 3, items = listOf("three", "four")),
        )
        assertThat(parseMarkdownBlocks("10. ten\n11. eleven")).containsExactly(
            MdBlock.ListBlock(ordered = true, start = 10, items = listOf("ten", "eleven")),
        )
    }

    @Test
    fun listItemsKeepNestedListsAndContinuationLines() {
        val md = "- parent\n  - child a\n  - child b\n- next"
        assertThat(parseMarkdownBlocks(md)).containsExactly(
            MdBlock.ListBlock(false, 1, listOf("parent\n- child a\n- child b", "next")),
        )
        val continuation = "- first line\n  second line\ncontinued lazily\n- next"
        assertThat(parseMarkdownBlocks(continuation)).containsExactly(
            MdBlock.ListBlock(false, 1, listOf("first line\nsecond line\ncontinued lazily", "next")),
        )
    }

    @Test
    fun listItemsSupportInlineMarkdownAndBlocksAfterTheList() {
        val blocks = parseMarkdownBlocks("- **bold** item\n- `code` item\n\n# Heading")
        assertThat(blocks).hasSize(2)
        val list = blocks[0] as MdBlock.ListBlock
        assertThat(list.items).containsExactly("**bold** item", "`code` item").inOrder()
        assertThat(blocks[1]).isEqualTo(MdBlock.Heading(1, "Heading"))
    }

    @Test
    fun looseListItemsStayInOneList() {
        val blocks = parseMarkdownBlocks("- a\n\n- b\n\nParagraph")
        assertThat(blocks).hasSize(2)
        assertThat(blocks[0]).isEqualTo(MdBlock.ListBlock(false, 1, listOf("a", "b")))
        assertThat(blocks[1]).isEqualTo(MdBlock.Paragraph("Paragraph"))
    }

    @Test
    fun emptyListItemAndEmptyCodeBlockDoNotCrash() {
        assertThat(parseMarkdownBlocks("- \n- b")).containsExactly(
            MdBlock.ListBlock(false, 1, listOf("", "b")),
        )
        assertThat(parseMarkdownBlocks("```\n```")).containsExactly(MdBlock.CodeBlock("", "", closed = true))
    }

    @Test
    fun parsesQuotesIncludingNestedBlocks() {
        assertThat(parseMarkdownBlocks("> hello\n> world")).containsExactly(
            MdBlock.Quote(listOf(MdBlock.Paragraph("hello\nworld"))),
        )
        assertThat(parseMarkdownBlocks("> > nested")).containsExactly(
            MdBlock.Quote(listOf(MdBlock.Quote(listOf(MdBlock.Paragraph("nested"))))),
        )
        assertThat(parseMarkdownBlocks("> - a\n> - b")).containsExactly(
            MdBlock.Quote(listOf(MdBlock.ListBlock(false, 1, listOf("a", "b")))),
        )
        assertThat(parseMarkdownBlocks("> ```\n> code\n> ```")).containsExactly(
            MdBlock.Quote(listOf(MdBlock.CodeBlock("", "code", closed = true))),
        )
    }

    @Test
    fun parsesThematicBreaks() {
        val blocks = parseMarkdownBlocks("A\n\n---\n\n***\n\n_ _ _\n\nB")
        assertThat(blocks).containsExactly(
            MdBlock.Paragraph("A"),
            MdBlock.Rule,
            MdBlock.Rule,
            MdBlock.Rule,
            MdBlock.Paragraph("B"),
        ).inOrder()
        assertThat(parseMarkdownBlocks("---")).containsExactly(MdBlock.Rule)
        assertThat(parseMarkdownBlocks("**bold**")).containsExactly(MdBlock.Paragraph("**bold**"))
    }

    @Test
    fun parsesDisplayMathForms() {
        assertThat(parseMarkdownBlocks("\$\$\nx^2 + y^2 = z^2\n\$\$")).containsExactly(
            MdBlock.MathBlock("x^2 + y^2 = z^2", closed = true),
        )
        assertThat(parseMarkdownBlocks("\$\$E = mc^2\$\$")).containsExactly(
            MdBlock.MathBlock("E = mc^2", closed = true),
        )
        assertThat(parseMarkdownBlocks("\\[\n\\int_0^1 x\\,dx\n\\]")).containsExactly(
            MdBlock.MathBlock("\\int_0^1 x\\,dx", closed = true),
        )
        assertThat(parseMarkdownBlocks("\\[ a = b \\]")).containsExactly(
            MdBlock.MathBlock("a = b", closed = true),
        )
    }

    @Test
    fun displayMathKeepsSurroundingBlocksAndTrailingText() {
        val md = "Text\n\n\$\$\na\n= b\n\$\$\n\nAfter"
        assertThat(parseMarkdownBlocks(md)).containsExactly(
            MdBlock.Paragraph("Text"),
            MdBlock.MathBlock("a\n= b", closed = true),
            MdBlock.Paragraph("After"),
        ).inOrder()

        val sameLine = parseMarkdownBlocks("\$\$\nx = 1\n\$\$ trailing")
        assertThat(sameLine).containsExactly(
            MdBlock.MathBlock("x = 1", closed = true),
            MdBlock.Paragraph("trailing"),
        ).inOrder()
    }

    @Test
    fun unclosedDisplayMathBecomesAnOpenMathBlock() {
        assertThat(parseMarkdownBlocks("\$\$\n\\frac{a}{b}")).containsExactly(
            MdBlock.MathBlock("\\frac{a}{b}", closed = false),
        )
        assertThat(parseMarkdownBlocks("\\[\nE = mc^2")).containsExactly(
            MdBlock.MathBlock("E = mc^2", closed = false),
        )
        assertThat(parseMarkdownBlocks("\$\$")).containsExactly(MdBlock.MathBlock("", closed = false))
    }

    @Test
    fun degenerateDisplayMathStaysVisible() {
        assertThat(parseMarkdownBlocks("\$\$\$\$")).containsExactly(MdBlock.Paragraph("\$\$\$\$"))
        assertThat(parseMarkdownBlocks("text\n\n\$\$ \$\$")).containsExactly(
            MdBlock.Paragraph("text"),
            MdBlock.Paragraph("\$\$ \$\$"),
        ).inOrder()
    }

    @Test
    fun streamingPreviewMatchesFinalParseForClosedAndGrowingConstructs() {
        val prefix = "Intro\n\nFirst paragraph"
        val grown = "Intro\n\nFirst paragraph grows"
        val before = parseMarkdownBlocks(prefix)
        val after = parseMarkdownBlocks(grown)
        assertThat(before[0]).isEqualTo(after[0])
        assertThat(before[1]).isNotEqualTo(after[1])

        val closed = "## Title\n\n- a\n- b\n\n> quote\n\n\$\$x^2\$\$\n\n```kotlin\nval x = 1\n```"
        assertThat(streamPreviewBlocks(closed)).isEqualTo(parseMarkdownBlocks(closed))

        val unterminatedFence = "Intro\n\n```kotlin\nval x = 1\n\n**still code** \$\$x\$\$"
        val previewFence = streamPreviewBlocks(unterminatedFence)
        assertThat(previewFence).isEqualTo(parseMarkdownBlocks(unterminatedFence))
        assertThat(previewFence).hasSize(2)
        val code = previewFence[1] as MdBlock.CodeBlock
        assertThat(code.closed).isFalse()
        assertThat(code.code).contains("**still code** \$\$x\$\$")

        val unterminatedMath = "Answer:\n\n\$\$\n\\frac{1}{2}"
        val previewMath = streamPreviewBlocks(unterminatedMath)
        assertThat(previewMath).isEqualTo(parseMarkdownBlocks(unterminatedMath))
        assertThat(previewMath[0]).isEqualTo(MdBlock.Paragraph("Answer:"))
        assertThat(previewMath[1]).isEqualTo(MdBlock.MathBlock("\\frac{1}{2}", closed = false))
    }

    @Test(timeout = 10_000)
    fun hugeMarkdownParsesAndTokenizes() {
        val unit = "The **quick** brown fox jumps over the lazy dog and \$x^2 + y^2 = z^2\$. "
        val md = buildString {
            repeat(2_600) {
                append(unit)
                if (it % 10 == 9) append("\n\n") else append('\n')
            }
        }
        assertThat(md.length).isAtLeast(180_000)
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks.size).isAtLeast(190)
        assertThat(blocks.first()).isInstanceOf(MdBlock.Paragraph::class.java)
        val tokens = parseInline((blocks.first() as MdBlock.Paragraph).text)
        assertThat(tokens).isNotEmpty()
    }

    @Test(timeout = 10_000)
    fun pathologicalDelimiterRunsStayFast() {
        val nasty = buildString {
            append("*".repeat(20_000))
            append(' ')
            append("_".repeat(20_000))
            append(' ')
            append("`".repeat(20_000))
            append(' ')
            append("[".repeat(20_000))
            append("x]")
            append(' ')
            append("~~".repeat(10_000))
        }
        assertThat(parseInline(nasty)).isNotEmpty()
        assertThat(parseMarkdownBlocks(nasty)).isNotEmpty()
        val deepQuote = "> ".repeat(2_000) + "deep"
        assertThat(parseMarkdownBlocks(deepQuote)).isNotEmpty()
    }
}
