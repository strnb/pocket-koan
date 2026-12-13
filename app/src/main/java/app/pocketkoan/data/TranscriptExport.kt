package app.pocketkoan.data

import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.DocBlock
import app.pocketkoan.files.PdfWriter
import app.pocketkoan.files.StoredAttachment
import app.pocketkoan.files.StoredAttachments
import java.time.LocalDate
import java.util.Locale

/**
 * Renders a stored chat as a human-readable transcript.
 *
 * Markdown is the canonical form: the assistant's own Markdown is kept verbatim. The PDF
 * form reuses [DocBlock] and [PdfWriter], so transcripts and documents share one layout
 * engine. No Android APIs are touched here except when [pdf] actually renders.
 */
object TranscriptExport {

    /** Tool output longer than this is cut in Markdown so one call cannot flood the file. */
    private const val MAX_TOOL_CHARS = 2_000

    /** Largest block handed to the PDF layout engine before it is split on line boundaries. */
    private const val MAX_PDF_CHARS = 20_000

    private const val TRUNCATED = "\n\n_[tool output truncated]_"

    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")

    private val LEGACY_IMAGE = Regex("\\s*Attached image:\\s*(.+)", RegexOption.IGNORE_CASE)
    private val LEGACY_FILE = Regex("\\s*Attached file:\\s*(.+)", RegexOption.IGNORE_CASE)

    /**
     * Localized attachment lines. Defaults are English so plain JVM code and tests need
     * no Android resources; the UI passes the translated patterns.
     */
    data class Labels(
        val image: String = "[Image: %1\$s]",
        val file: String = "[File: %1\$s]",
    ) {
        fun text(attachment: StoredAttachment): String = text(attachment.isImage, attachment.name)

        fun text(isImage: Boolean, name: String): String =
            String.format(Locale.ROOT, if (isImage) image else file, name)
    }

    /**
     * Builds a Markdown transcript with a title, a project/date/count metadata line and
     * one section per rendered message. Blank messages are skipped and do not count.
     */
    fun markdown(
        title: String,
        projectName: String,
        messages: List<MessageEntity>,
        now: LocalDate = LocalDate.now(),
        labels: Labels = Labels(),
    ): String {
        val sections = messages.mapNotNull { message ->
            val label = label(message) ?: return@mapNotNull null
            val body = body(message, labels)
            if (body.isBlank()) return@mapNotNull null
            val rendered = if (message.role == "tool" && body.length > MAX_TOOL_CHARS) {
                body.take(MAX_TOOL_CHARS) + TRUNCATED
            } else {
                body
            }
            val hashes = if (message.role == "tool") "###" else "##"
            "$hashes $label\n\n$rendered"
        }
        return buildString {
            append("# ").append(title).append("\n\n")
            append("*").append(projectName).append(" · ").append(now).append(" · ")
                .append(sections.size).append(" messages*")
            sections.forEach { section -> append("\n\n").append(section) }
        }.trimEnd() + "\n"
    }

    /**
     * Shapes the same transcript for [PdfWriter]. Messages longer than 20 000 characters
     * are split into consecutive blocks on line boundaries, so the layout engine never
     * receives one absurd paragraph.
     */
    fun blocks(
        title: String,
        messages: List<MessageEntity>,
        labels: Labels = Labels(),
    ): List<DocBlock> = buildList {
        add(DocBlock.Heading(1, title))
        messages.forEach { message ->
            val label = label(message) ?: return@forEach
            val body = body(message, labels)
            if (body.isBlank()) return@forEach
            add(DocBlock.Heading(2, label))
            val code = message.role == "tool"
            chunks(body).forEach { chunk ->
                add(if (code) DocBlock.Code(chunk) else DocBlock.Paragraph(chunk))
            }
        }
    }

    /**
     * Renders the transcript to PDF bytes. Transcripts carry no images, so the writer's
     * image lookup always returns null.
     */
    fun pdf(
        title: String,
        messages: List<MessageEntity>,
        labels: Labels = Labels(),
    ): ByteArray =
        PdfWriter { null }.build(title, blocks(title, messages, labels))

    /** Safe file name: lowercase slug of [title] (at most 40 characters) plus [extension]. */
    fun fileName(title: String, extension: String): String {
        val slug = title
            .lowercase()
            .replace(NON_ALPHANUMERIC, "-")
            .trim('-')
            .take(40)
            .trim('-')
            .ifEmpty { "transcript" }
        return "$slug.$extension"
    }

    /**
     * The message text with attachment lines. Stored attachments are authoritative for new
     * rows; older rows still carry "Attached image:" / "Attached file:" notes, which are
     * rewritten to the same readable labels.
     */
    private fun body(message: MessageEntity, labels: Labels): String {
        val stored = StoredAttachments.decode(message.attachmentsJson)
        val hasLegacy = message.content.lineSequence().any { legacyNote(it) != null }
        if (stored.isEmpty() && !hasLegacy) return message.content

        val text = when {
            stored.isNotEmpty() -> message.content.lineSequence()
                .filter { legacyNote(it) == null }
                .joinToString("\n")
                .trimEnd()
            else -> message.content.lineSequence()
                .joinToString("\n") { line ->
                    legacyNote(line)?.let { labels.text(it.first, it.second) } ?: line
                }
        }
        if (stored.isEmpty()) return text

        val attachmentLines = stored.sortedBy { it.order }
            .joinToString("\n") { labels.text(it) }
        return listOf(text, attachmentLines).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** A legacy content note: `true` for an image, plus the file name. */
    private fun legacyNote(line: String): Pair<Boolean, String>? {
        LEGACY_IMAGE.matchEntire(line)?.let { return true to legacyName(it.groupValues[1]) }
        LEGACY_FILE.matchEntire(line)?.let { return false to legacyName(it.groupValues[1]) }
        return null
    }

    private fun legacyName(raw: String): String = raw.trim()
        .substringBefore(" (")
        .substringAfterLast('/')
        .substringAfterLast('\\')

    /** Heading text for a message, or null when the role has no readable name. */
    private fun label(message: MessageEntity): String? = when (message.role) {
        "user" -> "You"
        "assistant" -> "Pocket Koan"
        "tool" -> "Tool: ${message.toolName?.takeIf { it.isNotBlank() } ?: "tool"}"
        else -> message.role.trim()
            .takeIf { it.isNotEmpty() }
            ?.replaceFirstChar { it.uppercaseChar() }
    }

    /** Splits text at line ends where possible; a line longer than the cap is hard-split. */
    private fun chunks(text: String): List<String> {
        if (text.length <= MAX_PDF_CHARS) return listOf(text)
        val result = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + MAX_PDF_CHARS, text.length)
            if (end < text.length) {
                val newline = text.lastIndexOf('\n', end - 1)
                if (newline > start) end = newline + 1
            }
            result += text.substring(start, end)
            start = end
        }
        return result
    }
}
