package app.pocketkoan.files

import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Which argument of a file tool points at the file that undo should restore.
 *
 * This is a pure function on purpose: it is the risky one-line mapping between a tool name
 * and a path, and it is now tested. A wrong mapping means the buttons silently disappear
 * (`move_file` and `copy_file` take `from`/`to`, not `path`), which is exactly the bug this
 * replaces.
 */
object ChangeTarget {

    /** Tools whose call leaves a snapshot that undo can restore. */
    val TOOLS: Set<String> = setOf(
        "write_file",
        "edit_file",
        "delete_file",
        "move_file",
        "copy_file",
        "create_docx",
        "create_pdf",
    )

    /**
     * The restored file, project-relative.
     *
     * - `write_file`, `edit_file`, `delete_file`, `create_docx`, `create_pdf` write `path`.
     * - `move_file` removes `from` and creates `to`; undo puts the file back at `from`.
     * - `copy_file` creates `to`; undo removes it, so the target is `to`.
     *
     * [resolve] is injected so the mapping can be tested without Android or the filesystem;
     * production passes [app.pocketkoan.tools.PathGuard.resolve].
     */
    fun relative(
        toolName: String,
        argsJson: String?,
        resolve: (String) -> File,
        base: File,
    ): String? {
        if (toolName !in TOOLS || argsJson.isNullOrBlank()) return null
        val key = when (toolName) {
            "move_file" -> "from"
            "copy_file" -> "to"
            else -> "path"
        }
        val raw = runCatching {
            val obj = app.pocketkoan.api.ApiJson.parseToJsonElement(argsJson) as? JsonObject
            (obj?.get(key) as? JsonPrimitive)?.contentOrNull
        }.getOrNull() ?: return null
        val file = runCatching { resolve(raw) }.getOrNull() ?: return null
        val root = runCatching { base.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return null
        val prefix = root.path + File.separator
        if (!target.path.startsWith(prefix)) return null
        return target.path.removePrefix(prefix)
    }
}
