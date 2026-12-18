package app.pocketkoan.ui.chat

import app.pocketkoan.data.db.MessageEntity
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChatTurnsTest {

    private fun msg(
        id: String,
        role: String,
        content: String = "",
        toolCallsJson: String? = null,
    ) = MessageEntity(
        id = id,
        sessionId = "s1",
        role = role,
        content = content,
        createdAt = 1_766_000_000_000,
        toolCallsJson = toolCallsJson,
    )

    @Test
    fun aFinalAnswerCompletesTheTurn() {
        val messages = listOf(
            msg("u1", "user", "2+2?"),
            msg("a1", "assistant", "4"),
        )

        assertThat(ChatTurns.unansweredUserIds(messages)).isEmpty()
        assertThat(ChatTurns.lastTurnUnanswered(messages)).isFalse()
    }

    @Test
    fun aCrashAfterAToolRowStillCountsAsUnanswered() {
        // The process died after the tool result was stored but before the final text.
        val messages = listOf(
            msg("u1", "user", "прочитай файл"),
            msg("a1", "assistant", "", toolCallsJson = """[{"id":"c1"}]"""),
            msg("t1", "tool", "file body"),
        )

        assertThat(ChatTurns.unansweredUserIds(messages)).containsExactly("u1")
        assertThat(ChatTurns.lastTurnUnanswered(messages)).isTrue()
    }

    @Test
    fun narrationBeforeAnotherToolCallDoesNotFinishTheTurn() {
        val messages = listOf(
            msg("u1", "user", "посчитай"),
            msg("a1", "assistant", "Сначала проверю.", toolCallsJson = """[{"id":"c1"}]"""),
            msg("t1", "tool", "ok"),
            msg("a2", "assistant", "Готово: 42"),
        )

        assertThat(ChatTurns.unansweredUserIds(messages)).isEmpty()
        assertThat(ChatTurns.lastTurnUnanswered(messages)).isFalse()
    }

    @Test
    fun anOlderQuestionIsNamedWhenAQueuedTurnWasAnsweredAfterACrash() {
        val messages = listOf(
            msg("u1", "user", "первый вопрос"),
            msg("t1", "tool", "output"),
            msg("u2", "user", "второй вопрос"),
            msg("a2", "assistant", "ответ на второй"),
        )

        assertThat(ChatTurns.unansweredUserIds(messages)).containsExactly("u1")
        // The newest question is answered, so the trailing InterruptedRow must not show.
        assertThat(ChatTurns.lastTurnUnanswered(messages)).isFalse()
    }

    @Test
    fun aBlankFinalAnswerDoesNotFinishTheTurn() {
        val messages = listOf(
            msg("u1", "user", "вопрос"),
            msg("a1", "assistant", "  "),
        )

        assertThat(ChatTurns.lastTurnUnanswered(messages)).isTrue()
    }

    @Test
    fun emptyChatHasNothingToInterrupt() {
        assertThat(ChatTurns.lastTurnUnanswered(emptyList())).isFalse()
        assertThat(ChatTurns.unansweredUserIds(emptyList())).isEmpty()
    }
}
