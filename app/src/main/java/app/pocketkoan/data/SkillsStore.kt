package app.pocketkoan.data

import java.io.File

/** One reusable instruction the user can drop into the composer. */
data class Skill(
    val id: String,
    val name: String,
    val body: String,
)

/**
 * User skills: small Markdown files in `filesDir/skills`. The name is the first heading or
 * the file name; the body is inserted into the message as text.
 *
 * Skills are plain files on purpose: the user can add one with any file manager, share it
 * between devices, or edit it without an in-app editor.
 */
class SkillsStore(private val root: File) {

    fun list(): List<Skill> {
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.equals("md", ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
            .mapNotNull { file ->
                // Read only what can be used: a stray 50 MB .md would otherwise be loaded
                // whole on a phone just to keep its first 20 000 characters.
                if (file.length() > MAX_SKILL_FILE_BYTES) return@mapNotNull null
                val body = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                    ?: return@mapNotNull null
                val trimmed = body.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                Skill(
                    id = file.nameWithoutExtension,
                    name = displayName(file.nameWithoutExtension, trimmed),
                    body = trimmed.take(MAX_SKILL_CHARS),
                )
            }
    }

    /** Writes a skill under a safe file name; an existing one with the same name is replaced. */
    fun save(name: String, body: String): Skill? {
        val id = safeId(name) ?: return null
        if (body.isBlank()) return null
        runCatching {
            root.mkdirs()
            File(root, "$id.md").writeText(body.trim(), Charsets.UTF_8)
        }.getOrElse { return null }
        return Skill(id, name.trim(), body.trim().take(MAX_SKILL_CHARS))
    }

    fun delete(id: String) {
        val safe = safeId(id) ?: return
        runCatching { File(root, "$safe.md").delete() }
    }

    /** First Markdown heading wins, otherwise the file name with dashes turned into spaces. */
    private fun displayName(fileName: String, body: String): String {
        val heading = body.lineSequence()
            .firstOrNull { it.startsWith("# ") }
            ?.removePrefix("# ")
            ?.trim()
        return heading?.takeIf { it.isNotEmpty() } ?: fileName.replace('-', ' ').replace('_', ' ')
    }

    /** Only letters, digits, dash and underscore: a skill id must never escape the folder. */
    private fun safeId(name: String): String? {
        val id = name.trim()
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "-")
            .trim('-')
            .take(60)
        return id.ifBlank { null }
    }

    private companion object {
        const val MAX_SKILL_CHARS = 20_000
        const val MAX_SKILL_FILE_BYTES = 200_000L
    }
}
