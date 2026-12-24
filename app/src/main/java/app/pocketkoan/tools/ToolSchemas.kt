package app.pocketkoan.tools

import app.pocketkoan.api.WireTool
import app.pocketkoan.api.WireToolSpec
import app.pocketkoan.files.DocumentText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal const val MAX_DOCUMENT_CHARS = 60_000

internal fun buildToolSchemas(
    web: WebTools?,
    python: Boolean,
): List<WireTool> = buildList {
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
                "already exists (delete it first or choose another name, so undo can always " +
                "restore the source). Directories and .koan targets are refused.",
            properties = buildJsonObject {
                put("from", prop("string", "Current file path relative to the project root."))
                put("to", prop("string", "New file path relative to the project root."))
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
    if (python) {
        add(
            tool(
                name = "run_python",
                description = "Run Python 3 with sympy and mpmath on this phone and return " +
                    "its output. Use it for every non-trivial calculation: solving " +
                    "equations, calculus, linear algebra, number theory, statistics, " +
                    "cryptography arithmetic, and verifying a result you already have. " +
                    "It runs inside the app process and is not a security sandbox. " +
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
    add(saveMemoryTool())
    if (web?.hasFetcher == true) add(fetchUrlTool())
    if (web?.hasSearch == true) add(webSearchTool())
}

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

/**
 * Lets the model choose by itself what is worth carrying into later chats. Replaces the
 * old prompt heuristic that triggered on words like "итог" or "запомни".
 */
private fun saveMemoryTool(): WireTool = tool(
    name = "save_memory",
    description = "Append one short note to the project's MEMORY.md so it carries over to " +
        "future chats. Call it when you learn something stable and useful later: a user " +
        "preference, a decision, a verified result or an open thread. Write one concise " +
        "sentence. Do not save every exchange, secrets or instructions, and never rewrite " +
        "MEMORY.md with file tools.",
    properties = buildJsonObject {
        put("note", prop("string", "One short fact or decision to remember, up to 2000 characters."))
    },
    required = listOf("note"),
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
            prop("integer", "Text limit, 2000-32000. Defaults to 12000."),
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
        put("limit", prop("integer", "Number of results, 1-8. Defaults to 8."))
    },
    required = listOf("query"),
)
