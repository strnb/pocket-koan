package app.pocketkoan.tools

import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireTool
import app.pocketkoan.api.WireToolSpec
import app.pocketkoan.files.DocBlocks
import app.pocketkoan.files.PdfWriter
import app.pocketkoan.files.DocxWriter
import java.io.File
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
                description = "Read a UTF-8 text file from the project with line numbers.",
                properties = buildJsonObject {
                    put("path", prop("string", "File path relative to the project root."))
                    put("offset", prop("integer", "First line, 1-based. Defaults to 1."))
                    put("limit", prop("integer", "Number of lines, max 2000. Defaults to 400."))
                },
                required = listOf("path"),
            ),
        )
        add(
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
        if (python != null) {
            add(
                tool(
                    name = "run_python",
                    description = "Run Python 3 with sympy and mpmath on this phone and return " +
                        "its output. Use it for every non-trivial calculation: solving " +
                        "equations, calculus, linear algebra, number theory, statistics, " +
                        "cryptography arithmetic, and verifying a result you already have. " +
                        "Always print the answer. Files written go to a scratch folder, " +
                        "so use write_file for deliverables.",
                    properties = buildJsonObject {
                        put("code", prop("string", "Python source to execute. Print results."))
                        put(
                            "timeout_s",
                            prop("integer", "Seconds before the run is stopped, 1-60. Defaults to 30."),
                        )
                    },
                    required = listOf("code"),
                ),
            )
        }
        add(createDocxTool())
        add(createPdfTool())
        if (web?.hasFetcher == true) add(fetchUrlTool())
        if (web?.hasSearch == true) add(webSearchTool())
    }

    suspend fun execute(name: String, argumentsJson: String, root: File): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            when (name) {
                "list_files" -> listFiles(argumentsJson, root)
                "read_file" -> readFile(argumentsJson, root)
                "write_file" -> writeFile(argumentsJson, root)
                "run_python" -> runPython(argumentsJson, root)
                "create_docx" -> createDocx(argumentsJson, root)
                "create_pdf" -> createPdf(argumentsJson, root)
                "fetch_url" -> fetchUrl(argumentsJson)
                "web_search" -> webSearch(argumentsJson)
                else -> ToolResult(false, "ERROR: unknown tool \"$name\"")
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            ToolResult(false, "ERROR: ${error.message ?: error::class.simpleName}")
        }
    }

    private suspend fun runPython(args: String, root: File): ToolResult {        val executor = python ?: return ToolResult(false, "ERROR: Python is not available")
        val obj = parseArgs(args)
        val code = obj["code"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult(false, "ERROR: code is required")
        if (code.length > MAX_PYTHON_CHARS) {
            return ToolResult(false, "ERROR: code is larger than ${MAX_PYTHON_CHARS / 1024} KB")
        }
        val timeout = (obj["timeout_s"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 30)
            .coerceIn(1, 60)

        val workdir = File(root, ".koan/tmp/${System.currentTimeMillis()}-${code.hashCode()}")
        workdir.mkdirs()
        val before = workdir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(workdir).invariantSeparatorsPath }
            .toSet()

        val result = executor.run(code, workdir, timeout)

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
        if (isInternalPath(path)) {
            return ToolResult(false, "ERROR: $path is reserved for the agent; write elsewhere")
        }

        val file = PathGuard.resolve(root, path)
        if (file.isDirectory) return ToolResult(false, "ERROR: $path is a directory")
        file.parentFile?.mkdirs()
        backupExisting(file, root)
        file.writeText(content, Charsets.UTF_8)
        return ToolResult(true, "Wrote ${content.toByteArray(Charsets.UTF_8).size} bytes to $path")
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
                    put("description", "Ordered document blocks. Max 200.")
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
                    put("description", "Ordered document blocks. Max 200.")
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
        const val MAX_PYTHON_CHARS = 20_000
    }
}
