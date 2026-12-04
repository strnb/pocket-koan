package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolGroupingTest {

    private fun tool(
        id: String,
        name: String = "run_python",
        status: ToolStatus = ToolStatus.DONE,
    ) = ToolItem(
        id = id,
        name = name,
        status = status,
    )

    @Test
    fun emptyListHasNoGroupsAndZeroTools() {
        val items = emptyList<ToolItem>()

        assertThat(ToolGrouping.group(items)).isEmpty()
        assertThat(ToolGrouping.countLabel(items)).isEqualTo("0 tools")
        assertThat(ToolGrouping.summarize(items)).isEmpty()
    }

    @Test
    fun singleItemIsOneGroupOfOne() {
        val items = listOf(tool("1"))

        assertThat(ToolGrouping.group(items)).isEqualTo(listOf(items))
        assertThat(ToolGrouping.countLabel(items)).isEqualTo("1 tool")
    }

    @Test
    fun threeConsecutiveItemsFormOneGroup() {
        val items = listOf(tool("1"), tool("2"), tool("3"))

        assertThat(ToolGrouping.group(items)).isEqualTo(listOf(items))
        assertThat(ToolGrouping.countLabel(items)).isEqualTo("3 tools")
    }

    @Test
    fun runBelowMinSizeYieldsOneGroupPerItem() {
        val items = listOf(tool("1"), tool("2"))

        assertThat(ToolGrouping.group(items, minSize = 3))
            .isEqualTo(listOf(listOf(items[0]), listOf(items[1])))
    }

    @Test
    fun minSizeIsCoercedToAtLeastOne() {
        val items = listOf(tool("1"), tool("2"))

        assertThat(ToolGrouping.group(items, minSize = 0)).isEqualTo(listOf(items))
        assertThat(ToolGrouping.group(items, minSize = -4)).isEqualTo(listOf(items))
    }

    @Test
    fun summarizeCollapsesRepeats() {
        val items = listOf(
            tool("1", name = "run_python"),
            tool("2", name = "run_python"),
            tool("3", name = "write_file"),
        )

        assertThat(ToolGrouping.summarize(items)).isEqualTo("run_python ×2, write_file")
    }

    @Test
    fun summarizeOrderFollowsFirstAppearance() {
        val items = listOf(
            tool("1", name = "write_file"),
            tool("2", name = "run_python"),
            tool("3", name = "run_python"),
        )

        assertThat(ToolGrouping.summarize(items)).isEqualTo("write_file, run_python ×2")
    }

    @Test
    fun runningWinsOverFailed() {
        val items = listOf(
            tool("1", status = ToolStatus.FAILED),
            tool("2", status = ToolStatus.RUNNING),
        )

        assertThat(ToolGrouping.overallStatus(items)).isEqualTo(ToolStatus.RUNNING)
    }

    @Test
    fun failedWinsOverStoppedAndDone() {
        val items = listOf(
            tool("1", status = ToolStatus.STOPPED),
            tool("2", status = ToolStatus.DONE),
            tool("3", status = ToolStatus.FAILED),
        )

        assertThat(ToolGrouping.overallStatus(items)).isEqualTo(ToolStatus.FAILED)
    }

    @Test
    fun allStoppedIsStopped() {
        val items = listOf(tool("1", status = ToolStatus.STOPPED))

        assertThat(ToolGrouping.overallStatus(items)).isEqualTo(ToolStatus.STOPPED)
    }

    @Test
    fun mixedStoppedAndDoneIsDone() {
        val items = listOf(
            tool("1", status = ToolStatus.STOPPED),
            tool("2", status = ToolStatus.DONE),
        )

        assertThat(ToolGrouping.overallStatus(items)).isEqualTo(ToolStatus.DONE)
    }

    @Test
    fun blankNameBecomesTool() {
        val items = listOf(tool("1", name = "   "))

        assertThat(ToolGrouping.summarize(items)).isEqualTo("tool")
    }

    @Test
    fun repeatedBlankNamesCollapseAsTool() {
        val items = listOf(
            tool("1", name = ""),
            tool("2", name = " \t "),
        )

        assertThat(ToolGrouping.summarize(items)).isEqualTo("tool ×2")
    }

    @Test
    fun groupingKeepsEveryItemExactlyOnceInOrder() {
        val items = listOf(tool("1"), tool("2"), tool("3"), tool("4"))

        val groups = ToolGrouping.group(items)

        assertThat(groups.flatten()).isEqualTo(items)
        assertThat(groups.sumOf { it.size }).isEqualTo(items.size)
    }
}
