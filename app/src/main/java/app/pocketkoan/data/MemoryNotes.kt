package app.pocketkoan.data

import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

/**
 * One note line of MEMORY.md. [lineIndex] is the 0-based position in [MemoryDoc.lines];
 * [date] is "YYYY-MM-DD" as written, [text] is trimmed, [pinned] means the `[pin] ` marker was present.
 */
data class MemoryNote(
    val lineIndex: Int,
    val date: String,
    val text: String,
    val pinned: Boolean,
)

/** Parsed MEMORY.md. [lines] is the source of truth for the file; [notes] only points into it. */
data class MemoryDoc(
    val lines: List<String>,
    val notes: List<MemoryNote>,
)

object MemoryNotes {

    private val NOTE_LINE = Regex("^- (\\[pin\\] )?(\\d{4}-\\d{2}-\\d{2}): (.*)$")
    private val WHITESPACE = Regex("\\s+")
    private const val TRAILING_PUNCTUATION = ".,;!?:-\u2013\u2014"

    /** Headings, blank lines and hand-written prose are not notes and stay in [MemoryDoc.lines] verbatim. */
    fun parse(text: String): MemoryDoc =
        parseLines(text.replace("\r\n", "\n").replace('\r', '\n').split('\n'))

    fun render(doc: MemoryDoc): String = doc.lines.joinToString("\n")

    /** Key for spotting the same note retyped with different case, spacing or trailing punctuation. */
    fun normalizeForDedupe(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace(WHITESPACE, " ")
            .trim()
            .trimEnd { it in TRAILING_PUNCTUATION || it.isWhitespace() }

    fun isDuplicate(doc: MemoryDoc, text: String): Boolean {
        val key = normalizeForDedupe(text)
        return doc.notes.any { normalizeForDedupe(it.text) == key }
    }

    fun addNote(
        doc: MemoryDoc,
        text: String,
        date: String,
        pinned: Boolean = false,
        maxChars: Int = 2000,
    ): MemoryDoc {
        val clean = validateNote(text, maxChars)
        if (isDuplicate(doc, clean)) return doc
        // Insert before the trailing empty line so a file ending in a newline keeps it.
        val insertAt = if (doc.lines.lastOrNull() == "") doc.lines.lastIndex else doc.lines.size
        val lines = doc.lines.toMutableList().also { it.add(insertAt, noteLine(date, clean, pinned)) }
        return parseLines(lines)
    }

    fun togglePin(doc: MemoryDoc, noteIndex: Int): MemoryDoc {
        val note = doc.notes.getOrNull(noteIndex) ?: return doc
        return replaceLine(doc, note.lineIndex, noteLine(note.date, note.text, !note.pinned))
    }

    fun updateNote(doc: MemoryDoc, noteIndex: Int, text: String, maxChars: Int = 2000): MemoryDoc {
        val note = doc.notes.getOrNull(noteIndex) ?: return doc
        val clean = validateNote(text, maxChars)
        return replaceLine(doc, note.lineIndex, noteLine(note.date, clean, note.pinned))
    }

    fun deleteNote(doc: MemoryDoc, noteIndex: Int): MemoryDoc {
        val note = doc.notes.getOrNull(noteIndex) ?: return doc
        if (note.lineIndex !in doc.lines.indices) return doc
        return parseLines(doc.lines.toMutableList().also { it.removeAt(note.lineIndex) })
    }

    /**
     * Prompt-ready text. If the whole file fits in [maxChars], returns [render] of it unchanged
     * and false. Otherwise returns trimmed, non-blank manual lines first (only when the whole
     * header fits), then kept pinned notes in file order, then kept unpinned notes in file order,
     * joined by "\n", and true.
     */
    fun promptText(doc: MemoryDoc, maxChars: Int): Pair<String, Boolean> {
        val full = render(doc)
        if (full.length <= maxChars) return full to false
        val noteLines = doc.notes.map { it.lineIndex }.toSet()
        val header = doc.lines
            .filterIndexed { index, line -> index !in noteLines && line.isNotBlank() }
            .joinToString("\n") { it.trim() }
            .ifEmpty { null }
        return fit(doc, maxChars, header).joinToString("\n") to true
    }

    /** Older than [staleDays] days, counting only plain notes with a real calendar date. */
    fun isStale(date: String, pinned: Boolean, today: LocalDate, staleDays: Long = 60): Boolean {
        if (pinned) return false
        return try {
            LocalDate.parse(date).plusDays(staleDays).isBefore(today)
        } catch (_: DateTimeException) {
            false
        }
    }

    /**
     * Shared budget: every kept piece pays its characters plus one newline, and the last
     * newline is simply not emitted. Priority is pinned, optional header as one block, unpinned.
     */
    private fun fit(doc: MemoryDoc, maxChars: Int, header: String?): List<String> {
        val capacity = maxChars + 1L
        var used = 0L

        val keptPinned = mutableListOf<MemoryNote>()
        for (note in doc.notes.filter { it.pinned }.asReversed()) {
            val cost = noteLine(note.date, note.text, true).length + 1L
            if (used + cost <= capacity) {
                keptPinned += note
                used += cost
            }
        }
        keptPinned.reverse()

        val headerText = header?.takeIf { used + it.length + 1L <= capacity }
        if (headerText != null) used += headerText.length + 1L

        val keptUnpinned = mutableListOf<MemoryNote>()
        for (note in doc.notes.filterNot { it.pinned }.asReversed()) {
            val cost = noteLine(note.date, note.text, false).length + 1L
            if (used + cost <= capacity) {
                keptUnpinned += note
                used += cost
            }
        }
        keptUnpinned.reverse()

        return buildList {
            if (headerText != null) add(headerText)
            keptPinned.forEach { add(noteLine(it.date, it.text, true)) }
            keptUnpinned.forEach { add(noteLine(it.date, it.text, false)) }
        }
    }

    private fun parseLines(lines: List<String>): MemoryDoc {
        val notes = lines.mapIndexedNotNull { index, line ->
            val match = NOTE_LINE.matchEntire(line) ?: return@mapIndexedNotNull null
            MemoryNote(
                lineIndex = index,
                date = match.groupValues[2],
                text = match.groupValues[3].trim(),
                pinned = match.groupValues[1].isNotEmpty(),
            )
        }
        return MemoryDoc(lines, notes)
    }

    private fun validateNote(text: String, maxChars: Int): String {
        val clean = text.replace(WHITESPACE, " ").trim()
        require(clean.isNotEmpty()) { "Note text is blank" }
        require(clean.length <= maxChars) { "Note is longer than $maxChars characters" }
        return clean
    }

    private fun noteLine(date: String, text: String, pinned: Boolean): String =
        "- " + (if (pinned) "[pin] " else "") + "$date: $text"

    private fun replaceLine(doc: MemoryDoc, lineIndex: Int, line: String): MemoryDoc {
        if (lineIndex !in doc.lines.indices) return doc
        return parseLines(doc.lines.toMutableList().also { it[lineIndex] = line })
    }
}
