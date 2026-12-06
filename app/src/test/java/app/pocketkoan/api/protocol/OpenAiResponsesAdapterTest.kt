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

class OpenAiResponsesAdapterTest {

    private fun request(
        messages: List<WireMessage> = emptyList(),
        tools: List<WireTool> = emptyList(),
        reasoningEffort: String? = null,
        maxTokens: Int? = null,
    ): JsonObject = ApiJson.parseToJsonElement(
        OpenAiResponsesAdapter().body(
            ChatRequest(
                model = "gpt-5",
                messages = messages,
                tools = tools,
                reasoningEffort = reasoningEffort,
                maxTokens = maxTokens,
            ),
        ),
    ).jsonObject

    @Test
    fun urlAppendsResponsesPath() {
        val url = OpenAiResponsesAdapter().url("https://api.example.com/v1", "gpt-5")

        assertThat(url).isEqualTo("https://api.example.com/v1/responses")
    }

    @Test
    fun systemMessagesBecomeInstructionsAndLeaveInputAlone() {
        val root = request(
            listOf(
                WireMessage(role = "system", content = "Be brief."),
                WireMessage(role = "system", content = "Answer in English."),
                WireMessage(role = "user", content = "Hi"),
            ),
        )

        assertThat(root["instructions"]?.jsonPrimitive?.content)
            .isEqualTo("Be brief.\n\nAnswer in English.")
        val input = root["input"]!!.jsonArray
        assertThat(input).hasSize(1)
        assertThat(input[0].jsonObject["role"]?.jsonPrimitive?.content).isEqualTo("user")
    }

