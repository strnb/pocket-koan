package app.pocketkoan.tools

import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireTool
import app.pocketkoan.api.WireToolSpec
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class ToolResult(val ok: Boolean, val output: String)

/**
 * Project-scoped file tools. Every path goes through [PathGuard]; outputs are
 * capped so a large file cannot flood the model context.
 */
class ToolRegistry {
    val specs: List<WireTool> = listOf(
        tool(
            name = "list_files",
            description = "List files in the project. Paths are relative to the project root.",
            properties = buildJsonObject {
                put("path", prop("string", "Directory to list, defaults to the project root."))
                put("depth", prop("integer", "Recursion depth, 0-4. Defaults to 2."))
            },
            required = emptyList(),
        ),
        tool(
            name = "read_file",
            description = "Read a UTF-8 text file from the project with line numbers.",
            properties = buildJsonObject {
                put("path", prop("string", "File path relative to the project root."))
                put("offset", prop("integer", "First line, 1-based. Defaults to 1."))
                put("limit", prop("integer", "Number of lines, max 2000. Defaults to 400."))
            },
            required = listOf("path"),
        ),
        tool(
            name = "write_file",
            description = "Create or overwrite a text file in the project. Parent folders are created.",
            properties = buildJsonObject {
                put("path", prop("string", "File path relative to the project root."))
                put("content", prop("string", "Full UTF-8 content of the file."))
            },
            required = listOf("path", "content"),
        ),
    )

    suspend fun execute(name: String, argumentsJson: String, root: File): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            when (name) {
                "list_files" -> listFiles(argumentsJson, root)
                "read_file" -> readFile(argumentsJson, root)
                "write_file" -> writeFile(argumentsJson, root)
                else -> ToolResult(false, "ERROR: unknown tool \"$name\"")
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            ToolResult(false, "ERROR: ${error.message ?: error::class.simpleName}")
        }
    }

    private fun listFiles(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "." }
        val depth = (obj["depth"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 2).coerceIn(0, 4)
        val start = PathGuard.resolve(root, path)
        if (!start.exists()) return ToolResult(false, "ERROR: $path does not exist")
        if (!start.isDirectory) return ToolResult(true, path)

        val base = root.canonicalFile
        val output = StringBuilder()
        var count = 0

        fun walk(dir: File, level: Int) {
            if (count >= MAX_ENTRIES) return
            val children = dir.listFiles()
                ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                ?: return
            for (child in children) {
                if (count >= MAX_ENTRIES) return
                val relative = child.relativeTo(base).invariantSeparatorsPath
                output.append(relative).append(if (child.isDirectory) "/" else "").append('\n')
                count++
                if (child.isDirectory && level < depth) walk(child, level + 1)
            }
        }

        walk(start, 0)
        return ToolResult(true, output.toString().ifBlank { "(empty)" })
    }

    private fun readFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val file = PathGuard.resolve(root, path)
        if (!file.exists()) return ToolResult(false, "ERROR: $path does not exist")
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")
        if (file.length() > MAX_READ_BYTES) {
            return ToolResult(false, "ERROR: file is larger than ${MAX_READ_BYTES / 1024} KB")
        }

        val offset = (obj["offset"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val limit = (obj["limit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 400).coerceIn(1, 2000)
        val lines = file.readLines()
        val selected = lines.drop(offset - 1).take(limit)
        if (selected.isEmpty()) return ToolResult(true, "(no lines in range)")

        val text = buildString {
            selected.forEachIndexed { index, line ->
                append(offset + index).append(": ").append(line).append('\n')
            }
        }
        return ToolResult(true, text.take(MAX_OUTPUT_CHARS))
    }

    private fun writeFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val content = obj["content"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: content is required")
        if (content.length > MAX_WRITE_CHARS) {
            return ToolResult(false, "ERROR: content is larger than ${MAX_WRITE_CHARS / 1024} KB")
        }

        val file = PathGuard.resolve(root, path)
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        return ToolResult(true, "Wrote ${content.toByteArray(Charsets.UTF_8).size} bytes to $path")
    }

    private fun parseArgs(raw: String): JsonObject = runCatching {
        ApiJson.parseToJsonElement(raw.ifBlank { "{}" }).jsonObject
    }.getOrDefault(JsonObject(emptyMap()))

    private fun buildJsonObject(block: JsonObjectBuilder.() -> Unit): JsonObject =
        kotlinx.serialization.json.buildJsonObject(block)

    private fun prop(type: String, description: String): JsonObject = buildJsonObject {
        put("type", type)
        put("description", description)
    }

    private fun tool(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String>,
    ): WireTool = WireTool(
        function = WireToolSpec(
            name = name,
            description = description,
            parameters = buildJsonObject {
                put("type", "object")
                put("properties", properties)
                putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
            },
        ),
    )

    private companion object {
        const val MAX_ENTRIES = 400
        const val MAX_READ_BYTES = 256 * 1024L
        const val MAX_OUTPUT_CHARS = 64_000
        const val MAX_WRITE_CHARS = 256 * 1024
    }
}
