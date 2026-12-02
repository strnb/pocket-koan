package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class WireMessageSerializerTest {

    private fun encode(messages: List<WireMessage>): String =
        ApiJson.encodeToString(ListSerializer(WireMessage.serializer()), messages)

    @Test
    fun plainMessageKeepsContentAsString() {
        val json = encode(listOf(WireMessage(role = "user", content = "привет")))

        val obj = ApiJson.parseToJsonElement(json).jsonArray[0] as JsonObject
        assertThat(obj["content"]?.jsonPrimitive?.content).isEqualTo("привет")
    }

    @Test
    fun imageMessageBecomesAPartsArray() {
        val message = WireMessage(
            role = "user",
            content = "что на фото?",
            images = listOf("data:image/jpeg;base64,AAA"),
        )

        val obj = ApiJson.parseToJsonElement(encode(listOf(message))).jsonArray[0] as JsonObject
        val parts = obj["content"]!!.jsonArray
        assertThat(parts).hasSize(2)
        assertThat(parts[0].toString()).contains("text")
        assertThat(parts[0].toString()).contains("что на фото?")
        assertThat(parts[1].toString()).contains("image_url")
        assertThat(parts[1].toString()).contains("data:image/jpeg;base64,AAA")
    }

    @Test
    fun imageOnlyMessageHasNoTextPart() {
        val message = WireMessage(role = "user", images = listOf("data:image/png;base64,BBB"))

        val obj = ApiJson.parseToJsonElement(encode(listOf(message))).jsonArray[0] as JsonObject
        assertThat(obj["content"]!!.jsonArray).hasSize(1)
    }

    @Test
    fun toolCallsAndToolCallIdArePreserved() {
        val assistant = WireMessage(
            role = "assistant",
            toolCalls = listOf(
                WireToolCall("c1", function = WireFunction("read_file", "{\"path\":\"a\"}")),
            ),
        )
        val tool = WireMessage(role = "tool", content = "ok", toolCallId = "c1")

        val json = encode(listOf(assistant, tool))
        assertThat(json).contains("tool_calls")
        assertThat(json).contains("tool_call_id")
    }

    @Test
    fun roundTripsThroughTheCustomSerializer() {
        val original = listOf(
            WireMessage(role = "user", content = "hi", images = listOf("data:image/jpeg;base64,AAA")),
            WireMessage(role = "assistant", content = "ok"),
        )

        val decoded = ApiJson.decodeFromString(
            ListSerializer(WireMessage.serializer()),
            encode(original),
        )

        assertThat(decoded[0].content).isEqualTo("hi")
        assertThat(decoded[0].images).containsExactly("data:image/jpeg;base64,AAA")
        assertThat(decoded[1].content).isEqualTo("ok")
        assertThat(decoded[1].images).isEmpty()
    }
}
