package app.pocketkoan.agent

import app.pocketkoan.api.WireFunction
import app.pocketkoan.api.WireMessage
import app.pocketkoan.api.WireToolCall
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InteractionHistoryTest {

    private val call = WireToolCall(
        id = "c1",
        function = WireFunction(name = "read_file", arguments = """{"path":"a.md"}"""),
    )

    private val history = listOf(
        WireMessage(role = "user", content = "прочитай файл и посчитай"),
        WireMessage(role = "assistant", content = "сейчас", toolCalls = listOf(call)),
        WireMessage(role = "tool", content = "file body", toolCallId = "c1"),
        WireMessage(role = "assistant", content = null, toolCalls = listOf(call)),
        WireMessage(role = "tool", content = "more", toolCallId = "c1"),
        WireMessage(role = "assistant", content = "Итог: 42"),
        WireMessage(role = "user", content = "а теперь просто объясни"),
    )

    @Test
    fun chatKeepsOnlyPlainConversation() {
        val projected = ChatHistory.forRequest(history, InteractionMode.CHAT)

        assertThat(projected.map { it.role })
            .containsExactly("user", "assistant", "assistant", "user").inOrder()
        assertThat(projected[0].content).isEqualTo("прочитай файл и посчитай")
        // Assistant text that used to precede a tool call stays, with the call stripped.
        assertThat(projected[1].content).isEqualTo("сейчас")
        assertThat(projected[1].toolCalls).isNull()
        assertThat(projected[2].content).isEqualTo("Итог: 42")
        assertThat(projected[3].content).isEqualTo("а теперь просто объясни")
        assertThat(projected.none { it.role == "tool" }).isTrue()
        assertThat(projected.none { it.toolCalls != null }).isTrue()
    }

    @Test
    fun chatDoesNotMutateTheSourceListOrMessages() {
        val original = history.toList()
        ChatHistory.forRequest(history, InteractionMode.CHAT)

        assertThat(history).isEqualTo(original)
        assertThat(history[1].toolCalls).hasSize(1)
    }

    @Test
    fun workReceivesTheSameWireHistory() {
        assertThat(ChatHistory.forRequest(history, InteractionMode.WORK)).isEqualTo(history)
    }

    @Test
    fun chatOfPlainHistoryIsUnchanged() {
        val plain = listOf(
            WireMessage(role = "user", content = "hi"),
            WireMessage(role = "assistant", content = "hello"),
        )
        assertThat(ChatHistory.forRequest(plain, InteractionMode.CHAT)).isEqualTo(plain)
    }

    @Test
    fun chatDropsToolOnlyAssistantStepsButKeepsAttachmentMetadata() {
        val withAttachment = listOf(
            WireMessage(
                role = "user",
                content = "что на фото?",
                images = listOf("data:image/jpeg;base64,AAAA"),
                attachments = listOf(
                    app.pocketkoan.files.StoredAttachment(
                        path = "uploads/a.jpg",
                        name = "a.jpg",
                        mime = "image/jpeg",
                        size = 10,
                        order = 0,
                    ),
                ),
            ),
            WireMessage(role = "assistant", content = "  ", toolCalls = listOf(call)),
        )

        val projected = ChatHistory.forRequest(withAttachment, InteractionMode.CHAT)

        assertThat(projected).hasSize(1)
        assertThat(projected.single().images).hasSize(1)
        assertThat(projected.single().attachments).hasSize(1)
    }
}
