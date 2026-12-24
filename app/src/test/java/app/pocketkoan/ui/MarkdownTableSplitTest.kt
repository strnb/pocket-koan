package app.pocketkoan.ui

import app.pocketkoan.ui.markdown.MdBlock
import app.pocketkoan.ui.markdown.TableCellAlign
import app.pocketkoan.ui.markdown.parseMarkdownBlocks
import app.pocketkoan.ui.markdown.tableToMarkdown
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownTableSplitTest {

    private fun table(md: String): MdBlock.Table {
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).hasSize(1)
        return blocks.single() as MdBlock.Table
    }

    @Test
    fun splitsTableWithLeadingPipes() {
        val t = table("| a | b |\n|---|---|\n| 1 | 2 |")
        assertThat(t.header).containsExactly("a", "b").inOrder()
        assertThat(t.alignments).containsExactly(TableCellAlign.DEFAULT, TableCellAlign.DEFAULT).inOrder()
        assertThat(t.rows).containsExactly(listOf("1", "2"))
    }

    @Test
    fun splitsTableWithoutLeadingPipes() {
        val t = table("a | b\n--- | ---\n1 | 2")
        assertThat(t.header).containsExactly("a", "b").inOrder()
        assertThat(t.rows).containsExactly(listOf("1", "2"))
    }

    @Test
    fun splitsTableWithAlignmentColons() {
        val t = table("| a | b | c | d |\n|:---|:---:|---:|----|\n| 1 | 2 | 3 | 4 |")
        assertThat(t.alignments).containsExactly(
            TableCellAlign.LEFT,
            TableCellAlign.CENTER,
            TableCellAlign.RIGHT,
            TableCellAlign.DEFAULT,
        ).inOrder()
        assertThat(t.rows.single()).containsExactly("1", "2", "3", "4").inOrder()
    }

    @Test
    fun splitsIndentedTable() {
        val t = table("  | a | b |\n  |---|---|\n  | 1 | 2 |")
        assertThat(t.header).containsExactly("a", "b").inOrder()
        assertThat(t.rows.single()).containsExactly("1", "2").inOrder()
    }

    @Test
    fun doesNotStartTableInsideCodeFence() {
        val md = "```\n| a | b |\n|---|---|\n| 1 | 2 |\n```"
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).hasSize(1)
        val code = blocks.single() as MdBlock.CodeBlock
        assertThat(code.code).contains("| a | b |")
        assertThat(code.code).contains("|---|---|")
    }

    @Test
    fun keepsProseBeforeAndAfterTable() {
        val md = "Before.\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\nAfter."
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).hasSize(3)
        assertThat(blocks[0]).isEqualTo(MdBlock.Paragraph("Before."))
        assertThat(blocks[1]).isInstanceOf(MdBlock.Table::class.java)
        assertThat(blocks[2]).isEqualTo(MdBlock.Paragraph("After."))
    }

    @Test
    fun countsColumnsFromDelimiterRowAndPadsHeader() {
        val t = table("| a |\n|---|---|:---:|\n| 1 | 2 | 3 |")
        assertThat(t.header).containsExactly("a", "", "").inOrder()
        assertThat(t.alignments).hasSize(3)
        assertThat(t.rows.single()).containsExactly("1", "2", "3").inOrder()
    }

    @Test
    fun escapedPipesStayInsideTheirCell() {
        val md = "| a \\| b | c |\n|---|---|---|\n| 1 | 2 | 3 |"
        val t = table(md)
        assertThat(t.alignments).hasSize(3)
        assertThat(t.header).containsExactly("a | b", "c", "").inOrder()
        assertThat(t.rows.single()).containsExactly("1", "2", "3").inOrder()
    }

    @Test
    fun pipesInsideInlineCodeDoNotSplitCells() {
        val md = "| expr | note |\n|---|---|\n| `a | b` | ok |"
        val t = table(md)
        assertThat(t.header).containsExactly("expr", "note").inOrder()
        assertThat(t.rows.single()).containsExactly("`a | b`", "ok").inOrder()
    }

    @Test
    fun pipesInsideInlineMathDoNotSplitCells() {
        val md = "| formula | note |\n|---|---|\n| \$\\ln|y| = x^2 + C\$ | ok |"
        val t = table(md)
        assertThat(t.header).containsExactly("formula", "note").inOrder()
        assertThat(t.rows.single()).containsExactly("\$\\ln|y| = x^2 + C\$", "ok").inOrder()
    }

    @Test
    fun pipesInsideDoubleDollarMathDoNotSplitCells() {
        val md = "| formula | note |\n|---|---|\n| \$\$|x| + |y|\$\$ | ok |"
        val t = table(md)
        assertThat(t.rows.single()).containsExactly("\$\$|x| + |y|\$\$", "ok").inOrder()
    }

    @Test
    fun raggedRowsArePaddedAndExtraCellsAreDropped() {
        val md = "| a | b | c |\n|---|---|---|\n| 1 | 2 |\n| x | y | z | extra |\n|  |  |  |"
        val t = table(md)
        assertThat(t.header).containsExactly("a", "b", "c").inOrder()
        assertThat(t.rows).hasSize(3)
        assertThat(t.rows[0]).containsExactly("1", "2", "").inOrder()
        assertThat(t.rows[1]).containsExactly("x", "y", "z").inOrder()
        assertThat(t.rows[2]).containsExactly("", "", "").inOrder()
    }

    @Test
    fun escapedPipesOnlyDoNotStartATable() {
        val md = "a \\| b\n--- \\| ---"
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).containsExactly(MdBlock.Paragraph(md))
    }

    @Test
    fun lonePipeLineWithoutDelimiterIsProse() {
        val md = "a | b without a delimiter"
        assertThat(parseMarkdownBlocks(md)).containsExactly(MdBlock.Paragraph(md))
    }

    @Test
    fun tableStopsBeforeANewBlock() {
        val md = "| a | b |\n|---|---|\n| 1 | 2 |\n# Next"
        val blocks = parseMarkdownBlocks(md)
        assertThat(blocks).hasSize(2)
        assertThat((blocks[0] as MdBlock.Table).rows).containsExactly(listOf("1", "2"))
        assertThat(blocks[1]).isEqualTo(MdBlock.Heading(1, "Next"))
    }

    @Test
    fun tableCopyRebuildsValidMarkdown() {
        val md = "| a \\| b | note |\n|:---:|---:|\n| `x | y` | \$\$|z|\$\$ |"
        val t = table(md)
        val copy = tableToMarkdown(t)
        assertThat(copy).isEqualTo(
            "| a \\| b | note |\n| :---: | ---: |\n| `x | y` | \$\$|z|\$\$ |",
        )
        val reparsed = parseMarkdownBlocks(copy).single() as MdBlock.Table
        assertThat(reparsed.header).isEqualTo(t.header)
        assertThat(reparsed.alignments).isEqualTo(t.alignments)
        assertThat(reparsed.rows).isEqualTo(t.rows)
    }
}
