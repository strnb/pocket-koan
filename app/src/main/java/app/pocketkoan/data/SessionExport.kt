package app.pocketkoan.data

import app.pocketkoan.api.ApiJson
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One chat message inside an exported session file. */
@Serializable
data class ExportedMessage(
    val role: String,
    val content: String,
    val createdAt: Long,
    val toolCallsJson: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
)

/**
 * Portable, self-contained chat session: a title plus its messages.
 *
 * [schema] is bumped only when older app versions can no longer read the file.
 */
@Serializable
data class ExportedSession(
    val schema: Int = 1,
    val exportedAt: String,
    val app: String,
    val title: String,
    val messages: List<ExportedMessage>,
)

/** Outcome of reading an exported session file. */
sealed interface ImportResult {
    data class Ok(val session: ExportedSession) : ImportResult
    data class Invalid(val reason: Reason) : ImportResult
    enum class Reason {
        NOT_JSON,
        WRONG_SCHEMA,
        TOO_LARGE,
        TOO_MANY_MESSAGES,
        EMPTY,
        BAD_MESSAGE,
    }
}

/**
 * Encodes and decodes Pocket Koan session files.
 *
 * No Android APIs are used, so it also runs in plain JVM unit tests.
 */
object SessionExport {
    const val SCHEMA = 1
    const val MAX_BYTES = 10 * 1024 * 1024
    const val MAX_MESSAGES = 5_000
    const val MAX_CONTENT_CHARS = 200_000

    // Reuses the API's lenient, unknown-key-tolerant setup, plus pretty printing and defaults.
    private val ExportJson = Json(from = ApiJson) {
        prettyPrint = true
        encodeDefaults = true
    }

    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")

    /** Serializes a session to pretty-printed JSON with an ISO-8601 UTC [now] timestamp. */
    fun encode(title: String, messages: List<ExportedMessage>, app: String, now: Instant): String =
        ExportJson.encodeToString(
            ExportedSession.serializer(),
            ExportedSession(
                schema = SCHEMA,
                exportedAt = now.toString(),
                app = app,
                title = title,
                messages = messages,
            ),
        )

    /**
     * Parses and validates an exported session. Failures are reported as [ImportResult.Invalid]
     * in this order: size, JSON syntax, schema, empty, too many messages, bad message.
     */
    fun decode(json: String): ImportResult {
        if (json.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return ImportResult.Invalid(ImportResult.Reason.TOO_LARGE)
        }
        val session = runCatching {
            ExportJson.decodeFromString(ExportedSession.serializer(), json)
        }.getOrElse {
            return ImportResult.Invalid(ImportResult.Reason.NOT_JSON)
        }
        return when {
            session.schema != SCHEMA -> ImportResult.Invalid(ImportResult.Reason.WRONG_SCHEMA)
            session.messages.isEmpty() -> ImportResult.Invalid(ImportResult.Reason.EMPTY)
            session.messages.size > MAX_MESSAGES ->
                ImportResult.Invalid(ImportResult.Reason.TOO_MANY_MESSAGES)
            session.messages.any { it.role.isBlank() || it.content.length > MAX_CONTENT_CHARS } ->
                ImportResult.Invalid(ImportResult.Reason.BAD_MESSAGE)
            else -> ImportResult.Ok(session)
        }
    }

    /** Short, filesystem-safe file name: "pocket-koan-2026-12-05-<slug>.json". */
    fun fileName(title: String, date: LocalDate): String {
        val slug = title
            .lowercase()
            .replace(NON_ALPHANUMERIC, "-")
            .trim('-')
            .take(40)
            .trim('-')
            .ifEmpty { "chat" }
        return "pocket-koan-$date-$slug.json"
    }
}
