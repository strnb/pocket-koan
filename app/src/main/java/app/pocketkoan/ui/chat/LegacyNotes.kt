package app.pocketkoan.ui.chat

/** Visible text and the technical attachment notes that used to live inside it. */
data class ParsedContent(val text: String, val notes: List<String>)

private const val IMAGE_PREFIX = "Attached image:"
private const val FILE_PREFIX = "Attached file:"

/**
 * Splits the visible text from "Attached image: ..."/"Attached file: ..." lines that old
 * rows carry inside content. Never throws; an unknown string is just text.
 *
 * Old rows look like `<question>` followed by such notes, each separated by a blank line,
 * and a document note may be followed by a fenced excerpt. A fence the user typed is
 * respected: a note-looking line inside it stays visible text.
 */
fun parseLegacyNotes(content: String): ParsedContent {
    if (content.isBlank()) return ParsedContent("", emptyList())
    val lines = content.lines()
    val kept = mutableListOf<String>()
    val notes = mutableListOf<String>()
    var inFence = false
    var index = 0

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            inFence = !inFence
            kept += line
            index++
            continue
        }

        if (!inFence && isNote(trimmed)) {
            notes += trimmed
            index++
            while (index < lines.size && lines[index].isBlank()) index++
            // Only a document note carries an excerpt, and only right after it.
            if (trimmed.startsWith(FILE_PREFIX, ignoreCase = true) &&
                index < lines.size &&
                lines[index].trim().startsWith("```")
            ) {
                index++
                while (index < lines.size && !lines[index].trim().startsWith("```")) index++
                if (index < lines.size) index++
                while (index < lines.size && lines[index].isBlank()) index++
            }
            continue
        }

        kept += line
        index++
    }

    return ParsedContent(kept.joinToString("\n").trim(), notes)
}

private fun isNote(trimmed: String): Boolean =
    trimmed.startsWith(IMAGE_PREFIX, ignoreCase = true) ||
        trimmed.startsWith(FILE_PREFIX, ignoreCase = true)
