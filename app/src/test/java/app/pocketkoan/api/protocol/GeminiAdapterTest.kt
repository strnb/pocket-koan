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
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test

class GeminiAdapterTest {

    @Test
    fun buildsStreamUrl() {
        val adapter = GeminiAdapter()
        assertThat(adapter.url(BASE, MODEL))
            .isEqualTo("$BASE/models/$MODEL:streamGenerateContent?alt=sse")
    }

    @Test
    fun movesSystemMessagesToSystemInstruction() {
        val root = bodyJson(
            request(
                listOf(
                    WireMessage(role = "system", content = "Be terse."),
                    WireMessage(role = "system", content = "Use metric."),
                    WireMessage(role = "user", content = "Hello"),
                ),
            ),
        )

        val instruction = root["systemInstruction"]!!.jsonObject
        val text = instruction["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertThat(text).isEqualTo("Be terse.\n\nUse metric.")

        val contents = root["contents"]!!.jsonArray
        assertThat(contents).hasSize(1)
        assertThat(contents[0].jsonObject["role"]!!.jsonPrimitive.content).isEqualTo("user")
    }

    @Test
    fun sendsInlineImageAsInlineData() {
        val root = bodyJson(
            request(
                listOf(
                    WireMessage(
                        role = "user",
                        content = "What is this?",
                        images = listOf("data:image/png;base64,AAAA"),
                    ),
                ),
            ),
        )

        val parts = root["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertThat(parts).hasSize(2)
        val inline = parts[1].jsonObject["inlineData"]!!.jsonObject
        assertThat(inline["mimeType"]!!.jsonPrimitive.content).isEqualTo("image/png")
        assertThat(inline["data"]!!.jsonPrimitive.content).isEqualTo("AAAA")
    }

    @Test
    fun mapsAssistantToolCallToFunctionCallPart() {
        val root = bodyJson(
            request(
                listOf(
                    WireMessage(
                        role = "assistant",
                        content = "Reading.",
                        toolCalls = listOf(
                            WireToolCall(
                                id = "call_0",
                                function = WireFunction(
                                    name = "read_file",
                                    arguments = """{"path":"a.txt"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val message = root["contents"]!!.jsonArray[0].jsonObject
        assertThat(message["role"]!!.jsonPrimitive.content).isEqualTo("model")
        val parts = message["parts"]!!.jsonArray
        assertThat(parts[0].jsonObject["text"]!!.jsonPrimitive.content).isEqualTo("Reading.")
        val functionCall = parts[1].jsonObject["functionCall"]!!.jsonObject
        assertThat(functionCall["name"]!!.jsonPrimitive.content).isEqualTo("read_file")
        assertThat(functionCall["args"]!!.jsonObject["path"]!!.jsonPrimitive.content)
            .isEqualTo("a.txt")
    }

    @Test
    fun toolResultReusesFunctionNameFromMatchingCall() {
        val root = bodyJson(
            request(
                listOf(
                    WireMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            WireToolCall(
                                id = "call_0",
                                function = WireFunction(name = "read_file", arguments = "{}"),
                            ),
                        ),
                    ),
                    WireMessage(role = "tool", content = "file body", toolCallId = "call_0"),
                ),
            ),
        )

        val contents = root["contents"]!!.jsonArray
        assertThat(contents).hasSize(2)
        val response = contents[1].jsonObject["parts"]!!.jsonArray[0]
            .jsonObject["functionResponse"]!!.jsonObject
        assertThat(response["name"]!!.jsonPrimitive.content).isEqualTo("read_file")
        assertThat(response["response"]!!.jsonObject["content"]!!.jsonPrimitive.content)
            .isEqualTo("file body")
    }

    @Test
    fun mergesConsecutiveToolResultsIntoOneUserTurn() {
        val calls = listOf(
            WireToolCall(
                id = "call_0",
                function = WireFunction(name = "read_file", arguments = """{"path":"a.txt"}"""),
            ),
            WireToolCall(
                id = "call_1",
                function = WireFunction(name = "read_file", arguments = """{"path":"b.txt"}"""),
            ),
        )
        val root = bodyJson(
            request(
                listOf(
                    WireMessage(role = "assistant", toolCalls = calls),
                    WireMessage(role = "tool", content = "A", toolCallId = "call_0"),
                    WireMessage(role = "tool", content = "B", toolCallId = "call_1"),
                ),
            ),
        )

        val contents = root["contents"]!!.jsonArray
        assertThat(contents).hasSize(2)
        assertThat(contents[1].jsonObject["role"]!!.jsonPrimitive.content).isEqualTo("user")
        val parts = contents[1].jsonObject["parts"]!!.jsonArray
        assertThat(parts).hasSize(2)
        assertThat(parts[1].jsonObject["functionResponse"]!!.jsonObject["name"]!!.jsonPrimitive.content)
            .isEqualTo("read_file")
    }

    @Test
    fun serializesToolsAsFunctionDeclarationsAndOmitsEmptyList() {
        val tool = WireTool(
            function = WireToolSpec(
                name = "read_file",
                description = "Read a file",
                parameters = buildJsonObject { put("type", "object") },
            ),
        )
        val withTools = bodyJson(
            request(
                listOf(WireMessage(role = "user", content = "Hi")),
                tools = listOf(tool),
            ),
        )
        val declaration = withTools["tools"]!!.jsonArray[0]
            .jsonObject["functionDeclarations"]!!.jsonArray[0].jsonObject
        assertThat(declaration["name"]!!.jsonPrimitive.content).isEqualTo("read_file")
        assertThat(declaration["description"]!!.jsonPrimitive.content).isEqualTo("Read a file")
        assertThat(declaration["parameters"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            .isEqualTo("object")

        val withoutTools = bodyJson(request(listOf(WireMessage(role = "user", content = "Hi"))))
        assertThat(withoutTools.containsKey("tools")).isFalse()
    }

    @Test
    fun mapsReasoningEffortToThinkingBudget() {
        fun budget(effort: String?): Int? {
            val config = bodyJson(
                request(
                    listOf(WireMessage(role = "user", content = "Hi")),
                    reasoningEffort = effort,
                ),
            )["generationConfig"]!!.jsonObject
            return config["thinkingConfig"]?.jsonObject
                ?.get("thinkingBudget")?.jsonPrimitive?.intOrNull
        }

        assertThat(budget("low")).isEqualTo(1024)
        assertThat(budget("max")).isEqualTo(24576)
        assertThat(budget(null)).isNull()

        val defaultRoot = bodyJson(request(listOf(WireMessage(role = "user", content = "Hi"))))
        val config = defaultRoot["generationConfig"]!!.jsonObject
        assertThat(config["maxOutputTokens"]!!.jsonPrimitive.int).isEqualTo(8192)
    }

    @Test
    fun parsesTextAndFunctionCallParts() {
        val events = GeminiAdapter().parse(
            """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"text": "Hi"},
                      {"functionCall": {"name": "read_file", "args": {"path": "a.txt"}}},
                      {"functionCall": {"name": "write_file", "args": {"path": "b.txt"}}}
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        assertThat(events).hasSize(3)
        assertThat(events[0]).isEqualTo(StreamEvent.TextDelta("Hi"))
        val first = events[1] as StreamEvent.ToolCallDelta
        val second = events[2] as StreamEvent.ToolCallDelta
        assertThat(first.index).isEqualTo(0)
        // Ids are unique per call, not a per-request counter: two steps used to reuse
        // call_0 and history paired the older result with the newer function name.
        assertThat(first.id).isNotEmpty()
        assertThat(first.id).isNotEqualTo(second.id)
        assertThat(first.name).isEqualTo("read_file")
        assertThat(first.arguments).isEqualTo("""{"path":"a.txt"}""")
        assertThat(second.index).isEqualTo(1)
        assertThat(second.id).isNotEmpty()
    }

    @Test
    fun emitsCompletedWithAccumulatedUsage() {
        val adapter = GeminiAdapter()
        val first = adapter.parse(
            """
            {
              "candidates": [{"content": {"parts": [{"text": "done"}]}}],
              "usageMetadata": {"promptTokenCount": 12, "candidatesTokenCount": 34}
            }
            """.trimIndent(),
        )
        assertThat(first).containsExactly(StreamEvent.TextDelta("done"))

        val second = adapter.parse("""{"candidates":[{"finishReason":"STOP"}]}""")
        assertThat(second).containsExactly(StreamEvent.Completed(12, 34, "STOP"))
    }

    @Test
    fun ignoresJunkAndReportsBlockedPrompt() {
        assertThat(GeminiAdapter().parse("")).isEmpty()
        assertThat(GeminiAdapter().parse("   ")).isEmpty()
        assertThat(GeminiAdapter().parse("not json")).isEmpty()
        assertThat(GeminiAdapter().parse("[1,2,3]")).isEmpty()
        assertThat(GeminiAdapter().parse("{}")).isEmpty()

        val events = GeminiAdapter().parse("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
        assertThat(events).hasSize(1)
        val failed = events[0] as StreamEvent.Failed
        assertThat(failed.retryable).isFalse()
        assertThat(failed.error.statusCode).isEqualTo(400)
        assertThat(failed.error.serverDetail).isEqualTo("blocked: SAFETY")
    }

    @Test
    fun mapsGatewayErrorObjectToFailed() {
        val server = GeminiAdapter().parse("""{"error":{"code":503,"message":"overloaded"}}""")
        val serverFailed = server.single() as StreamEvent.Failed
        assertThat(serverFailed.retryable).isTrue()
        assertThat(serverFailed.error.statusCode).isEqualTo(503)
        assertThat(serverFailed.error.serverDetail).isEqualTo("overloaded")

        val client = GeminiAdapter().parse("""{"error":{"code":400,"message":"bad request"}}""")
        assertThat((client.single() as StreamEvent.Failed).retryable).isFalse()
    }

    private fun request(
        messages: List<WireMessage>,
        tools: List<WireTool> = emptyList(),
        reasoningEffort: String? = null,
        maxTokens: Int? = null,
    ): ChatRequest = ChatRequest(
        model = MODEL,
        messages = messages,
        tools = tools,
        reasoningEffort = reasoningEffort,
        maxTokens = maxTokens,
    )

    private fun bodyJson(request: ChatRequest): JsonObject =
        ApiJson.parseToJsonElement(GeminiAdapter().body(request)).jsonObject

    private companion object {
        const val BASE = "https://opencode.ai/inference/go/google/v1beta"
        const val MODEL = "gemini-4-argon"
    }
}
