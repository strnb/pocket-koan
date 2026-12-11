package app.pocketkoan.tools

import android.content.Context
import android.graphics.BitmapFactory
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireTool
import app.pocketkoan.api.WireToolSpec
import app.pocketkoan.files.DocBlocks
import app.pocketkoan.files.DocResult
import app.pocketkoan.files.DocumentText
import app.pocketkoan.files.PdfWriter
import app.pocketkoan.files.DocxWriter
import app.pocketkoan.files.ProjectFiles
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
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
 * Project-scoped tools. Every path goes through [PathGuard]; outputs are capped so a
 * large file cannot flood the model context. `run_python` is only offered when the
 * device runtime is available.
 */
class ToolRegistry(
    private val python: PythonExecutor? = null,
    private val web: WebTools? = null,
    private val context: Context? = null,
) {
    val specs: List<WireTool> = buildList {
        add(
            tool(
                name = "list_files",
                description = "List files in the project. Paths are relative to the project root.",
                properties = buildJsonObject {
                    put("path", prop("string", "Directory to list, defaults to the project root."))
                    put("depth", prop("integer", "Recursion depth, 0-4. Defaults to 2."))
                },
                required = emptyList(),
            ),
        )
        add(
            tool(
                name = "read_file",
                description = "Read a UTF-8 text file from the project. Lines are numbered by " +
                    "default; set numbered=false to get raw text for edit_file.",
                properties = buildJsonObject {
                    put("path", prop("string", "File path relative to the project root."))
                    put("offset", prop("integer", "First line, 1-based. Defaults to 1."))
                    put("limit", prop("integer", "Number of lines, max 2000. Defaults to 400."))
                    put(
                        "numbered",
                        prop("boolean", "Prefix lines with N: for reference. Defaults to true."),
                    )
                },
                required = listOf("path"),
            ),
        )
        add(
            tool(
                name = "write_file",
                description = "Create or overwrite a file in the project. Parent folders are " +
                    "created. Text is UTF-8 by default; encoding=base64 writes decoded binary " +
                    "bytes.",
                properties = buildJsonObject {
                    put("path", prop("string", "File path relative to the project root."))
                    put("content", prop("string", "UTF-8 text, or base64 data when encoding=base64."))
                    put(
                        "encoding",
                        buildJsonObject {
                            put("type", "string")
                            put(
                                "description",
                                "utf8 (default) writes text; base64 decodes content as bytes.",
                            )
                            putJsonArray("enum") {
                                add(JsonPrimitive("utf8"))
                                add(JsonPrimitive("base64"))
                            }
                        },
                    )
                },
                required = listOf("path", "content"),
            ),
        )
        add(
            tool(
                name = "edit_file",
                description = "Replace text in an existing UTF-8 file. Prefer this over " +
                    "write_file for small changes. old_string must match exactly, including " +
                    "whitespace. If it occurs more than once, pass a longer unique snippet or " +
                    "replace_all=true.",
                properties = buildJsonObject {
                    put("path", prop("string", "File path relative to the project root."))
                    put("old_string", prop("string", "Exact text to replace."))
                    put("new_string", prop("string", "Replacement text; empty deletes the match."))
                    put(
                        "replace_all",
                        prop("boolean", "Replace every occurrence. Defaults to false."),
                    )
                },
                required = listOf("path", "old_string", "new_string"),
            ),
        )
        add(
            tool(
                name = "search_files",
                description = "Search project text files line by line with a regular " +
                    "expression. Skips the .koan folder and binary files. Returns relative " +
                    "path, line number, and the matching line.",
                properties = buildJsonObject {
                    put("pattern", prop("string", "Regular expression to match in each line."))
                    put("path", prop("string", "File or subfolder to search. Defaults to the project root."))
                    put("include", prop("string", "File name glob such as *.kt. Defaults to all files."))
                    put(
                        "max_results",
                        prop("integer", "Number of matches, 1-200. Defaults to 50."),
                    )
                },
                required = listOf("pattern"),
            ),
        )
        add(
            tool(
                name = "stat_file",
                description = "Show a file's size, last modified time, whether it is a " +
                    "directory, and whether it looks binary (a zero byte in the first 8 KB).",
                properties = buildJsonObject {
                    put("path", prop("string", "File or directory path relative to the project root."))
                },
                required = listOf("path"),
            ),
        )
        add(
            tool(
                name = "move_file",
                description = "Move or rename a file inside the project. Fails if the target " +
                    "exists unless overwrite=true. Directories and .koan targets are refused.",
                properties = buildJsonObject {
                    put("from", prop("string", "Current file path relative to the project root."))
                    put("to", prop("string", "New file path relative to the project root."))
                    put(
                        "overwrite",
                        prop("boolean", "Replace the target when it exists. Defaults to false."),
                    )
                },
                required = listOf("from", "to"),
            ),
        )
        add(
            tool(
                name = "copy_file",
                description = "Copy a file inside the project. Fails if the target exists " +
                    "unless overwrite=true. Directories and .koan targets are refused.",
                properties = buildJsonObject {
                    put("from", prop("string", "Source file path relative to the project root."))
                    put("to", prop("string", "Destination file path relative to the project root."))
                    put(
                        "overwrite",
                        prop("boolean", "Replace the target when it exists. Defaults to false."),
                    )
                },
                required = listOf("from", "to"),
            ),
        )
        add(
            tool(
                name = "delete_file",
                description = "Delete a file after backing it up to .koan/backup. Requires " +
                    "confirm=true. Directories and .koan files are refused.",
                properties = buildJsonObject {
                    put("path", prop("string", "File path relative to the project root."))
                    put("confirm", prop("boolean", "Must be true to actually delete."))
                },
                required = listOf("path", "confirm"),
            ),
        )
        add(
            tool(
                name = "view_image",
                description = "Check that a project image is readable and return its " +
                    "dimensions, size, and MIME type. Supported: .png, .jpg, .jpeg, .webp. " +
                    "The app attaches the actual bytes; this tool only confirms the file.",
                properties = buildJsonObject {
                    put("path", prop("string", "Image path relative to the project root."))
                },
                required = listOf("path"),
            ),
        )
        if (python != null) {
            add(
                tool(
                    name = "run_python",
                    description = "Run Python 3 with sympy and mpmath on this phone and return " +
                        "its output. Use it for every non-trivial calculation: solving " +
                        "equations, calculus, linear algebra, number theory, statistics, " +
                        "cryptography arithmetic, and verifying a result you already have. " +
                        "The namespace persists per session, so a variable defined in one " +
                        "call is still there in the next; pass session=\"new\" to start " +
                        "clean. Working directory is the project folder. Output over 32 000 " +
                        "characters is written to output.txt instead of being cut. " +
                        "Always print the answer.",
                    properties = buildJsonObject {
                        put("code", prop("string", "Python source to execute. Print results."))
                        put(
                            "timeout_s",
                            prop("integer", "Seconds before the run is stopped, 1-300. Defaults to 60."),
                        )
                        put(
                            "session",
                            prop(
                                "string",
                                "Namespace name; reuse it to keep variables between calls. " +
                                    "\"new\" starts a fresh one.",
                            ),
                        )
                    },
                    required = listOf("code"),
                ),
            )
        }
        add(createDocxTool())
        add(createPdfTool())
        add(readDocumentTool())
        if (web?.hasFetcher == true) add(fetchUrlTool())
        if (web?.hasSearch == true) add(webSearchTool())
    }

    suspend fun execute(name: String, argumentsJson: String, root: File): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            when (name) {
                "list_files" -> listFiles(argumentsJson, root)
                "read_file" -> readFile(argumentsJson, root)
                "write_file" -> writeFile(argumentsJson, root)
                "edit_file" -> editFile(argumentsJson, root)
                "search_files" -> searchFiles(argumentsJson, root)
                "stat_file" -> statFile(argumentsJson, root)
                "move_file" -> moveFile(argumentsJson, root)
                "copy_file" -> copyFile(argumentsJson, root)
                "delete_file" -> deleteFile(argumentsJson, root)
                "view_image" -> viewImage(argumentsJson, root)
                "run_python" -> runPython(argumentsJson, root)
                "create_docx" -> createDocx(argumentsJson, root)
                "create_pdf" -> createPdf(argumentsJson, root)
                "read_document" -> readDocument(argumentsJson, root)
                "fetch_url" -> fetchUrl(argumentsJson)
                "web_search" -> webSearch(argumentsJson)
                else -> ToolResult(false, "ERROR: unknown tool \"$name\"")
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            ToolResult(false, "ERROR: ${error.message ?: error::class.simpleName}")
        }
    }

    private suspend fun runPython(args: String, root: File): ToolResult {
        val executor = python ?: return ToolResult(false, "ERROR: Python is not available")
        val obj = parseArgs(args)
        val code = obj["code"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: code is required")
        if (code.length > MAX_PYTHON_CHARS) {
            return ToolResult(false, "ERROR: code is larger than ${MAX_PYTHON_CHARS / 1024} KB")
        }
        val timeout = (obj["timeout_s"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 60)
            .coerceIn(1, 300)

        val workdir = File(root, ".koan/tmp/${System.currentTimeMillis()}-${code.hashCode()}")
        workdir.mkdirs()
        val before = workdir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(workdir).invariantSeparatorsPath }
            .toSet()

        val session = obj["session"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { "default" }
        // cwd is the project, not the scratch folder: the model asked to work with project
        // files, and a relative path in its code should mean what the user sees.
        val result = executor.run(code, workdir, timeout, cwd = root, session = session)

        val created = workdir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(workdir).invariantSeparatorsPath }
            .filter { it !in before && !it.endsWith(".pyc") && !it.startsWith("__pycache__") }
            .toList()

        val text = buildString {
            append(result.output.ifBlank { "(no output)" })
            if (created.isNotEmpty()) {
                append("\n\n[files in the scratch folder]\n")
                append(created.joinToString("\n"))
            }
            append("\n\n[${result.durationMs} ms]")
        }
        return ToolResult(result.ok, text.take(MAX_OUTPUT_CHARS))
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
        val numbered = obj["numbered"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true
        val lines = file.readLines()
        val selected = lines.drop(offset - 1).take(limit)
        if (selected.isEmpty()) return ToolResult(true, "(no lines in range)")

        val text = buildString {
            selected.forEachIndexed { index, line ->
                if (numbered) append(offset + index).append(": ")
                append(line).append('\n')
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
        val encoding = obj["encoding"]?.jsonPrimitive?.contentOrNull
            ?.trim()?.lowercase(Locale.ROOT).orEmpty().ifBlank { "utf8" }
        if (isInternalPath(path)) {
            return ToolResult(false, "ERROR: $path is reserved for the agent; write elsewhere")
        }

        val bytes: ByteArray
        when (encoding) {
            "utf8" -> {
                val text = content.toByteArray(Charsets.UTF_8)
                if (content.length > MAX_WRITE_CHARS) {
                    return ToolResult(
                        false,
                        "ERROR: content is ${ProjectFiles.formatSize(text.size.toLong())}, " +
                            "larger than ${MAX_WRITE_CHARS / 1024} KB",
                    )
                }
                bytes = text
            }
            "base64" -> {
                val decoded = runCatching {
                    Base64.getDecoder().decode(content.filterNot { it.isWhitespace() })
                }.getOrElse {
                    return ToolResult(false, "ERROR: content is not valid base64")
                }
                if (decoded.size > MAX_WRITE_BYTES) {
                    return ToolResult(
                        false,
                        "ERROR: decoded content is ${ProjectFiles.formatSize(decoded.size.toLong())}, " +
                            "larger than ${MAX_WRITE_BYTES / (1024 * 1024)} MB",
                    )
                }
                bytes = decoded
            }
            else -> return ToolResult(false, "ERROR: encoding must be utf8 or base64")
        }

        val file = PathGuard.resolve(root, path)
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")
        file.parentFile?.mkdirs()
        backupExisting(file, root)
        file.writeBytes(bytes)
        return ToolResult(true, "Wrote ${bytes.size} bytes to $path")
    }

    /** Replaces an exact snippet; refuses when it is ambiguous and `replace_all` is false. */
    private fun editFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val oldString = obj["old_string"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: old_string is required")
        val newString = obj["new_string"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: new_string is required")
        if (oldString.isEmpty()) {
            return ToolResult(false, "ERROR: old_string must not be empty")
        }
        val replaceAll = obj["replace_all"]?.jsonPrimitive?.contentOrNull
            ?.toBooleanStrictOrNull() ?: false
        if (isInternalPath(path)) {
            return ToolResult(false, "ERROR: $path is reserved for the agent; edit elsewhere")
        }

        val file = PathGuard.resolve(root, path)
        if (!file.exists()) return ToolResult(false, "ERROR: $path does not exist")
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")

        val text = file.readText(Charsets.UTF_8)
        val occurrences = countOccurrences(text, oldString)
        if (occurrences == 0) {
            return ToolResult(false, "ERROR: old_string not found in $path")
        }
        if (occurrences > 1 && !replaceAll) {
            return ToolResult(
                false,
                "ERROR: old_string appears $occurrences times; pass replace_all=true " +
                    "or a longer snippet",
            )
        }
        val updated = if (replaceAll) {
            text.replace(oldString, newString)
        } else {
            text.replaceFirst(oldString, newString)
        }
        if (updated.length > MAX_WRITE_CHARS) {
            return ToolResult(
                false,
                "ERROR: resulting content is larger than ${MAX_WRITE_CHARS / 1024} KB",
            )
        }

        backupExisting(file, root)
        file.writeText(updated, Charsets.UTF_8)
        return ToolResult(true, "Replaced $occurrences occurrence(s) in $path")
    }

    private fun countOccurrences(text: String, needle: String): Int {
        var count = 0
        var index = text.indexOf(needle)
        while (index >= 0) {
            count++
            index = text.indexOf(needle, index + needle.length)
        }
        return count
    }

    /**
     * Line-by-line regex search. `include` is a simple glob (`*`, `?`) on the file name;
     * binary files are skipped instead of flooding the output with mojibake.
     */
    private fun searchFiles(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val pattern = obj["pattern"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: pattern is required")
        if (pattern.isEmpty()) return ToolResult(false, "ERROR: pattern is required")
        val regex = runCatching { Regex(pattern) }.getOrElse { error ->
            return ToolResult(
                false,
                "ERROR: invalid regex \"$pattern\": ${error.message ?: "could not parse"}",
            )
        }

        val path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "." }
        val start = PathGuard.resolve(root, path)
        if (!start.exists()) return ToolResult(false, "ERROR: $path does not exist")
        val maxResults = (obj["max_results"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 50)
            .coerceIn(1, 200)
        val include = obj["include"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val includeRegex = if (include.isEmpty()) {
            null
        } else {
            Regex(globToRegex(include), RegexOption.IGNORE_CASE)
        }

        val base = root.canonicalFile
        val files = if (start.isFile) {
            sequenceOf(start)
        } else {
            start.walkTopDown()
                .onEnter { it.name != INTERNAL_DIR }
                .filter { it.isFile }
        }

        val output = StringBuilder()
        var count = 0
        for (file in files) {
            if (count >= maxResults || output.length >= MAX_OUTPUT_CHARS) break
            if (includeRegex != null && !includeRegex.matches(file.name)) continue
            if (hasZeroByte(file)) continue
            val relative = runCatching { file.relativeTo(base).invariantSeparatorsPath }
                .getOrNull() ?: continue
            val reader = runCatching { file.bufferedReader() }.getOrNull() ?: continue
            reader.useLines { lines ->
                var lineNumber = 0
                for (line in lines) {
                    lineNumber++
                    if (count >= maxResults || output.length >= MAX_OUTPUT_CHARS) {
                        return@useLines
                    }
                    if (!regex.containsMatchIn(line)) continue
                    output.append(relative).append(':').append(lineNumber).append(": ")
                        .append(line.take(MAX_SEARCH_LINE_CHARS)).append('\n')
                    count++
                }
            }
        }
        return ToolResult(
            true,
            output.toString().take(MAX_OUTPUT_CHARS).ifBlank { "(no matches)" },
        )
    }

    /** Glob to regex: `*` spans any run of characters, `?` one; everything else literal. */
    private fun globToRegex(glob: String): String = buildString {
        append('^')
        for (character in glob) {
            when (character) {
                '*' -> append(".*")
                '?' -> append('.')
                else -> append(Regex.escape(character.toString()))
            }
        }
        append('$')
    }

    private fun statFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val file = PathGuard.resolve(root, path)
        if (!file.exists()) return ToolResult(false, "ERROR: $path does not exist")

        val modified = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
            .format(java.util.Date(file.lastModified()))
        val text = buildString {
            append("path: ").append(path).append('\n')
            append("size: ").append(file.length()).append(" bytes (")
                .append(ProjectFiles.formatSize(file.length())).append(")\n")
            append("modified: ").append(modified).append('\n')
            append("directory: ").append(if (file.isDirectory) "yes" else "no").append('\n')
            append("binary: ")
                .append(if (!file.isDirectory && hasZeroByte(file)) "yes" else "no")
                .append('\n')
        }
        return ToolResult(true, text)
    }

    /** True when the first [MAX_BINARY_PROBE_BYTES] contain a zero byte. */
    private fun hasZeroByte(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val buffer = ByteArray(MAX_BINARY_PROBE_BYTES)
            val read = input.read(buffer)
            (0 until read).any { buffer[it] == 0.toByte() }
        }
    }.getOrDefault(false)

    private fun moveFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val fromPath = obj["from"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: from is required")
        val toPath = obj["to"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: to is required")
        val overwrite = obj["overwrite"]?.jsonPrimitive?.contentOrNull
            ?.toBooleanStrictOrNull() ?: false
        val from = PathGuard.resolve(root, fromPath)
        val to = PathGuard.resolve(root, toPath)
        if (!from.exists()) return ToolResult(false, "ERROR: $fromPath does not exist")
        if (from.isDirectory) return ToolResult(false, "ERROR: $fromPath is a directory")
        if (isInternalPath(toPath)) {
            return ToolResult(false, "ERROR: $toPath is reserved for the agent")
        }
        if (to.isDirectory) return ToolResult(false, "ERROR: $toPath is a directory")
        if (to.exists() && !overwrite) {
            return ToolResult(false, "ERROR: $toPath already exists; pass overwrite=true")
        }

        to.parentFile?.mkdirs()
        if (to.exists()) backupExisting(to, root)
        if (!from.renameTo(to)) {
            val copied = runCatching { from.copyTo(to, overwrite = true) }.isSuccess
            if (!copied || !from.delete()) {
                return ToolResult(false, "ERROR: could not move $fromPath to $toPath")
            }
        }
        return ToolResult(true, "Moved $fromPath to $toPath")
    }

    private fun copyFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val fromPath = obj["from"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: from is required")
        val toPath = obj["to"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: to is required")
        val overwrite = obj["overwrite"]?.jsonPrimitive?.contentOrNull
            ?.toBooleanStrictOrNull() ?: false
        val from = PathGuard.resolve(root, fromPath)
        val to = PathGuard.resolve(root, toPath)
        if (!from.exists()) return ToolResult(false, "ERROR: $fromPath does not exist")
        if (from.isDirectory) return ToolResult(false, "ERROR: $fromPath is a directory")
        if (isInternalPath(toPath)) {
            return ToolResult(false, "ERROR: $toPath is reserved for the agent")
        }
        if (to.isDirectory) return ToolResult(false, "ERROR: $toPath is a directory")
        if (to.exists() && !overwrite) {
            return ToolResult(false, "ERROR: $toPath already exists; pass overwrite=true")
        }

        to.parentFile?.mkdirs()
        if (to.exists()) backupExisting(to, root)
        val bytes = runCatching { from.copyTo(to, overwrite = true) }.getOrElse { error ->
            return ToolResult(false, "ERROR: could not copy $fromPath: ${error.message}")
        }
        return ToolResult(true, "Copied $fromPath to $toPath (${bytes.length()} bytes)")
    }

    private fun deleteFile(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val confirm = obj["confirm"]?.jsonPrimitive?.contentOrNull
            ?.toBooleanStrictOrNull() ?: false
        if (!confirm) {
            return ToolResult(false, "ERROR: pass confirm=true to delete $path")
        }
        if (isInternalPath(path)) {
            return ToolResult(false, "ERROR: $path is reserved for the agent")
        }

        val file = PathGuard.resolve(root, path)
        if (!file.exists()) return ToolResult(false, "ERROR: $path does not exist")
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")

        backupExisting(file, root)
        if (!file.delete()) return ToolResult(false, "ERROR: could not delete $path")
        return ToolResult(true, "Deleted $path (backup kept in .koan/backup)")
    }

    /**
     * Bounds-only decode: enough to confirm the image is readable without loading pixels.
     * The bytes themselves are attached by the caller.
     */
    private fun viewImage(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val mime = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> return ToolResult(
                false,
                "ERROR: $path is not a supported image; use .png, .jpg, .jpeg, or .webp",
            )
        }

        val file = PathGuard.resolve(root, path)
        if (!file.exists()) return ToolResult(false, "ERROR: $path does not exist")
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return ToolResult(false, "ERROR: $path is not a readable image")
        }
        val sizeKb = String.format(Locale.ROOT, "%.1f", file.length() / 1024.0)
        return ToolResult(
            true,
            "$path: ${bounds.outWidth}x${bounds.outHeight}, $sizeKb KB, $mime",
        )
    }

    /**
     * A model can overwrite a file the user wrote by hand. There is no confirmation
     * dialog in this version, so the previous version is kept and mentioned in the reply.
     */
    private fun backupExisting(file: File, root: File) {
        if (!file.isFile) return
        runCatching {
            val backupDir = File(root, ".koan/backup").apply { mkdirs() }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT)
                .format(java.util.Date())
            file.copyTo(File(backupDir, "$stamp-${file.name}"), overwrite = false)
        }
    }

    /** `.koan` holds scratch files and backups; the model must not write there directly. */
    private fun isInternalPath(path: String): Boolean =
        path.trimStart('.', '/', '\\').startsWith("koan/") || path.startsWith(".koan")

    private fun createDocx(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        if (!path.endsWith(".docx", ignoreCase = true)) {
            return ToolResult(false, "ERROR: path must end with .docx")
        }
        val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty().take(200)
        val blocksJson = obj["blocks"] as? JsonArray
            ?: return ToolResult(false, "ERROR: blocks must be an array")

        val file = PathGuard.resolve(root, path)
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")
        file.parentFile?.mkdirs()

        val blocks = DocBlocks.parse(blocksJson)
        if (blocks.isEmpty()) {
            return ToolResult(false, "ERROR: no usable blocks; each needs a supported type")
        }

        val bytes = DocxWriter { imagePath ->
            runCatching { PathGuard.resolve(root, imagePath) }.getOrNull()
        }.build(title.ifBlank { file.nameWithoutExtension }, blocks)
        backupExisting(file, root)
        file.writeBytes(bytes)
        return ToolResult(
            true,
            "Created $path (${bytes.size / 1024} KB, ${blocks.size} blocks). " +
                "The user can open or save it from the Files screen.",
        )
    }

    /** Same block model as `create_docx`, rendered by the platform PDF writer. */
    private fun createPdf(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        if (!path.endsWith(".pdf", ignoreCase = true)) {
            return ToolResult(false, "ERROR: path must end with .pdf")
        }
        val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty().take(200)
        val blocksJson = obj["blocks"] as? JsonArray
            ?: return ToolResult(false, "ERROR: blocks must be an array")

        val file = PathGuard.resolve(root, path)
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")
        file.parentFile?.mkdirs()

        val blocks = DocBlocks.parse(blocksJson)
        if (blocks.isEmpty()) {
            return ToolResult(false, "ERROR: no usable blocks; each needs a supported type")
        }

        val bytes = runCatching {
            PdfWriter { imagePath ->
                runCatching { PathGuard.resolve(root, imagePath) }.getOrNull()
            }.build(title.ifBlank { file.nameWithoutExtension }, blocks)
        }.getOrElse { error ->
            return ToolResult(false, "ERROR: could not build the PDF: ${error.message}")
        }
        backupExisting(file, root)
        file.writeBytes(bytes)
        return ToolResult(
            true,
            "Created $path (${bytes.size / 1024} KB, ${blocks.size} blocks). " +
                "The user can open or save it from the Files screen.",
        )
    }

    /** Text of a PDF or office document. PDF needs the app context for PDFBox assets. */
    private suspend fun readDocument(args: String, root: File): ToolResult {
        val obj = parseArgs(args)
        val path = obj["path"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: path is required")
        val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension !in DocumentText.supported) {
            return ToolResult(
                false,
                "ERROR: $path is not a supported document; use pdf, docx, xlsx, odt or pptx",
            )
        }
        val file = PathGuard.resolve(root, path)
        if (!file.exists()) return ToolResult(false, "ERROR: $path does not exist")
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")

        val maxChars = (obj["max_chars"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: DocumentText.DEFAULT_MAX_CHARS).coerceIn(1_000, MAX_DOCUMENT_CHARS)
        val (firstPage, lastPage) = pageRange(obj["pages"]?.jsonPrimitive?.contentOrNull)

        val result = if (extension == "pdf") {
            val appContext = context
                ?: return ToolResult(false, "ERROR: PDF reading is unavailable")
            DocumentText.extract(
                context = appContext,
                file = file,
                cacheDir = File(root, ".koan/cache").apply { mkdirs() },
                maxPages = lastPage - firstPage + 1,
                maxChars = maxChars,
                firstPage = firstPage,
            )
        } else {
            DocumentText.extractOffice(file, maxChars)
        }

        return when (result) {
            is DocResult.Text -> {
                if (result.text.isBlank()) {
                    return ToolResult(false, "ERROR: no text found on the requested pages")
                }
                val header = buildString {
                    append("[document] ").append(file.name)
                    if (result.pages != null) {
                        append(" — ").append(result.pages).append(" page(s)")
                        result.totalPages?.let { append(" of ").append(it) }
                    }
                    if (result.truncatedTo != null) {
                        append('\n')
                        if (result.truncatedTo.isBlank()) {
                            append("Text truncated to ").append(maxChars).append(" characters.")
                        } else {
                            append("Text truncated; the full text is in ")
                                .append(result.truncatedTo)
                        }
                    }
                }
                ToolResult(true, (header + "\n\n" + result.text).take(MAX_OUTPUT_CHARS))
            }
            DocResult.NoTextLayer -> ToolResult(
                false,
                "ERROR: ${file.name} has no text layer; this PDF is a scan. OCR reads Latin only.",
            )
            DocResult.Encrypted -> ToolResult(
                false,
                "ERROR: ${file.name} is password-protected and cannot be opened",
            )
            DocResult.Broken -> ToolResult(
                false,
                "ERROR: ${file.name} is damaged and could not be read",
            )
            DocResult.Unsupported -> ToolResult(
                false,
                "ERROR: ${file.name} is not a supported document",
            )
        }
    }

    /** `"3"` reads one page, `"1-20"` a range; anything else falls back to the first 20. */
    private fun pageRange(value: String?): Pair<Int, Int> {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return 1 to DocumentText.DEFAULT_MAX_PAGES
        val parsed = runCatching {
            if (raw.contains('-')) {
                val (start, end) = raw.split('-', limit = 2)
                start.trim().toInt() to end.trim().toInt()
            } else {
                raw.toInt().let { it to it }
            }
        }.getOrNull() ?: return 1 to DocumentText.DEFAULT_MAX_PAGES
        val first = parsed.first.coerceIn(1, MAX_DOC_PAGES)
        val last = parsed.second.coerceIn(first, MAX_DOC_PAGES)
        return first to last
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
    ): WireTool = WireTool(        function = WireToolSpec(
            name = name,
            description = description,
            parameters = buildJsonObject {
                put("type", "object")
                put("properties", properties)
                putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
            },
        ),
    )

    private fun createDocxTool(): WireTool = tool(
        name = "create_docx",
        description = "Create a Word .docx document in the project. Use it when the user asks " +
            "for a document, report, or formatted solution. Blocks are rendered in order: " +
            "heading {level 1-3,text}, paragraph {text,bold,italic}, bullets {items[]}, " +
            "code {text}, table {headers[],rows[][]}, image {path (a project file),width_cm}, " +
            "page_break {}.",
        properties = buildJsonObject {
            put("path", prop("string", "File path relative to the project, must end with .docx."))
            put("title", prop("string", "Document title stored in file properties."))
            put(
                "blocks",
                buildJsonObject {
                    put("type", "array")
                    put("description", "Ordered document blocks. Max 400.")
                    put(
                        "items",
                        buildJsonObject {
                            put("type", "object")
                            put("description", "One block: type plus its fields.")
                        },
                    )
                },
            )
        },
        required = listOf("path", "blocks"),
    )

    private fun createPdfTool(): WireTool = tool(
        name = "create_pdf",
        description = "Create a PDF document in the project. Use it when the user asks for a " +
            "PDF or a print-ready file. The same blocks as create_docx are accepted and " +
            "rendered in order: heading {level 1-3,text}, paragraph {text,bold,italic}, " +
            "bullets {items[]}, code {text}, table {headers[],rows[][]}, image {path " +
            "(a project file),width_cm}, page_break {}. Long content is split across pages.",
        properties = buildJsonObject {
            put("path", prop("string", "File path relative to the project, must end with .pdf."))
            put("title", prop("string", "Document title stored in file properties."))
            put(
                "blocks",
                buildJsonObject {
                    put("type", "array")
                    put("description", "Ordered document blocks. Max 400.")
                    put(
                        "items",
                        buildJsonObject {
                            put("type", "object")
                            put("description", "One block: type plus its fields.")
                        },
                    )
                },
            )
        },
        required = listOf("path", "blocks"),
    )

    private fun readDocumentTool(): WireTool = tool(
        name = "read_document",
        description = "Read the text of a PDF, DOCX, XLSX, ODT or PPTX file in the project. " +
            "Returns the text with page, slide and sheet markers. PDF scans without a text " +
            "layer cannot be read; OCR is Latin-only. Use pages to read part of a long PDF.",
        properties = buildJsonObject {
            put("path", prop("string", "Document path relative to the project root."))
            put(
                "pages",
                prop(
                    "string",
                    "PDF pages: a range like \"1-20\" or one page like \"3\". " +
                        "Defaults to the first 20 pages.",
                ),
            )
            put(
                "max_chars",
                prop(
                    "integer",
                    "Text limit, 1000-${MAX_DOCUMENT_CHARS}. Defaults to " +
                        "${DocumentText.DEFAULT_MAX_CHARS}.",
                ),
            )
        },
        required = listOf("path"),
    )

    private fun fetchUrlTool(): WireTool = tool(
        name = "fetch_url",
        description = "Read one public web page over HTTPS and return its main text. Use it " +
            "when the user gives a link, or when a current fact can be settled by a link " +
            "they named. You cannot browse: one page per call, no cookies, no login. " +
            "Local and private network addresses are blocked.",
        properties = buildJsonObject {
            put("url", prop("string", "Absolute https link. Plain http is upgraded to https."))
            put(
                "max_chars",
                prop("integer", "Text limit, 2000-32000. Defaults to 20000."),
            )
        },
        required = listOf("url"),
    )

    private fun webSearchTool(): WireTool = tool(
        name = "web_search",
        description = "Search the web for keywords and return a short list of links with " +
            "snippets. This is not a browser: open promising results with fetch_url before " +
            "trusting them. Use it when the user asks about something current and gave no link.",
        properties = buildJsonObject {
            put("query", prop("string", "Search keywords."))
            put("limit", prop("integer", "Number of results, 1-10. Defaults to 8."))
        },
        required = listOf("query"),
    )

    private suspend fun fetchUrl(args: String): ToolResult {
        val client = web ?: return ToolResult(false, "ERROR: fetch_url is unavailable")
        val obj = parseArgs(args)
        val url = obj["url"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: url is required")
        val maxChars = obj["max_chars"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        return client.fetch(url, maxChars)
    }

    private suspend fun webSearch(args: String): ToolResult {
        val client = web ?: return ToolResult(false, "ERROR: web_search is unavailable")
        val obj = parseArgs(args)
        val query = obj["query"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: query is required")
        val limit = obj["limit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 8
        return client.search(query, limit)
    }

    private companion object {
        const val MAX_ENTRIES = 400
        const val MAX_READ_BYTES = 256 * 1024L
        const val MAX_OUTPUT_CHARS = 64_000
        const val MAX_WRITE_CHARS = 256 * 1024
        const val MAX_WRITE_BYTES = 10 * 1024 * 1024
        const val MAX_SEARCH_LINE_CHARS = 200
        const val MAX_BINARY_PROBE_BYTES = 8 * 1024
        const val MAX_PYTHON_CHARS = 20_000
        const val MAX_DOCUMENT_CHARS = 60_000
        const val MAX_DOC_PAGES = 100
        const val INTERNAL_DIR = ".koan"
    }
}
