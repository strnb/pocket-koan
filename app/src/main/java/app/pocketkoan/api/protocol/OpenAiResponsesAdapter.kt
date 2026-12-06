package app.pocketkoan.api.protocol

import app.pocketkoan.api.ApiException
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.StreamEvent
import app.pocketkoan.api.WireMessage
import app.pocketkoan.api.WireTool
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Adapter for the OpenAI Responses API (`POST {base}/responses`).
 *
 * History is flattened into the Responses `input` item list: system messages become
 * top-level `instructions`, while tool calls and results are standalone
 * `function_call` / `function_call_output` items. Streamed tool calls keep their
 * `output_index`, so parallel calls stay apart in the caller's accumulator.
 *
 * Create one instance per request: call ids are remembered between stream chunks.
 */
class OpenAiResponsesAdapter : ProtocolAdapter {

    private val callIds = mutableMapOf<Int, String>()
    private val streamedArguments = mutableSetOf<Int>()

    override fun url(baseUrl: String, model: String): String = "$baseUrl/responses"

    override fun body(request: ChatRequest): String = buildJsonObject {
        put("model", request.model)
        put("stream", true)
        put("input", inputItems(request.messages))
        instructions(request.messages)?.let { put("instructions", it) }
        if (request.tools.isNotEmpty()) {
            put("tools", toolSpecs(request.tools))
        }
        request.maxTokens?.let { put("max_output_tokens", it) }
        request.reasoningEffort?.let { effort ->
            putJsonObject("reasoning") { put("effort", effort) }
        }
    }.toString()

    override fun parse(data: String): List<StreamEvent> {
        if (data.isBlank() || data == "[DONE]") return emptyList()
        val root = runCatching { ApiJson.parseToJsonElement(data) as? JsonObject }
            .getOrNull() ?: return emptyList()
        return when (root.str("type")) {
            "response.output_item.added" -> itemAdded(root)
            "response.output_text.delta" ->
                root.str("delta")?.let { listOf(StreamEvent.TextDelta(it)) }.orEmpty()
            "response.function_call_arguments.delta" -> argumentsDelta(root)
            "response.function_call_arguments.done" -> argumentsDone(root)
            "response.completed" -> completed(root)
            "response.failed", "error" -> listOf(failure(root))
            else -> emptyList()
        }
    }

    private fun instructions(messages: List<WireMessage>): String? =
        messages
            .filter { it.role == "system" }
            .mapNotNull { it.content?.takeIf(String::isNotBlank) }
            .joinToString("\n\n")
            .ifEmpty { null }

    private fun inputItems(messages: List<WireMessage>): JsonArray = buildJsonArray {
        messages.forEach { message ->
            when (message.role) {
                "user" -> userItem(message)?.let { add(it) }
                "assistant" -> assistantItems(message).forEach { add(it) }
                "tool" -> add(toolResultItem(message))
            }
        }
    }

    private fun userItem(message: WireMessage): JsonObject? {
        val parts = buildJsonArray {
            message.content?.takeIf { it.isNotBlank() }?.let { text ->
                add(
                    buildJsonObject {
                        put("type", "input_text")
                        put("text", text)
                    },
                )
            }
            message.images.forEach { url ->
                add(
                    buildJsonObject {
                        put("type", "input_image")
                        put("image_url", url)
                    },
                )
            }
        }
        if (parts.isEmpty()) return null
        return buildJsonObject {
            put("role", "user")
            put("content", parts)
        }
    }

    private fun assistantItems(message: WireMessage): List<JsonObject> = buildList {
        message.content?.takeIf { it.isNotBlank() }?.let { text ->
            add(
                buildJsonObject {
                    put("role", "assistant")
                    put(
                        "content",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("type", "output_text")
                                    put("text", text)
                                },
                            )
                        },
                    )
                },
            )
        }
        message.toolCalls.orEmpty().forEach { call ->
            add(
                buildJsonObject {
                    put("type", "function_call")
                    put("call_id", call.id)
                    put("name", call.function.name)
                    put("arguments", call.function.arguments)
                },
            )
        }
    }

    private fun toolResultItem(message: WireMessage): JsonObject = buildJsonObject {
        put("type", "function_call_output")
        put("call_id", message.toolCallId.orEmpty())
        put("output", message.content.orEmpty())
    }

    private fun toolSpecs(tools: List<WireTool>): JsonArray = buildJsonArray {
        tools.forEach { tool ->
            add(
                buildJsonObject {
                    put("type", "function")
                    put("name", tool.function.name)
                    put("description", tool.function.description)
                    put("parameters", tool.function.parameters)
                },
            )
        }
    }

    private fun itemAdded(root: JsonObject): List<StreamEvent> {
        val item = root.obj("item") ?: return emptyList()
        if (item.str("type") != "function_call") return emptyList()
        val index = root.int("output_index") ?: 0
        val id = item.str("call_id") ?: item.str("id")
        if (id != null) callIds[index] = id
        return listOf(
            StreamEvent.ToolCallDelta(
                index = index,
                id = id,
                name = item.str("name"),
                arguments = null,
            ),
        )
    }

    private fun argumentsDelta(root: JsonObject): List<StreamEvent> {
        val delta = root.str("delta") ?: return emptyList()
        val index = root.int("output_index") ?: 0
        streamedArguments += index
        return listOf(
            StreamEvent.ToolCallDelta(
                index = index,
                id = callIds[index],
                name = null,
                arguments = delta,
            ),
        )
    }

    private fun argumentsDone(root: JsonObject): List<StreamEvent> {
        val index = root.int("output_index") ?: 0
        root.str("call_id")?.let { callIds[index] = it }
        if (index in streamedArguments) return emptyList()
        val arguments = root.str("arguments") ?: return emptyList()
        return listOf(
            StreamEvent.ToolCallDelta(
                index = index,
                id = callIds[index],
                name = null,
                arguments = arguments,
            ),
        )
    }

    private fun completed(root: JsonObject): List<StreamEvent> {
        val response = root.obj("response")
        val usage = response?.obj("usage")
        return listOf(
            StreamEvent.Completed(
                promptTokens = usage?.int("input_tokens") ?: 0,
                completionTokens = usage?.int("output_tokens") ?: 0,
                finishReason = response?.str("status"),
            ),
        )
    }

    private fun failure(root: JsonObject): StreamEvent.Failed {
        val message = root.obj("response")?.obj("error")?.str("message")
            ?: (root["error"] as? JsonObject)?.str("message")
            ?: (root["error"] as? JsonPrimitive)?.contentOrNull
            ?: root.str("message")
        return StreamEvent.Failed(ApiException(500, message), retryable = false)
    }
}

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()
