package app.pocketkoan.data

import app.pocketkoan.tools.SlashCommand
import app.pocketkoan.tools.SlashCommandRules
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** On-disk shape of `.koan/commands.json`; the version leaves room for later formats. */
@Serializable
private data class CommandsFile(
    val version: Int = 1,
    val commands: List<SlashCommand> = emptyList(),
)

private val CommandsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

// Even 50 commands of 4,000 maximally escaped characters stay under ~1.3 MiB.
private const val MAX_FILE_BYTES = 2L * 1024 * 1024

/**
 * Per-project slash commands in `.koan/commands.json`. The file is user-editable plain JSON
 * and is never shown to the agent. Reads sanitize too, so a hand-edited file only ever
 * yields valid, unique commands.
 */
class CommandStore(private val dir: File) {

    /** Valid commands in file order, capped at [SlashCommandRules.MAX_COMMANDS]; empty if unreadable. */
    fun load(): List<SlashCommand> = synchronized(LOCK) {
        val file = file()
        if (!file.isFile || file.length() > MAX_FILE_BYTES) return emptyList()
        val parsed = runCatching {
            CommandsJson.decodeFromString(CommandsFile.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull() ?: return emptyList()
        sanitize(parsed.commands)
    }

    /**
     * Sanitizes [commands] and writes them atomically via `commands.json.tmp` + rename.
     * Returns false if the new content did not reach the file; the previous file is kept
     * (or put back) in that case, and no temp file is left behind.
     */
    fun save(commands: List<SlashCommand>): Boolean = synchronized(LOCK) {
        val target = file()
        val folder = target.parentFile ?: return false
        val temp = File(folder, TEMP_NAME)
        val saved = runCatching {
            folder.mkdirs()
            val previous = if (target.isFile) runCatching { target.readBytes() }.getOrNull() else null
            val payload = CommandsJson.encodeToString(
                CommandsFile.serializer(),
                CommandsFile(commands = sanitize(commands)),
            )
            temp.writeText(payload, Charsets.UTF_8)
            // Some storage refuses to rename over an existing file.
            val renamed = temp.renameTo(target) || run {
                target.delete()
                temp.renameTo(target)
            }
            if (!renamed && previous != null && !target.exists()) {
                runCatching { target.writeBytes(previous) }
            }
            renamed
        }.getOrDefault(false)
        if (!saved) runCatching { temp.delete() }
        saved
    }

    fun file(): File = File(File(dir, DIR_NAME), FILE_NAME)

    /** Normalizes names, drops invalid entries, keeps the first of duplicate names, caps the list. */
    private fun sanitize(commands: List<SlashCommand>): List<SlashCommand> {
        val seen = HashSet<String>()
        val result = ArrayList<SlashCommand>()
        for (command in commands) {
            if (result.size >= SlashCommandRules.MAX_COMMANDS) break
            val normalized = command.copy(name = SlashCommandRules.normalizeName(command.name))
            if (!SlashCommandRules.validate(normalized).ok) continue
            if (!seen.add(normalized.name)) continue
            result += normalized
        }
        return result
    }

    private companion object {
        const val DIR_NAME = ".koan"
        const val FILE_NAME = "commands.json"
        const val TEMP_NAME = "commands.json.tmp"
        val LOCK = Any()
    }
}
