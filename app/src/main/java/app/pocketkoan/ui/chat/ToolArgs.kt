package app.pocketkoan.ui.chat

import app.pocketkoan.api.ApiJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Turns a tool call's raw JSON arguments into something a person can read. Python code
 * and file contents are the interesting part; the rest is noise.
 */
object ToolArgs {

    private const val MAX_DISPLAY = 3_000

    fun display(name: String, raw: String): String {
        val obj = runCatching {
            ApiJson.parseToJsonElement(raw.ifBlank { "{}" }) as? JsonObject
        }.getOrNull() ?: return raw.take(MAX_DISPLAY)

        fun field(key: String): String? =
            (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

        val shown = when (name) {
            "run_python" -> field("code")?.let { code ->
                val timeout = field("timeout_s")?.let { "\n\n# timeout: ${it}s" }.orEmpty()
                (code + timeout).take(MAX_DISPLAY)
            } ?: "run_python"

            "write_file" -> {
                val path = field("path").orEmpty()
                val body = field("content").orEmpty()
                "$path\n\n${body.take(MAX_DISPLAY)}"
            }

            "read_file", "list_files" -> buildString {
                field("path")?.let { append(it) }
                field("offset")?.let { append(" from line ").append(it) }
                field("limit")?.let { append(", ").append(it).append(" lines") }
                field("depth")?.let { append(" depth ").append(it) }
            }.ifBlank { "project root" }

            "create_docx", "create_pdf" -> {
                val path = field("path").orEmpty()
                val title = field("title").orEmpty()
                listOf(path, title).filter { it.isNotBlank() }.joinToString(" — ")
            }

            else -> raw.take(MAX_DISPLAY)
        }
        // "{}" carries no information; the tool name tells the user more.
        return shown.ifBlank { name }
    }

    /** A short one-line summary for collapsed cards. */
    fun summary(name: String, raw: String): String {
        val obj = runCatching {
            ApiJson.parseToJsonElement(raw.ifBlank { "{}" }) as? JsonObject
        }.getOrNull()
        val path = obj?.get("path")?.let { (it as? JsonPrimitive)?.contentOrNull }
        return when (name) {
            "run_python" -> obj?.get("code")?.let { (it as? JsonPrimitive)?.contentOrNull }
                ?.lineSequence()?.firstOrNull()?.take(60)
                ?: "Python"
            else -> path ?: name
        }
    }

    /** The project-relative path a file-producing tool wrote, if any. */
    fun path(raw: String): String? = runCatching {
        val obj = ApiJson.parseToJsonElement(raw.ifBlank { "{}" }) as? JsonObject
            ?: return null
        (obj["path"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
