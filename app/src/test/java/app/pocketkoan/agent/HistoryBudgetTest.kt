package app.pocketkoan.agent

import app.pocketkoan.api.WireFunction
import app.pocketkoan.api.WireMessage
import app.pocketkoan.api.WireToolCall
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HistoryBudgetTest {

    private fun user(text: String) = WireMessage(role = "user", content = text)
    private fun assistant(text: String) = WireMessage(role = "assistant", content = text)

    @Test
    fun keepsEverythingWhenItFits() {
        val messages = listOf(user("a"), assistant("b"), user("c"), assistant("d"))

        assertThat(HistoryBudget.trim(messages, maxChars = 10_000)).isEqualTo(messages)
    }

    @Test
    fun dropsOldestTurnsFirst() {
        val messages = listOf(
            user("old".repeat(100)),
            assistant("old answer"),
            user("new"),
            assistant("new answer"),
        )

        val trimmed = HistoryBudget.trim(messages, maxChars = 200)

        assertThat(trimmed.first().content).isEqualTo("new")
        assertThat(trimmed).hasSize(2)
    }

    @Test
    fun neverSplitsAToolPair() {
        val messages = listOf(
            user("first"),
            WireMessage(
                role = "assistant",
                content = null,
                toolCalls = listOf(WireToolCall("c1", function = WireFunction("read_file", "{}"))),
            ),
            WireMessage(role = "tool", content = "body", toolCallId = "c1"),
            user("second"),
            assistant("done"),
        )

        val trimmed = HistoryBudget.trim(messages, maxChars = 1)

        assertThat(trimmed.map { it.role }).containsExactly("user", "assistant").inOrder()
    }

    @Test
    fun keepsTheNewestTurnEvenWhenOverBudget() {
        val messages = listOf(user("huge ".repeat(1000)))

        val trimmed = HistoryBudget.trim(messages, maxChars = 10)

        assertThat(trimmed).hasSize(1)
        assertThat(trimmed.single().content).contains("huge")
    }

    @Test
    fun derivesBudgetFromContextAndFallsBackToADefault() {
        assertThat(HistoryBudget.maxChars(256_000)).isGreaterThan(HistoryBudget.maxChars(128_000))
        assertThat(HistoryBudget.maxChars(null)).isEqualTo(HistoryBudget.maxChars(128_000))
    }

    @Test
    fun reportsHowManyTurnsWereDropped() {
        val messages = listOf(
            user("old".repeat(100)),
            assistant("old answer"),
            user("new"),
            assistant("new answer"),
        )

        val result = HistoryBudget.trimDetailed(messages, maxChars = 200)

        assertThat(result.droppedTurns).isEqualTo(1)
        assertThat(result.messages.first().content).isEqualTo("new")
    }

    @Test
    fun explainsWhatWasDropped() {
        val history = listOf(user("Реши систему из трёх уравнений"), assistant("ок"))

        val notice = HistoryBudget.noticeFor(1, history)

        assertThat(notice).contains("1 earlier turn")
        assertThat(notice).contains("Реши систему")
    }

    @Test
    fun noNoticeWhenNothingWasDropped() {
        assertThat(HistoryBudget.noticeFor(0, emptyList())).isNull()
    }

    @Test
    fun handlesEmptyAndSingleTurnHistory() {
        assertThat(HistoryBudget.trim(emptyList(), 100)).isEmpty()
        val single = listOf(user("only"))
        assertThat(HistoryBudget.trim(single, 1)).isEqualTo(single)
    }
}
