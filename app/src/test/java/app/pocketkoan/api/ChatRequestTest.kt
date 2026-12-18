package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import org.junit.Test

class ChatRequestTest {

    @Test
    fun emptyToolsAreOmittedFromThePayload() {
        val request = ChatRequest(
            model = "gpt-test",
            messages = listOf(WireMessage(role = "user", content = "hi")),
        )

        val payload = ApiJson.encodeToString(ChatRequest.serializer(), request)

        assertThat(payload).doesNotContain("\"tools\"")
        // The rest of the request stays as before.
        assertThat(payload).contains("\"model\":\"gpt-test\"")
        assertThat(payload).contains("\"stream\":true")
    }

    @Test
    fun offeredToolsAreStillSerialized() {
        val request = ChatRequest(
            model = "gpt-test",
            messages = emptyList(),
            tools = listOf(
                WireTool(
                    function = WireToolSpec(
                        name = "read_file",
                        description = "Reads a file",
                        parameters = JsonObject(emptyMap()),
                    ),
                ),
            ),
        )

        val payload = ApiJson.encodeToString(ChatRequest.serializer(), request)

        assertThat(payload).contains("\"tools\"")
        assertThat(payload).contains("\"read_file\"")
    }
}
