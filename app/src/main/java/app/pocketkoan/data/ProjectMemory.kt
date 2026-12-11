package app.pocketkoan.data

import java.io.File

/** What a chat gets from the project's memory file, and why it might get nothing. */
sealed interface Memory {
    data class Text(val body: String, val truncated: Boolean) : Memory
    data object Empty : Memory
    data object Missing : Memory
    data object Disabled : Memory
}

/**
 * The project's long-term notes, one Markdown file per project.
 *
 * It is a normal project file, not a database: the user can open it, edit it, copy it
 * from a computer, or delete it. The agent reads it at the start of a run and appends
 * a short summary when the user asks for one.
 */
object ProjectMemory {

    const val FILE_NAME = "MEMORY.md"

    /**
     * The file is trimmed from the top, not the bottom: a journal grows at the end, and
     * losing the newest entries is exactly what makes memory useless. The cut is moved to
     * the next line break so a sentence is not split in half.
     */
    const val LIMIT = 8_000

    fun file(root: File): File = File(root, FILE_NAME)

    fun read(root: File, enabled: Boolean): Memory {
        if (!enabled) return Memory.Disabled
        val file = file(root)
        if (!file.isFile) return Memory.Missing
        val text = runCatching { file.readText() }.getOrNull()
            ?.replace("\r\n", "\n")
            ?.replace('\r', '\n')
            ?.trim()
            ?: return Memory.Missing
        if (text.isEmpty()) return Memory.Empty
        if (text.length <= LIMIT) return Memory.Text(text, truncated = false)
        val tail = text.takeLast(LIMIT)
        // Drop the half line the window starts in.
        val firstBreak = tail.indexOf('\n')
        val body = if (firstBreak in 1 until tail.length - 1) tail.substring(firstBreak + 1) else tail
        return Memory.Text(body.trimStart(), truncated = true)
    }

    /**
     * The whole file, for the editor. [read] deliberately returns only the tail the prompt
     * uses; saving that tail back would delete every older note.
     */
    fun readFull(root: File): String? = runCatching {
        val file = file(root)
        if (!file.isFile) return null
        file.readText().replace("\r\n", "\n").replace('\r', '\n')
    }.getOrNull()

    fun modifiedAt(root: File): Long = file(root).lastModified()

    /**
     * Writes atomically: a crash mid-write must not leave a truncated memory file, because
     * the previous version is the only copy of the user's notes. Returns false only when
     * the new content did not reach the file; in that case the backup is put back.
     */
    fun write(root: File, text: String, backupDir: File): Boolean = runCatching {
        root.mkdirs()
        val target = file(root)
        val backup = File(backupDir, "$FILE_NAME.bak")
        if (target.isFile) {
            backupDir.mkdirs()
            target.copyTo(backup, overwrite = true)
        }
        val temp = File(root, "$FILE_NAME.tmp")
        temp.writeText(text.replace("\r\n", "\n"))
        // Some storage refuses to rename over an existing file.
        val renamed = temp.renameTo(target) || run {
            target.delete()
            temp.renameTo(target)
        }
        if (!renamed) {
            // Never report success when the file is gone: put the old copy back.
            backup.takeIf { it.isFile }?.copyTo(target, overwrite = true)
        }
        renamed
    }.getOrDefault(false)

    /** A skeleton with the sections the prompt asks the agent to keep. */
    fun template(): String = """
        # Project memory

        Notes carried into every chat in this project. Keep it short: five lines per entry,
        newest at the bottom.

        ## What is done

        ## What is next

        ## Open questions
    """.trimIndent() + "\n"
}
