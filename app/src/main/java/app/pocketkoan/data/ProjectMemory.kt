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
 * from a computer, or delete it. The agent reads it at the start of a run and, when it
 * decides something is worth keeping, appends a short note through the save_memory tool.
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
        val doc = MemoryNotes.parse(text)
        if (doc.notes.isEmpty()) {
            // Free-form memory (older files, hand-written prose): keep the newest tail,
            // as before, cutting on a line break so a sentence is not split in half.
            val tail = text.takeLast(LIMIT)
            val firstBreak = tail.indexOf('\n')
            val body = if (firstBreak in 1 until tail.length - 1) tail.substring(firstBreak + 1) else tail
            return Memory.Text(body.trimStart(), truncated = true)
        }
        // Over the window: pinned notes stay first, then the newest ordinary ones.
        val (body, _) = MemoryNotes.promptText(doc, LIMIT)
        return Memory.Text(body.trimStart().take(LIMIT), truncated = true)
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
    @Synchronized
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

    /** Starter text for the memory editor: plain notes, newest at the bottom. */
    fun template(): String = """
        # Project memory

        Notes carried into every chat in this project. The agent adds short dated notes
        when it decides something is worth keeping; you can edit them here.
    """.trimIndent() + "\n"
}
