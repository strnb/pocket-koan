package app.pocketkoan.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownTableSplitTest {

    @Test
    fun splitsTableWithLeadingPipes() {
        val md = "| a | b |\n|---|---|\n| 1 | 2 |"
        val segments = splitTableSegments(md)
        assertThat(segments).hasSize(1)
        val table = segments.single() as MarkdownSegment.Table
        assertThat(table.text).isEqualTo(md)
        assertThat(table.columns).isEqualTo(2)
    }

    @Test
    fun splitsTableWithoutLeadingPipes() {
        val md = "a | b\n--- | ---\n1 | 2"
        val segments = splitTableSegments(md)
        assertThat(segments).hasSize(1)
        assertThat((segments.single() as MarkdownSegment.Table).text).isEqualTo(md)
        assertThat((segments.single() as MarkdownSegment.Table).columns).isEqualTo(2)
    }

    @Test
    fun splitsTableWithAlignmentColons() {
        val md = "| a | b | c |\n|:---|:---:|---:|\n| 1 | 2 | 3 |"
        val table = splitTableSegments(md).single() as MarkdownSegment.Table
        assertThat(table.columns).isEqualTo(3)
    }

    @Test
    fun splitsIndentedTable() {
        val md = "  | a | b |\n  |---|---|\n  | 1 | 2 |"
        val table = splitTableSegments(md).single() as MarkdownSegment.Table
        assertThat(table.text).isEqualTo(md)
        assertThat(table.columns).isEqualTo(2)
    }

    @Test
    fun doesNotSplitTableInsideCodeFence() {
        val md = "```\n| a | b |\n|---|---|\n| 1 | 2 |\n```"
        assertThat(splitTableSegments(md)).containsExactly(MarkdownSegment.Prose(md))
    }

    @Test
    fun keepsProseBeforeAndAfterTable() {
        val md = "До.\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\nПосле."
        val segments = splitTableSegments(md)
        assertThat(segments).hasSize(3)
        assertThat(segments[0]).isEqualTo(MarkdownSegment.Prose("До.\n"))
        assertThat((segments[1] as MarkdownSegment.Table).text)
            .isEqualTo("| a | b |\n|---|---|\n| 1 | 2 |")
        assertThat(segments[2]).isEqualTo(MarkdownSegment.Prose("\nПосле."))
    }

    @Test
    fun countsColumnsFromDelimiterRowNotHeader() {
        val md = "| a |\n|---|---|:---:|\n| 1 | 2 | 3 |"
        val table = splitTableSegments(md).single() as MarkdownSegment.Table
        assertThat(table.columns).isEqualTo(3)
    }

    @Test
    fun ignoresEscapedPipesWhenCountingColumns() {
        val md = "| a \\| b | c |\n|---|---|---|\n| 1 | 2 | 3 |"
        val table = splitTableSegments(md).single() as MarkdownSegment.Table
        assertThat(table.columns).isEqualTo(3)
    }

    @Test
    fun doesNotStartTableWhenAllPipesAreEscaped() {
        val md = "a \\| b\n--- \\| ---"
        assertThat(splitTableSegments(md)).containsExactly(MarkdownSegment.Prose(md))
    }

    @Test
    fun keepsLonePipeLineAsProse() {
        val md = "a | b without a delimiter"
        assertThat(splitTableSegments(md)).containsExactly(MarkdownSegment.Prose(md))
    }
}
