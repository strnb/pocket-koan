package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SseParserTest {

    @Test
    fun returnsPayloadOnBlankLine() {
        val parser = SseParser()
        assertThat(parser.feed("data: {\"a\":1}")).isNull()
        assertThat(parser.feed("")).isEqualTo("{\"a\":1}")
    }

    @Test
    fun joinsMultilineData() {
        val parser = SseParser()
        parser.feed("data: first")
        parser.feed("data: second")
        assertThat(parser.feed("")).isEqualTo("first\nsecond")
    }

    @Test
    fun ignoresCommentsAndOtherFields() {
        val parser = SseParser()
        assertThat(parser.feed(": keep-alive")).isNull()
        assertThat(parser.feed("event: message")).isNull()
        parser.feed("data: hello")
        assertThat(parser.feed("")).isEqualTo("hello")
    }

    @Test
    fun flushReturnsUnfinishedEvent() {
        val parser = SseParser()
        parser.feed("data: tail")
        assertThat(parser.flush()).isEqualTo("tail")
        assertThat(parser.flush()).isNull()
    }

    @Test
    fun keepsDoneSentinel() {
        val parser = SseParser()
        parser.feed("data: [DONE]")
        assertThat(parser.feed("")).isEqualTo("[DONE]")
    }

    @Test
    fun refusesAnEventThatGrowsWithoutBound() {
        // A provider that streams data lines and never a blank line would grow forever.
        val parser = SseParser()
        val chunk = "x".repeat(64 * 1024)
        var refused = false
        repeat(70) {
            if (runCatching { parser.feed("data: $chunk") }.isFailure) refused = true
        }
        assertThat(refused).isTrue()
    }
}
