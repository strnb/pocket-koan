package app.pocketkoan.data

import java.io.File

/**
 * Reads `AGENTS.md` from a project folder: the project's own rules for the agent.
 *
 * The file is user content, so it is capped and never parsed — the text goes into the
 * system prompt as is. A huge file would eat the context window on every single request,
 * so only the first [MAX_CHARS] are kept, cut on a line boundary.
 */
class ProjectRules(private val maxChars: Int = MAX_CHARS) {

    /** Rules for this project, or null when the file is absent or empty. */
    fun read(projectDir: File): String? {
        val file = File(projectDir, FILE_NAME)
        if (!file.isFile) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return trim(text)
    }

    /** Writes rules atomically (temp file + rename), or deletes the file when [text] is blank. */
    fun write(projectDir: File, text: String) {
        val file = File(projectDir, FILE_NAME)
        if (text.isBlank()) {
            runCatching { file.delete() }
            return
        }
        runCatching {
            projectDir.mkdirs()
            val previous = if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
            val temp = File(projectDir, "$FILE_NAME.tmp")
            temp.writeText(text, Charsets.UTF_8)
            // Some storage refuses to rename over an existing file; put the old copy back
            // if the fallback delete+rename also fails, so rules are never lost.
            val renamed = temp.renameTo(file) || run {
                file.delete()
                temp.renameTo(file)
            }
            if (!renamed) {
                runCatching { temp.delete() }
                if (previous != null && !file.exists()) {
                    runCatching { file.writeBytes(previous) }
                }
            }
        }
    }

    private fun trim(text: String): String? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.length <= maxChars) return cleaned
        val cut = cleaned.lastIndexOf('\n', maxChars).takeIf { it > 0 } ?: maxChars
        return cleaned.substring(0, cut).trimEnd() + "\n…"
    }

    companion object {
        const val FILE_NAME = "AGENTS.md"

        /** Roughly 2k tokens: enough for real rules, small enough to send every time. */
        const val MAX_CHARS = 8_000
    }
}
