package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LineDiffTest {

    private fun kinds(diff: List<DiffLine>) = diff.map { it.kind }

    @Test
    fun identicalTextIsAllSame() {
        val diff = LineDiff.diff("a\nb\nc", "a\nb\nc")
        assertThat(kinds(diff)).containsExactly(
            DiffLine.Kind.SAME,
            DiffLine.Kind.SAME,
            DiffLine.Kind.SAME,
        )
    }

    @Test
    fun oneChangedLineShowsOneRemovedAndOneAdded() {
        val diff = LineDiff.diff("alpha\nold\nomega", "alpha\nnew\nomega")
        assertThat(diff).containsExactly(
            DiffLine(DiffLine.Kind.SAME, "alpha"),
            DiffLine(DiffLine.Kind.REMOVED, "old"),
            DiffLine(DiffLine.Kind.ADDED, "new"),
            DiffLine(DiffLine.Kind.SAME, "omega"),
        )
    }

    @Test
    fun anAddedLineIsOnlyAdded() {
        val diff = LineDiff.diff("a\nb", "a\nextra\nb")
        assertThat(diff).containsAtLeast(
            DiffLine(DiffLine.Kind.SAME, "a"),
            DiffLine(DiffLine.Kind.ADDED, "extra"),
            DiffLine(DiffLine.Kind.SAME, "b"),
        )
        assertThat(kinds(diff)).doesNotContain(DiffLine.Kind.REMOVED)
    }

    @Test
    fun aDeletedLineIsOnlyRemoved() {
        val diff = LineDiff.diff("a\ngone\nb", "a\nb")
        assertThat(diff).contains(DiffLine(DiffLine.Kind.REMOVED, "gone"))
        assertThat(kinds(diff)).doesNotContain(DiffLine.Kind.ADDED)
    }

    @Test
    fun emptyBeforeIsAllAdded() {
        val diff = LineDiff.diff("", "one\ntwo")
        assertThat(diff.count { it.kind == DiffLine.Kind.ADDED }).isEqualTo(2)
    }

    @Test
    fun emptyAfterIsAllRemoved() {
        val diff = LineDiff.diff("one\ntwo", "")
        assertThat(diff.count { it.kind == DiffLine.Kind.REMOVED }).isEqualTo(2)
    }

    @Test
    fun cyrillicIsComparedByTextNotBytes() {
        val diff = LineDiff.diff("Проект\nстарый\nконец", "Проект\nновый\nконец")
        assertThat(diff).contains(DiffLine(DiffLine.Kind.REMOVED, "старый"))
        assertThat(diff).contains(DiffLine(DiffLine.Kind.ADDED, "новый"))
    }

    @Test
    fun windowsLineEndingsCompareEqualToUnix() {
        val diff = LineDiff.diff("a\r\nb", "a\nb")
        assertThat(diff).containsExactly(
            DiffLine(DiffLine.Kind.SAME, "a"),
            DiffLine(DiffLine.Kind.SAME, "b"),
        )
    }

    @Test
    fun aHugeMiddleIsReportedAsABlockInsteadOfAligned() {
        val before = (1..2_000).joinToString("\n") { "old line $it" }
        val after = (1..2_000).joinToString("\n") { "new line $it" }
        val diff = LineDiff.diff(before, after)

        assertThat(diff.first().kind).isEqualTo(DiffLine.Kind.NOTE)
        assertThat(diff.first().text).contains("too large to align")
    }

    @Test
    fun theOutputIsBounded() {
        val before = (1..3_000).joinToString("\n") { "a$it" }
        val after = (1..3_000).joinToString("\n") { "b$it" }
        val diff = LineDiff.diff(before, after)
        assertThat(diff.size).isAtMost(LineDiff.MAX_OUTPUT_LINES + 1)
        assertThat(diff.last().kind).isEqualTo(DiffLine.Kind.NOTE)
    }

    @Test
    fun aOneLineEditInALongFileStaysSmall() {
        val lines = (1..5_000).map { "line $it" }.toMutableList()
        val before = lines.joinToString("\n")
        lines[2_500] = "line 2501 changed"
        val after = lines.joinToString("\n")

        val diff = LineDiff.diff(before, after)
        // The common prefix and suffix are trimmed and collapsed, so only the edit and its
        // immediate context remain: one note, three lines, the change, three lines, a note.
        assertThat(diff.size).isAtMost(12)
    }
}
