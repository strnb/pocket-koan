package app.pocketkoan.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Writes `content` as a plain string for text-only messages and as the OpenAI parts array
 * when images are attached. A custom serializer keeps [WireMessage] a normal data class,
 * so history, tests and repair logic stay unchanged.
 */
object WireMessageSerializer : KSerializer<WireMessage> {

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("WireMessage")

    override fun serialize(encoder: Encoder, value: WireMessage) {
        val json = encoder as? JsonEncoder
            ?: error("WireMessage can only be written as JSON")
        json.encodeJsonElement(
            buildJsonObject {
                put("role", value.role)
                if (value.images.isEmpty()) {
                    value.content?.let { put("content", it) }
                } else {
                    put("content", contentParts(value))
                }
                value.toolCalls?.let { calls ->
                    put(
                        "tool_calls",
                        json.json.encodeToJsonElement(
                            ListSerializer(WireToolCall.serializer()),
                            calls,
                        ),
                    )
                }
                value.toolCallId?.let { put("tool_call_id", it) }
            },
        )
    }

    private fun contentParts(value: WireMessage): JsonArray = buildJsonArray {
        val text = value.content
        if (!text.isNullOrBlank()) {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", text)
                },
            )
        }
        value.images.forEach { dataUrl ->
            add(
                buildJsonObject {
                    put("type", "image_url")
                    putJsonObject("image_url") { put("url", dataUrl) }
                },
            )
        }
    }

    override fun deserialize(decoder: Decoder): WireMessage {
        val json = decoder as? JsonDecoder
            ?: error("WireMessage can only be read from JSON")
        val obj = json.decodeJsonElement() as? JsonObject
            ?: error("WireMessage must be an object")
        val content = obj["content"]
        val text = (content as? JsonPrimitive)?.contentOrNull
            ?: (content as? JsonArray)
                ?.firstOrNull { part ->
                    (part as? JsonObject)?.get("type")?.jsonPrimitive?.contentOrNull == "text"
                }
                ?.let { part -> (part as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
        val images = (content as? JsonArray)
            ?.mapNotNull { part ->
                (part as? JsonObject)
                    ?.takeIf { it["type"]?.jsonPrimitive?.contentOrNull == "image_url" }
                    ?.get("image_url")
                    ?.let { (it as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull }
            }
            .orEmpty()
        return WireMessage(
            role = obj["role"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            content = text,
            toolCalls = obj["tool_calls"]?.let {
                runCatching {
                    json.json.decodeFromJsonElement(
                        ListSerializer(WireToolCall.serializer()),
                        it,
                    )
                }.getOrNull()
            },
            toolCallId = obj["tool_call_id"]?.jsonPrimitive?.contentOrNull,
            images = images,
        )
    }
}
