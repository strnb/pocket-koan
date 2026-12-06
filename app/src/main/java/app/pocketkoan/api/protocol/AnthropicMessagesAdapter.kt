package app.pocketkoan.api.protocol

import app.pocketkoan.api.ApiException
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.StreamEvent
import app.pocketkoan.api.WireMessage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Translates the normalized chat request into the Anthropic Messages API and its
 * server-sent events back into [StreamEvent]s.
 *
 * Anthropic requires strictly alternating `user` and `assistant` roles, so adjacent
 * messages of the same role (several tool results, for example) are merged into one.
 * An instance keeps the input token count between stream chunks, so create one per
 * request.
 */
class AnthropicMessagesAdapter : ProtocolAdapter {

    private var inputTokens = 0

    override fun url(baseUrl: String, model: String): String = "$baseUrl/messages"

    override fun headers(): Map<String, String> =
        mapOf("anthropic-version" to "2023-06-01")

    override fun body(request: ChatRequest): String {
        val system = mutableListOf<String>()
        val drafts = mutableListOf<Draft>()

        request.messages.forEach { message ->
            when (message.role) {
                "system" -> {
                    val text = message.content
                    if (!text.isNullOrBlank()) system.add(text)
                }
                "assistant" -> assistantDraft(message)?.let { drafts.merge(it) }
                "tool" -> drafts.merge(toolDraft(message))
                else -> userDraft(message)?.let { drafts.merge(it) }
            }
        }

        return buildJsonObject {
            put("model", request.model)
            // Extended thinking needs room for the answer on top of the thinking budget.
            val thinkingBudget = thinkingBudget(request.reasoningEffort)
            val maxTokens = request.maxTokens ?: DEFAULT_MAX_TOKENS
            put(
                "max_tokens",
                if (thinkingBudget != null) maxOf(maxTokens, thinkingBudget + ANSWER_RESERVE) else maxTokens,
            )
            if (thinkingBudget != null) {
                put(
                    "thinking",
                    buildJsonObject {
                        put("type", "enabled")
                        put("budget_tokens", thinkingBudget)
                    },
                )
            }
            put("stream", true)
            if (system.isNotEmpty()) put("system", system.joinToString("\n\n"))
            put("messages", JsonArray(drafts.map { it.toJson() }))
            if (request.tools.isNotEmpty()) {
                put(
                    "tools",
                    buildJsonArray {
                        request.tools.forEach { tool ->
                            add(
                                buildJsonObject {
                                    put("name", tool.function.name)
                                    put("description", tool.function.description)
                                    put("input_schema", tool.function.parameters)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
    }

    override fun parse(data: String): List<StreamEvent> {
        val raw = data.trim()
        if (raw.isEmpty() || raw == "[DONE]") return emptyList()
        val root = runCatching { ApiJson.parseToJsonElement(raw) as? JsonObject }
            .getOrNull() ?: return emptyList()
        return runCatching {
            when (root.stringOrNull("type")) {
                "message_start" -> {
                    val message = root["message"] as? JsonObject
                    val usage = message?.get("usage") as? JsonObject
                    inputTokens = usage?.intOrNull("input_tokens") ?: 0
                    emptyList()
                }
                "content_block_start" -> contentBlockStart(root)
                "content_block_delta" -> contentBlockDelta(root)
                "message_delta" -> messageDelta(root)
                "message_stop" -> listOf(StreamEvent.Done)
                "error" -> listOf(errorEvent(root))
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun userDraft(message: WireMessage): Draft? {
        val blocks = mutableListOf<JsonObject>()
        message.content?.takeIf { it.isNotBlank() }?.let { blocks.add(textBlock(it)) }
        message.images.forEach { url ->
            parseDataUrl(url)?.let { (mime, data) -> blocks.add(imageBlock(mime, data)) }
        }
        if (blocks.isEmpty()) return null
        return Draft(
            role = "user",
            blocks = blocks,
            arrayContent = blocks.any { it.stringOrNull("type") != "text" },
        )
    }

    private fun assistantDraft(message: WireMessage): Draft? {
        val blocks = mutableListOf<JsonObject>()
        message.content?.takeIf { it.isNotBlank() }?.let { blocks.add(textBlock(it)) }
        message.toolCalls.orEmpty().forEach { call ->
            blocks.add(
                buildJsonObject {
                    put("type", "tool_use")
                    put("id", call.id)
                    put("name", call.function.name)
                    put("input", toolInput(call.function.arguments))
                },
            )
        }
        if (blocks.isEmpty()) return null
        return Draft(role = "assistant", blocks = blocks, arrayContent = true)
    }

    private fun toolDraft(message: WireMessage): Draft = Draft(
        role = "user",
        blocks = mutableListOf(
            buildJsonObject {
                put("type", "tool_result")
                put("tool_use_id", message.toolCallId.orEmpty())
                put("content", message.content.orEmpty())
            },
        ),
        arrayContent = true,
    )

    private fun MutableList<Draft>.merge(draft: Draft) {
        val last = lastOrNull()
        if (last == null || last.role != draft.role) {
            add(draft)
            return
        }
        last.blocks += draft.blocks
        last.arrayContent = true
    }

    private fun textBlock(text: String): JsonObject = buildJsonObject {
        put("type", "text")
        put("text", text)
    }

    private fun imageBlock(mime: String, data: String): JsonObject = buildJsonObject {
        put("type", "image")
        putJsonObject("source") {
            put("type", "base64")
            put("media_type", mime)
            put("data", data)
        }
    }

    private fun toolInput(arguments: String): JsonObject =
        runCatching { ApiJson.parseToJsonElement(arguments) as? JsonObject }
            .getOrNull() ?: buildJsonObject { }

    private fun parseDataUrl(url: String): Pair<String, String>? {
        if (!url.startsWith("data:")) return null
        val comma = url.indexOf(',')
        if (comma < 0) return null
        val header = url.substring("data:".length, comma)
        val data = url.substring(comma + 1)
        if (data.isBlank()) return null
        val parts = header.split(';')
        val mime = parts.firstOrNull()?.takeIf { it.startsWith("image/") } ?: return null
        if (parts.drop(1).none { it.equals("base64", ignoreCase = true) }) return null
        return mime to data
    }

    private fun contentBlockStart(root: JsonObject): List<StreamEvent> {
        val block = root["content_block"] as? JsonObject ?: return emptyList()
        if (block.stringOrNull("type") != "tool_use") return emptyList()
        return listOf(
            StreamEvent.ToolCallDelta(
                index = root.intOrNull("index") ?: 0,
                id = block.stringOrNull("id"),
                name = block.stringOrNull("name"),
                arguments = null,
            ),
        )
    }

    private fun contentBlockDelta(root: JsonObject): List<StreamEvent> {
        val delta = root["delta"] as? JsonObject ?: return emptyList()
        return when (delta.stringOrNull("type")) {
            "text_delta" -> {
                val text = delta.stringOrNull("text") ?: return emptyList()
                listOf(StreamEvent.TextDelta(text))
            }
            "input_json_delta" -> listOf(
                StreamEvent.ToolCallDelta(
                    index = root.intOrNull("index") ?: 0,
                    id = null,
                    name = null,
                    arguments = delta.stringOrNull("partial_json"),
                ),
            )
            else -> emptyList()
        }
    }

    private fun messageDelta(root: JsonObject): List<StreamEvent> {
        val delta = root["delta"] as? JsonObject
        val usage = root["usage"] as? JsonObject
        return listOf(
            StreamEvent.Completed(
                promptTokens = inputTokens,
                completionTokens = usage?.intOrNull("output_tokens") ?: 0,
                finishReason = delta?.stringOrNull("stop_reason"),
            ),
        )
    }

    private fun errorEvent(root: JsonObject): StreamEvent.Failed {
        val error = root["error"] as? JsonObject
        return StreamEvent.Failed(
            error = ApiException(
                statusCode = error?.intOrNull("code") ?: root.intOrNull("code") ?: 500,
                serverDetail = error?.stringOrNull("message") ?: "Anthropic error",
            ),
            retryable = false,
        )
    }

    private data class Draft(
        val role: String,
        val blocks: MutableList<JsonObject>,
        var arrayContent: Boolean,
    ) {
        fun toJson(): JsonObject = buildJsonObject {
            put("role", role)
            if (!arrayContent && blocks.size == 1) {
                put("content", blocks[0].stringOrNull("text").orEmpty())
            } else {
                put("content", JsonArray(blocks))
            }
        }
    }

    private companion object {
        const val DEFAULT_MAX_TOKENS = 8192

        /** Room left for the visible answer after the thinking budget is spent. */
        const val ANSWER_RESERVE = 4096

        /** Effort maps onto Anthropic's extended-thinking budget; null keeps it off. */
        fun thinkingBudget(effort: String?): Int? = when (effort?.lowercase()) {
            "low", "minimal" -> 1_024
            "medium" -> 4_096
            "high" -> 8_192
            "max" -> 16_384
            else -> null
        }
    }
}

private fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.intOrNull(key: String): Int? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
