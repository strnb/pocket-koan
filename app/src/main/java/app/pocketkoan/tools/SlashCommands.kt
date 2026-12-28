package app.pocketkoan.tools

import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * A reusable composer preset, stored in the project's `.koan/commands.json`.
 * [name] is kept without the leading slash, lowercase; [template] may contain `{{args}}`.
 */
@Serializable
data class SlashCommand(
    val name: String,
    val description: String = "",
    val template: String,
)

/** What the user typed after `/`: the command token, its trimmed arguments, and the lowercase name. */
data class CommandTrigger(val name: String, val args: String, val query: String)

/** Result of checking a command before saving; [error] is a user-facing message when not [ok]. */
data class CommandValidation(val ok: Boolean, val error: String? = null)

/** Parsing, matching and validation rules for user-defined slash commands. */
object SlashCommandRules {

    const val MAX_COMMANDS = 50
    const val MAX_NAME = 24
    const val MAX_DESCRIPTION = 120
    const val MAX_TEMPLATE = 4000

    private const val PLACEHOLDER = "{{args}}"

    // \p{L} and \p{N} are Unicode-aware on the JVM, so Cyrillic and other scripts work.
    private val NAME_PATTERN = Regex("[\\p{L}\\p{N}_-]{1,$MAX_NAME}")

    /** Canonical stored form: trimmed, no leading slash, lowercase. Does not validate. */
    fun normalizeName(raw: String): String =
        raw.trim().removePrefix("/").lowercase(Locale.ROOT)

    fun validate(
        command: SlashCommand,
        existingNames: Set<String> = emptySet(),
        editing: String? = null,
    ): CommandValidation {
        val name = normalizeName(command.name)
        if (!NAME_PATTERN.matches(name)) {
            return CommandValidation(false, "Name must be 1-$MAX_NAME letters, digits, '_' or '-'.")
        }
        if (command.description.length > MAX_DESCRIPTION) {
            return CommandValidation(false, "Description must be at most $MAX_DESCRIPTION characters.")
        }
        if (command.template.isBlank()) {
            return CommandValidation(false, "Template cannot be blank.")
        }
        if (command.template.length > MAX_TEMPLATE) {
            return CommandValidation(false, "Template must be at most $MAX_TEMPLATE characters.")
        }
        val editingName = editing?.let { normalizeName(it) }
        if (name != editingName && existingNames.any { normalizeName(it) == name }) {
            return CommandValidation(false, "Command '/$name' already exists.")
        }
        return CommandValidation(true)
    }

    /**
     * Splits text that starts with `/` into the name token, trimmed arguments and a
     * lowercase [CommandTrigger.query]. Bare `/` yields an empty name and arguments so the
     * UI can list every command; any other text without a name, or without a leading `/`,
     * is null. [CommandTrigger.name] keeps the typed case; match it case-insensitively.
     */
    fun trigger(text: String): CommandTrigger? {
        if (!text.startsWith('/')) return null
        val body = text.substring(1)
        val separator = body.indexOfFirst { it.isWhitespace() }
        val name = if (separator < 0) body else body.substring(0, separator)
        if (name.isEmpty()) {
            return if (text == "/") CommandTrigger("", "", "") else null
        }
        val args = if (separator < 0) "" else body.substring(separator + 1).trim()
        return CommandTrigger(name = name, args = args, query = name.lowercase(Locale.ROOT))
    }

    /**
     * Lowercase partial name while the user is still typing the command word, or null once
     * whitespace is typed (the command is chosen) or when the text does not start with `/`.
     * Bare `/` returns an empty query, which matches every command.
     */
    fun activeQuery(text: String): String? {
        if (!text.startsWith('/')) return null
        val body = text.substring(1)
        if (body.any { it.isWhitespace() }) return null
        return body.lowercase(Locale.ROOT)
    }

    /** Commands whose names start with [query], sorted by name. A blank query lists all. */
    fun suggestions(
        commands: List<SlashCommand>,
        query: String,
        limit: Int = 8,
    ): List<SlashCommand> {
        if (limit <= 0) return emptyList()
        val needle = normalizeName(query)
        return commands
            .filter { needle.isEmpty() || normalizeName(it.name).startsWith(needle) }
            .sortedBy { normalizeName(it.name) }
            .take(limit)
    }

    /**
     * Expands the command typed at the start of [text]. Matching ignores case.
     *
     * Every `{{args}}` in the template is replaced literally with the trimmed arguments;
     * with no arguments the placeholders are removed and trailing whitespace is dropped.
     * A template without the placeholder gets a blank line and the arguments appended when
     * there are any. Anything else is returned untouched.
     */
    fun apply(text: String, commands: List<SlashCommand>): String {
        val parsed = trigger(text) ?: return text
        if (parsed.name.isEmpty()) return text
        val command = commands.firstOrNull { normalizeName(it.name) == parsed.query } ?: return text
        val args = parsed.args
        if (command.template.contains(PLACEHOLDER)) {
            val expanded = command.template.replace(PLACEHOLDER, args)
            return if (args.isEmpty()) expanded.trimEnd() else expanded
        }
        return if (args.isEmpty()) command.template else command.template + "\n\n" + args
    }

    /**
     * Text put into the composer when a suggestion is picked: the raw template, with
     * `{{args}}` left in place for the user to replace before sending. Not an expanded
     * message.
     */
    fun insertSuggestion(command: SlashCommand): String = command.template
}