    @Test
    fun userImageBecomesInputImageWithDataUrl() {
        val dataUrl = "data:image/png;base64,AAAA"
        val root = request(
            listOf(
                WireMessage(role = "user", content = "What is this?", images = listOf(dataUrl)),
            ),
        )

        val content = root["input"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertThat(content.map { it.jsonObject["type"]?.jsonPrimitive?.content })
            .containsExactly("input_text", "input_image")
            .inOrder()
        assertThat(content[1].jsonObject["image_url"]?.jsonPrimitive?.content)
            .isEqualTo(dataUrl)
    }

    @Test
    fun assistantTextAndToolCallBecomeSeparateInputItems() {
        val root = request(
            listOf(
                WireMessage(
                    role = "assistant",
                    content = "Reading the file.",
                    toolCalls = listOf(
                        WireToolCall(
                            id = "call_1",
                            function = WireFunction(
                                name = "read_file",
                                arguments = "{\"path\":\"a.txt\"}",
                            ),
                        ),
                    ),
                ),
            ),
        )

        val input = root["input"]!!.jsonArray
        assertThat(input).hasSize(2)

        val text = input[0].jsonObject
        assertThat(text["role"]?.jsonPrimitive?.content).isEqualTo("assistant")
        val content = text["content"]!!.jsonArray[0].jsonObject
        assertThat(content["type"]?.jsonPrimitive?.content).isEqualTo("output_text")
        assertThat(content["text"]?.jsonPrimitive?.content).isEqualTo("Reading the file.")

        val call = input[1].jsonObject
        assertThat(call["type"]?.jsonPrimitive?.content).isEqualTo("function_call")
        assertThat(call["call_id"]?.jsonPrimitive?.content).isEqualTo("call_1")
        assertThat(call["name"]?.jsonPrimitive?.content).isEqualTo("read_file")
        assertThat(call["arguments"]?.jsonPrimitive?.content).isEqualTo("{\"path\":\"a.txt\"}")
    }

    @Test
    fun toolResultBecomesFunctionCallOutput() {
        val root = request(
            listOf(
                WireMessage(role = "tool", content = "file body", toolCallId = "call_1"),
            ),
        )

        val item = root["input"]!!.jsonArray[0].jsonObject
        assertThat(item["type"]?.jsonPrimitive?.content).isEqualTo("function_call_output")
        assertThat(item["call_id"]?.jsonPrimitive?.content).isEqualTo("call_1")
        assertThat(item["output"]?.jsonPrimitive?.content).isEqualTo("file body")
    }

    @Test
    fun toolsAreFlatFunctionObjects() {
        val parameters = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "path",
                        buildJsonObject { put("type", "string") },
                    )
                },
            )
        }
        val root = request(
            tools = listOf(
                WireTool(
                    function = WireToolSpec(
                        name = "read_file",
                        description = "Reads a file",
                        parameters = parameters,
                    ),
                ),
            ),
        )

        val tool = root["tools"]!!.jsonArray[0].jsonObject
        assertThat(tool["type"]?.jsonPrimitive?.content).isEqualTo("function")
        assertThat(tool["name"]?.jsonPrimitive?.content).isEqualTo("read_file")
        assertThat(tool["description"]?.jsonPrimitive?.content).isEqualTo("Reads a file")
        assertThat(tool["parameters"]).isEqualTo(parameters)
        assertThat(tool.containsKey("function")).isFalse()
    }

    @Test
    fun reasoningEffortIsSentOnlyWhenSet() {
        val withEffort = request(reasoningEffort = "high")
        assertThat(withEffort["reasoning"]?.jsonObject?.get("effort")?.jsonPrimitive?.content)
            .isEqualTo("high")

        val without = request()
        assertThat(without.containsKey("reasoning")).isFalse()
    }

    @Test
    fun maxTokensBecomesMaxOutputTokens() {
        val root = request(maxTokens = 256)

        assertThat(root["max_output_tokens"]?.jsonPrimitive?.content).isEqualTo("256")
    }

    @Test
    fun functionCallItemAddedEmitsToolCallDelta() {
        val events = OpenAiResponsesAdapter().parse(
            """{"type":"response.output_item.added","output_index":2,"item":{"type":"function_call","id":"fc_1","call_id":"call_1","name":"read_file","arguments":""}}""",
        )

        assertThat(events).containsExactly(
            StreamEvent.ToolCallDelta(
                index = 2,
                id = "call_1",
                name = "read_file",
                arguments = null,
            ),
        )
    }

    @Test
    fun outputTextDeltaEmitsTextDelta() {
        val events = OpenAiResponsesAdapter().parse(
            """{"type":"response.output_text.delta","output_index":0,"content_index":0,"delta":"Hello"}""",
        )

        assertThat(events).containsExactly(StreamEvent.TextDelta("Hello"))
    }

    @Test
    fun functionCallArgumentsDeltaKeepsIndexAndCallId() {
        val adapter = OpenAiResponsesAdapter()
        adapter.parse(
            """{"type":"response.output_item.added","output_index":1,"item":{"type":"function_call","id":"fc_1","call_id":"call_1","name":"read_file"}}""",
        )

        val events = adapter.parse(
            """{"type":"response.function_call_arguments.delta","output_index":1,"delta":"a.txt"}""",
        )

        assertThat(events).containsExactly(
            StreamEvent.ToolCallDelta(
                index = 1,
                id = "call_1",
                name = null,
                arguments = "a.txt",
            ),
        )
    }

    @Test
    fun argumentsDoneEmitsOnlyWhenNothingStreamed() {
        val streamed = OpenAiResponsesAdapter()
        streamed.parse(
            """{"type":"response.output_item.added","output_index":0,"item":{"type":"function_call","id":"fc_1","call_id":"call_1","name":"read_file"}}""",
        )
        streamed.parse(
            """{"type":"response.function_call_arguments.delta","output_index":0,"delta":"{}"}""",
        )
        assertThat(
            streamed.parse(
                """{"type":"response.function_call_arguments.done","output_index":0,"arguments":"{}"}""",
            ),
        ).isEmpty()

        val quiet = OpenAiResponsesAdapter()
        quiet.parse(
            """{"type":"response.output_item.added","output_index":0,"item":{"type":"function_call","id":"fc_1","call_id":"call_1","name":"read_file"}}""",
        )
        assertThat(
            quiet.parse(
                """{"type":"response.function_call_arguments.done","output_index":0,"arguments":"{}"}""",
            ),
        ).containsExactly(
            StreamEvent.ToolCallDelta(
                index = 0,
                id = "call_1",
                name = null,
                arguments = "{}",
            ),
        )
    }

    @Test
    fun completedCarriesUsageAndStatus() {
        val events = OpenAiResponsesAdapter().parse(
            """{"type":"response.completed","response":{"status":"completed","usage":{"input_tokens":12,"output_tokens":34}}}""",
        )

        assertThat(events).containsExactly(
            StreamEvent.Completed(
                promptTokens = 12,
                completionTokens = 34,
                finishReason = "completed",
            ),
        )
    }

    @Test
    fun failedResponseBecomesNonRetryableFailure() {
        val events = OpenAiResponsesAdapter().parse(
            """{"type":"response.failed","response":{"status":"failed","error":{"message":"boom"}}}""",
        )

        val failed = events.single() as StreamEvent.Failed
        assertThat(failed.error.statusCode).isEqualTo(500)
        assertThat(failed.error.serverDetail).isEqualTo("boom")
        assertThat(failed.retryable).isFalse()
    }

    @Test
    fun ignoresJunkDoneAndNonTerminalEvents() {
        val adapter = OpenAiResponsesAdapter()

        assertThat(adapter.parse("[DONE]")).isEmpty()
        assertThat(adapter.parse("")).isEmpty()
        assertThat(adapter.parse("not json")).isEmpty()
        assertThat(adapter.parse("""{"type":"response.created","response":{"id":"resp_1"}}"""))
            .isEmpty()
        assertThat(adapter.parse("""{"type":"response.output_item.done"}""")).isEmpty()
    }
}
