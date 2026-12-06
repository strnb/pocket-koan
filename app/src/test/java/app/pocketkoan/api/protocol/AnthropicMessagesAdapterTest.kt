package app.pocketkoan.api.protocol

import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.StreamEvent
import app.pocketkoan.api.WireFunction
import app.pocketkoan.api.WireMessage
import app.pocketkoan.api.WireTool
import app.pocketkoan.api.WireToolCall
import app.pocketkoan.api.WireToolSpec
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test

class AnthropicMessagesAdapterTest {

    private val adapter = AnthropicMessagesAdapter()

    private fun body(
        messages: List<WireMessage>,
        tools: List<WireTool> = emptyList(),
    ): JsonObject {
        val request = ChatRequest(model = "claude-test", messages = messages, tools = tools)
        return ApiJson.parseToJsonElement(adapter.body(request)).jsonObject
    }

    @Test
    fun urlAndHeadersUseTheMessagesEndpoint() {
        assertThat(adapter.url("https://api.anthropic.com/v1", "claude-test"))
            .isEqualTo("https://api.anthropic.com/v1/messages")
        assertThat(adapter.headers())
            .containsExactly("anthropic-version", "2023-06-01")
    }

    @Test
    fun systemMessagesAreJoinedAndUserStaysAMessage() {
        val json = body(
            listOf(
                WireMessage(role = "system", content = "One"),
                WireMessage(role = "system", content = "Two"),
                WireMessage(role = "user", content = "Hello"),
            ),
        )

        assertThat(json["system"]!!.jsonPrimitive.content).isEqualTo("One\n\nTwo")
        val messages = json["messages"]!!.jsonArray
        assertThat(messages).hasSize(1)
        assertThat(messages[0].jsonObject["role"]!!.jsonPrimitive.content).isEqualTo("user")
        assertThat(messages[0].jsonObject["content"]!!.jsonPrimitive.content).isEqualTo("Hello")
    }

    @Test
    fun imageDataUrlBecomesAnImageBlock() {
        val json = body(
            listOf(
                WireMessage(
                    role = "user",
                    content = "What is this?",
                    images = listOf("data:image/png;base64,QUJD", "not-a-data-url"),
                ),
            ),
        )

        val content = json["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertThat(content).hasSize(2)
        val image = content[1].jsonObject
        assertThat(image["type"]!!.jsonPrimitive.content).isEqualTo("image")
        val source = image["source"]!!.jsonObject
        assertThat(source["type"]!!.jsonPrimitive.content).isEqualTo("base64")
        assertThat(source["media_type"]!!.jsonPrimitive.content).isEqualTo("image/png")
        assertThat(source["data"]!!.jsonPrimitive.content).isEqualTo("QUJD")
    }

    @Test
    fun assistantToolCallBecomesAToolUseBlock() {
        val json = body(
            listOf(
                WireMessage(role = "user", content = "Read a"),
                WireMessage(
                    role = "assistant",
                    toolCalls = listOf(
                        WireToolCall(
                            id = "c1",
                            function = WireFunction("read_file", "{\"path\":\"a\"}"),
                        ),
                    ),
                ),
            ),
        )

        val blocks = json["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        val toolUse = blocks.single { it.jsonObject["type"]!!.jsonPrimitive.content == "tool_use" }
        assertThat(toolUse.jsonObject["id"]!!.jsonPrimitive.content).isEqualTo("c1")
        assertThat(toolUse.jsonObject["name"]!!.jsonPrimitive.content).isEqualTo("read_file")
        assertThat(toolUse.jsonObject["input"]!!.jsonObject["path"]!!.jsonPrimitive.content)
            .isEqualTo("a")
    }

    @Test
    fun consecutiveToolMessagesMergeIntoOneUserMessage() {
        val json = body(
            listOf(
                WireMessage(
                    role = "assistant",
                    toolCalls = listOf(
                        WireToolCall("c1", function = WireFunction("first", "{}")),
                        WireToolCall("c2", function = WireFunction("second", "{}")),
                    ),
                ),
                WireMessage(role = "tool", content = "one", toolCallId = "c1"),
                WireMessage(role = "tool", content = "two", toolCallId = "c2"),
            ),
        )

        val messages = json["messages"]!!.jsonArray
        assertThat(messages).hasSize(2)
        val user = messages[1].jsonObject
        assertThat(user["role"]!!.jsonPrimitive.content).isEqualTo("user")
        val results = user["content"]!!.jsonArray.map { it.jsonObject }
        assertThat(results.map { it["tool_use_id"]!!.jsonPrimitive.content })
            .containsExactly("c1", "c2")
            .inOrder()
        assertThat(results.map { it["content"]!!.jsonPrimitive.content })
            .containsExactly("one", "two")
            .inOrder()
    }

    @Test
    fun consecutiveUserMessagesMergeIntoOneMessage() {
        val json = body(
            listOf(
                WireMessage(role = "user", content = "one"),
                WireMessage(role = "user", content = "two"),
            ),
        )

        val messages = json["messages"]!!.jsonArray
        assertThat(messages).hasSize(1)
        val texts = messages[0].jsonObject["content"]!!.jsonArray
            .map { it.jsonObject["text"]!!.jsonPrimitive.content }
        assertThat(texts).containsExactly("one", "two").inOrder()
    }

    @Test
    fun toolsUseTheAnthropicShape() {
        val parameters = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put("path", buildJsonObject { put("type", "string") })
                },
            )
        }
        val json = body(
            messages = listOf(WireMessage(role = "user", content = "hi")),
            tools = listOf(
                WireTool(function = WireToolSpec("read_file", "Read a file", parameters)),
            ),
        )

