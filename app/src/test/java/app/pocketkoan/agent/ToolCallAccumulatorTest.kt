package app.pocketkoan.agent

import app.pocketkoan.api.StreamEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolCallAccumulatorTest {

    @Test
    fun mergesFragmentedArgumentsByIndex() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(StreamEvent.ToolCallDelta(0, "call_1", "read_file", "{\"pa"))
        accumulator.add(StreamEvent.ToolCallDelta(0, null, null, "th\":\"a.md\"}"))

        val calls = accumulator.build()
        assertThat(calls).hasSize(1)
        assertThat(calls[0].id).isEqualTo("call_1")
        assertThat(calls[0].function.name).isEqualTo("read_file")
        assertThat(calls[0].function.arguments).isEqualTo("{\"path\":\"a.md\"}")
    }

    @Test
    fun keepsParallelCallsInOrder() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(StreamEvent.ToolCallDelta(1, "call_b", "write_file", "{\"path\":\"b\"}"))
        accumulator.add(StreamEvent.ToolCallDelta(0, "call_a", "list_files", "{}"))

        val calls = accumulator.build()
        assertThat(calls.map { it.id }).containsExactly("call_a", "call_b").inOrder()
    }

    @Test
    fun ignoresIncompleteCallWithoutNameAndFallsBackToEmptyObject() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(StreamEvent.ToolCallDelta(0, null, null, "{\"partial\":"))

        assertThat(accumulator.build()).isEmpty()
    }

    @Test
    fun fillsMissingIdAndArguments() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(StreamEvent.ToolCallDelta(0, null, "list_files", null))

        val calls = accumulator.build()
        assertThat(calls).hasSize(1)
        assertThat(calls[0].id).isEqualTo("call_0")
        assertThat(calls[0].function.arguments).isEqualTo("{}")
    }
}
