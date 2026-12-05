package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.LocalDate
import org.junit.Test

class SessionExportTest {

    private val now = Instant.parse("2026-12-05T09:30:00Z")

    private fun message(
        role: String = "user",
        content: String = "hello",
        createdAt: Long = 1_766_000_000_000,
    ) = ExportedMessage(role = role, content = content, createdAt = createdAt)

    private fun encode(messages: List<ExportedMessage>, title: String = "Trip planning"): String =
        SessionExport.encode(title, messages, "pocket-koan/0.1.4", now)

    private fun reasonOf(json: String): ImportResult.Reason {
        val result = SessionExport.decode(json)
        assertThat(result).isInstanceOf(ImportResult.Invalid::class.java)
        return (result as ImportResult.Invalid).reason
    }

    private fun okOf(json: String): ExportedSession {
        val result = SessionExport.decode(json)
        assertThat(result).isInstanceOf(ImportResult.Ok::class.java)
        return (result as ImportResult.Ok).session
    }

    @Test
    fun roundTripPreservesTitleMessagesRolesAndContent() {
        val messages = listOf(
            message(role = "user", content = "Hello", createdAt = 1_766_000_000_000),
            ExportedMessage(
                role = "assistant",
                content = "Hi!",
                createdAt = 1_766_000_001_000,
                toolCallsJson = """[{"id":"call_1"}]""",
                toolName = "read_file",
            ),
            ExportedMessage(
                role = "tool",
                content = "file body",
                createdAt = 1_766_000_002_000,
                toolCallId = "call_1",
                toolName = "read_file",
            ),
        )

        val session = okOf(encode(messages))

        assertThat(session.schema).isEqualTo(SessionExport.SCHEMA)
        assertThat(session.exportedAt).isEqualTo(now.toString())
        assertThat(session.app).isEqualTo("pocket-koan/0.1.4")
        assertThat(session.title).isEqualTo("Trip planning")
        assertThat(session.messages).isEqualTo(messages)
    }

    @Test
    fun encodeProducesPrettyJson() {
        assertThat(encode(listOf(message()))).contains("\n")
    }

    @Test
    fun truncatedOrGarbageTextIsNotJson() {
        val truncated = encode(listOf(message())).take(20)

        assertThat(reasonOf(truncated)).isEqualTo(ImportResult.Reason.NOT_JSON)
        assertThat(reasonOf("this is not json at all {")).isEqualTo(ImportResult.Reason.NOT_JSON)
    }

    @Test
    fun futureSchemaIsRejected() {
        val json = """
            {
              "schema": 2,
              "exportedAt": "2026-12-05T09:30:00Z",
              "app": "pocket-koan/0.1.4",
              "title": "Trip",
              "messages": [{"role": "user", "content": "hi", "createdAt": 1}]
            }
        """.trimIndent()

        assertThat(reasonOf(json)).isEqualTo(ImportResult.Reason.WRONG_SCHEMA)
    }

    @Test
    fun emptyMessagesAreRejected() {
        assertThat(reasonOf(encode(emptyList()))).isEqualTo(ImportResult.Reason.EMPTY)
    }

    @Test
    fun tooManyMessagesAreRejected() {
        val messages = (1..SessionExport.MAX_MESSAGES + 1).map {
            message(content = "x", createdAt = it.toLong())
        }

        assertThat(reasonOf(encode(messages))).isEqualTo(ImportResult.Reason.TOO_MANY_MESSAGES)
    }

    @Test
    fun tooLongContentIsRejected() {
        val json = encode(listOf(message(content = "x".repeat(SessionExport.MAX_CONTENT_CHARS + 1))))

        assertThat(reasonOf(json)).isEqualTo(ImportResult.Reason.BAD_MESSAGE)
    }

    @Test
    fun blankRoleIsRejected() {
        assertThat(reasonOf(encode(listOf(message(role = "   ")))))
            .isEqualTo(ImportResult.Reason.BAD_MESSAGE)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val json = """
            {
              "schema": 1,
              "exportedAt": "2026-12-05T09:30:00Z",
              "app": "pocket-koan/0.1.4",
              "title": "Trip",
              "blockId": "unknown-top-level",
              "messages": [{"role": "user", "content": "hi", "createdAt": 1, "mood": "calm"}]
            }
        """.trimIndent()

        val session = okOf(json)

        assertThat(session.title).isEqualTo("Trip")
        assertThat(session.messages).hasSize(1)
        assertThat(session.messages.first().role).isEqualTo("user")
    }

    @Test
    fun systemRoleIsAccepted() {
        val session = okOf(encode(listOf(message(role = "system", content = "Be brief."))))

        assertThat(session.messages.first().role).isEqualTo("system")
    }

    @Test
    fun oversizedInputIsTooLarge() {
        val huge = "x".repeat(SessionExport.MAX_BYTES + 1)

        assertThat(reasonOf(huge)).isEqualTo(ImportResult.Reason.TOO_LARGE)
    }

    @Test
    fun cyrillicTitleFallsBackToChatSlug() {
        val name = SessionExport.fileName("Решение", LocalDate.of(2026, 12, 5))

        assertThat(name).isEqualTo("pocket-koan-2026-12-05-chat.json")
    }

    @Test
    fun slugWithPathSeparatorsIsSafe() {
        val name = SessionExport.fileName("Решение / ГОСТ", LocalDate.of(2026, 12, 5))

        assertThat(name).startsWith("pocket-koan-2026-12-05-")
        assertThat(name).endsWith(".json")
        assertThat(name).doesNotContain("/")
        assertThat(name).doesNotContain(":")
        assertThat(name).doesNotContain("\\")
        assertThat(name).doesNotContain("*")
        assertThat(name).doesNotContain("?")
        assertThat(name).doesNotContain("\"")
        assertThat(name).doesNotContain("<")
        assertThat(name).doesNotContain(">")
        assertThat(name).doesNotContain("|")
    }

    @Test
    fun fileNameLengthIsCapped() {
        val name = SessionExport.fileName("x".repeat(500), LocalDate.of(2026, 12, 5))
        val slug = name
            .removePrefix("pocket-koan-2026-12-05-")
            .removeSuffix(".json")

        assertThat(slug.length).isAtMost(40)
        assertThat(name.length).isAtMost(68)
    }
}