        val tools = json["tools"]!!.jsonArray
        assertThat(tools).hasSize(1)
        val spec = tools[0].jsonObject
        assertThat(spec["name"]!!.jsonPrimitive.content).isEqualTo("read_file")
        assertThat(spec["description"]!!.jsonPrimitive.content).isEqualTo("Read a file")
        assertThat(spec["input_schema"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            .isEqualTo("object")
        assertThat(spec.containsKey("function")).isFalse()
        assertThat(spec.containsKey("type")).isFalse()
    }

    @Test
    fun toolUseBlockStartEmitsAToolCallDelta() {
        val payload = """
            {"type":"content_block_start","index":1,
             "content_block":{"type":"tool_use","id":"toolu_1","name":"read_file"}}
        """.trimIndent()

        val events = adapter.parse(payload)

        assertThat(events).hasSize(1)
        val delta = events[0] as StreamEvent.ToolCallDelta
        assertThat(delta.index).isEqualTo(1)
        assertThat(delta.id).isEqualTo("toolu_1")
        assertThat(delta.name).isEqualTo("read_file")
        assertThat(delta.arguments).isNull()
    }

    @Test
    fun textAndInputJsonDeltasAreMapped() {
        val textPayload = """
            {"type":"content_block_delta","index":0,
             "delta":{"type":"text_delta","text":"Hel"}}
        """.trimIndent()
        val jsonPayload = """
            {"type":"content_block_delta","index":1,
             "delta":{"type":"input_json_delta","partial_json":"{\"pa"}}
        """.trimIndent()

        assertThat(adapter.parse(textPayload)).containsExactly(StreamEvent.TextDelta("Hel"))
        val delta = adapter.parse(jsonPayload).single() as StreamEvent.ToolCallDelta
        assertThat(delta.index).isEqualTo(1)
        assertThat(delta.arguments).isEqualTo("{\"pa")
    }

    @Test
    fun messageDeltaCarriesAccumulatedTokenCounts() {
        val start = """
            {"type":"message_start",
             "message":{"usage":{"input_tokens":12,"output_tokens":1}}}
        """.trimIndent()
        val delta = """
            {"type":"message_delta",
             "delta":{"stop_reason":"end_turn"},
             "usage":{"output_tokens":34}}
        """.trimIndent()

        assertThat(adapter.parse(start)).isEmpty()
        assertThat(adapter.parse(delta))
            .containsExactly(StreamEvent.Completed(12, 34, "end_turn"))
    }

    @Test
    fun doneJunkAndPingProduceNoEvents() {
        assertThat(adapter.parse("[DONE]")).isEmpty()
        assertThat(adapter.parse("")).isEmpty()
        assertThat(adapter.parse("not json")).isEmpty()
        assertThat(adapter.parse("""{"type":"ping"}""")).isEmpty()
    }

    @Test
    fun errorEventBecomesANonRetryableFailure() {
        val payload = """
            {"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}
        """.trimIndent()

        val failed = adapter.parse(payload).single() as StreamEvent.Failed
        assertThat(failed.error.statusCode).isEqualTo(500)
        assertThat(failed.error.serverDetail).isEqualTo("Overloaded")
        assertThat(failed.retryable).isFalse()
    }
}
