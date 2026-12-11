package app.pocketkoan.api.protocol

import app.pocketkoan.api.ApiException
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.StreamEvent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Adapter for Google's GenerateContent protocol (`:streamGenerateContent?alt=sse`).
 *
 * Chat Completions messages become `contents` with `user`/`model` roles, system text
 * moves to `systemInstruction`, and tool calls become `functionCall` parts. Gemini
 * requires alternating roles, so consecutive messages of one role are merged into one
 * turn. Tool results are `functionResponse` parts named after the assistant call that
 * produced them, because Gemini addresses tools by name rather than by call id.
 *
 * Create one instance per request: the tool-call counter and the usage counters
 * accumulate across the chunks of one stream.
 */
class GeminiAdapter : ProtocolAdapter {

    private var nextToolIndex = 0
    private var promptTokens = 0
    private var completionTokens = 0

    override fun url(baseUrl: String, model: String): String =
        "${baseUrl.trimEnd('/')}/models/$model:streamGenerateContent?alt=sse"

    override fun body(request: ChatRequest): String {
        val toolNames = request.messages
            .flatMap { it.toolCalls.orEmpty() }
            .associate { it.id to it.function.name }
        val systems = mutableListOf<String>()
        val contents = mutableListOf<Pair<String, MutableList<JsonObject>>>()

        fun append(role: String, parts: List<JsonObject>) {
            if (parts.isEmpty()) return
            val last = contents.lastOrNull()
            if (last != null && last.first == role) {
                last.second.addAll(parts)
            } else {
                contents.add(role to parts.toMutableList())
            }
        }

        fun imagePart(dataUrl: String): JsonObject? {
            if (!dataUrl.startsWith("data:")) return null
            val comma = dataUrl.indexOf(',')
            if (comma < 0) return null
            val mime = dataUrl.substring("data:".length, comma).substringBefore(';')
            return buildJsonObject {
                putJsonObject("inlineData") {
                    put("mimeType", mime)
                    put("data", dataUrl.substring(comma + 1))
                }
            }
        }

        for (message in request.messages) {
            when (message.role) {
                "system" -> message.content
                    ?.takeIf { it.isNotBlank() }
                    ?.let { systems.add(it) }

                "assistant" -> append(
                    "model",
                    buildList {
                        message.content
                            ?.takeIf { it.isNotBlank() }
                            ?.let { text -> add(buildJsonObject { put("text", text) }) }
                        message.toolCalls.orEmpty().forEach { call ->
                            add(
                                buildJsonObject {
                                    putJsonObject("functionCall") {
                                        put("name", call.function.name)
                                        put("args", parseArguments(call.function.arguments))
                                    }
                                },
                            )
                        }
                    },
                )

                "tool" -> {
                    val name = message.toolCallId?.let { toolNames[it] } ?: "tool"
                    append(
                        "user",
                        listOf(
                            buildJsonObject {
                                putJsonObject("functionResponse") {
                                    put("name", name)
                                    putJsonObject("response") {
                                        put("content", message.content.orEmpty())
                                    }
                                }
                            },
                        ),
                    )
                }

                else -> append(
                    "user",
                    buildList {
                        message.content
                            ?.takeIf { it.isNotBlank() }
                            ?.let { text -> add(buildJsonObject { put("text", text) }) }
                        message.images.forEach { url -> imagePart(url)?.let { add(it) } }
                    },
                )
            }
        }

        val tools = request.tools.takeIf { it.isNotEmpty() }?.let { specs ->
            buildJsonArray {
                add(
                    buildJsonObject {
                        putJsonArray("functionDeclarations") {
                            specs.forEach { tool ->
                                add(
                                    buildJsonObject {
                                        put("name", tool.function.name)
                                        put("description", tool.function.description)
                                        put("parameters", tool.function.parameters)
                                    },
                                )
                            }
                        }
                    },
                )
            }
        }

        val root = buildJsonObject {
            if (systems.isNotEmpty()) {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") {
                        add(buildJsonObject { put("text", systems.joinToString("\n\n")) })
                    }
                }
            }
            putJsonArray("contents") {
                contents.forEach { (role, parts) ->
                    add(
                        buildJsonObject {
                            put("role", role)
                            put("parts", JsonArray(parts))
                        },
                    )
                }
            }
            tools?.let { put("tools", it) }
            putJsonObject("generationConfig") {
                put("maxOutputTokens", request.maxTokens ?: DEFAULT_MAX_TOKENS)
                val budget = when (request.reasoningEffort?.lowercase()) {
                    "low" -> 1024
                    "medium" -> 4096
                    "high" -> 8192
                    "max" -> 24576
                    else -> null
                }
                if (budget != null) {
                    putJsonObject("thinkingConfig") { put("thinkingBudget", budget) }
                }
            }
        }
        return ApiJson.encodeToString(JsonObject.serializer(), root)
    }

    override fun parse(data: String): List<StreamEvent> {
        if (data.isBlank()) return emptyList()
        val root = runCatching { ApiJson.parseToJsonElement(data) as? JsonObject }
            .getOrNull() ?: return emptyList()

        (root["error"] as? JsonObject)?.let { error ->
            val code = (error["code"] as? JsonPrimitive)?.intOrNull ?: 500
            val message = (error["message"] as? JsonPrimitive)?.contentOrNull
                ?.take(MAX_DETAIL)
                ?: "Gemini error"
            return listOf(
                StreamEvent.Failed(ApiException(code, message), retryable = code >= 500),
            )
        }

        val blockReason = ((root["promptFeedback"] as? JsonObject)
            ?.get("blockReason") as? JsonPrimitive)
            ?.contentOrNull
        if (blockReason != null) {
            return listOf(
                StreamEvent.Failed(
                    ApiException(400, "blocked: $blockReason"),
                    retryable = false,
                ),
            )
        }

        val events = mutableListOf<StreamEvent>()
        val candidate = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
        val parts = ((candidate?.get("content") as? JsonObject)
            ?.get("parts") as? JsonArray).orEmpty()

        for (part in parts) {
            val obj = part as? JsonObject ?: continue
            // Thinking summaries are not answer text; dropping them keeps the UI clean.
            if ((obj["thought"] as? JsonPrimitive)?.booleanOrNull == true) continue
            (obj["text"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotEmpty() }
                ?.let { events.add(StreamEvent.TextDelta(it)) }
            (obj["functionCall"] as? JsonObject)?.let { call ->
                val index = nextToolIndex++
                events.add(
                    StreamEvent.ToolCallDelta(
                        index = index,
                        // Gemini does not send ids of its own, and a per-request counter
                        // restarts at call_0: two steps in one chat then carry the same id,
                        // and history pairs the older result with the newer function name.
                        id = "call_${java.util.UUID.randomUUID()}",
                        name = (call["name"] as? JsonPrimitive)?.contentOrNull,
                        arguments = call["args"]?.toString() ?: "{}",
                    ),
                )
            }
        }

        (root["usageMetadata"] as? JsonObject)?.let { usage ->
            (usage["promptTokenCount"] as? JsonPrimitive)?.intOrNull?.let { promptTokens = it }
            (usage["candidatesTokenCount"] as? JsonPrimitive)?.intOrNull?.let {
                completionTokens = it
            }
        }

        val finishReason = (candidate?.get("finishReason") as? JsonPrimitive)
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        if (finishReason != null) {
            events.add(StreamEvent.Completed(promptTokens, completionTokens, finishReason))
        }
        return events
    }

    private fun parseArguments(arguments: String): JsonObject =
        runCatching { ApiJson.parseToJsonElement(arguments) as? JsonObject }
            .getOrNull()
            ?: JsonObject(emptyMap())

    private companion object {
        const val DEFAULT_MAX_TOKENS = 8192
        const val MAX_DETAIL = 200
    }
}
