package app.pocketkoan.agent

import app.pocketkoan.api.WireFunction
import app.pocketkoan.api.WireMessage
import app.pocketkoan.api.WireToolCall
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolPairRepairTest {

    private fun call(id: String, name: String = "read_file") = WireToolCall(
        id = id,
        function = WireFunction(name = name, arguments = "{}"),
    )

    @Test
    fun keepsAnIntactPairUntouched() {
        val messages = listOf(
            WireMessage(role = "user", content = "hi"),
            WireMessage(role = "assistant", content = "reading", toolCalls = listOf(call("c1"))),
            WireMessage(role = "tool", content = "file body", toolCallId = "c1"),
        )

        assertThat(ToolPairRepair.repair(messages)).isEqualTo(messages)
    }

    @Test
    fun fillsInAnInterruptedToolCall() {
        val messages = listOf(
            WireMessage(role = "assistant", content = null, toolCalls = listOf(call("c1"))),
        )

        val repaired = ToolPairRepair.repair(messages)

        assertThat(repaired).hasSize(2)
        assertThat(repaired[1].role).isEqualTo("tool")
        assertThat(repaired[1].toolCallId).isEqualTo("c1")
        assertThat(repaired[1].content).contains("stopped before this tool finished")
    }

    @Test
    fun fillsOnlyTheMissingCallsOfAParallelTurn() {
        val messages = listOf(
            WireMessage(
                role = "assistant",
                content = null,
                toolCalls = listOf(call("c1"), call("c2", "write_file"), call("c3")),
            ),
            WireMessage(role = "tool", content = "ok", toolCallId = "c2"),
        )

        val repaired = ToolPairRepair.repair(messages)

        val toolIds = repaired.filter { it.role == "tool" }.map { it.toolCallId }
        assertThat(toolIds).containsExactly("c1", "c2", "c3").inOrder()
        assertThat(repaired.first { it.toolCallId == "c2" }.content).isEqualTo("ok")
    }

    @Test
    fun dropsAnOrphanToolResult() {
        val messages = listOf(
            WireMessage(role = "user", content = "hi"),
            WireMessage(role = "tool", content = "stray", toolCallId = "c1"),
            WireMessage(role = "assistant", content = "hello"),
        )

        val repaired = ToolPairRepair.repair(messages)

        assertThat(repaired.map { it.role }).containsExactly("user", "assistant").inOrder()
    }

    @Test
    fun repairsOnlyTheBrokenTurnInALongHistory() {
        val messages = listOf(
            WireMessage(role = "user", content = "first"),
            WireMessage(role = "assistant", content = "done", toolCalls = listOf(call("c1"))),
            WireMessage(role = "tool", content = "ok", toolCallId = "c1"),
            WireMessage(role = "assistant", content = "answer"),
            WireMessage(role = "user", content = "second"),
            WireMessage(role = "assistant", content = null, toolCalls = listOf(call("c2"))),
        )

        val repaired = ToolPairRepair.repair(messages)

        assertThat(repaired.map { it.role }).containsExactly(
            "user", "assistant", "tool", "assistant", "user", "assistant", "tool",
        ).inOrder()
    }

    @Test
    fun ignoresMessagesWithoutToolCalls() {
        val messages = listOf(
            WireMessage(role = "user", content = "hi"),
            WireMessage(role = "assistant", content = "hello"),
        )

        assertThat(ToolPairRepair.repair(messages)).isEqualTo(messages)
    }

    @Test
    fun handlesEmptyHistory() {
        assertThat(ToolPairRepair.repair(emptyList())).isEmpty()
    }

    @Test
    fun keepsAnAssistantTurnWithTextAndCalls() {
        val messages = listOf(
            WireMessage(role = "assistant", content = "let me look", toolCalls = listOf(call("c1"))),
        )

        val repaired = ToolPairRepair.repair(messages)

        assertThat(repaired[0].content).isEqualTo("let me look")
        assertThat(repaired[1].toolCallId).isEqualTo("c1")
    }
}
