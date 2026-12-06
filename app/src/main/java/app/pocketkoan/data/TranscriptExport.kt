package app.pocketkoan.data

import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.DocBlock
import app.pocketkoan.files.PdfWriter
import java.time.LocalDate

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

    /**
     * Builds a Markdown transcript with a title, a project/date/count metadata line and
     * one section per rendered message. Blank messages are skipped and do not count.
     */
    fun markdown(
        title: String,
        projectName: String,
        messages: List<MessageEntity>,
        now: LocalDate = LocalDate.now(),
    ): String {
        val sections = messages.mapNotNull { message ->
            val label = label(message) ?: return@mapNotNull null
            if (message.content.isBlank()) return@mapNotNull null
            val body = if (message.role == "tool" && message.content.length > MAX_TOOL_CHARS) {
                message.content.take(MAX_TOOL_CHARS) + TRUNCATED
            } else {
                message.content
            }
            val hashes = if (message.role == "tool") "###" else "##"
            "$hashes $label\n\n$body"
        }
        return buildString {
            append("# ").append(title).append("\n\n")
            append("_").append(projectName).append(" · ").append(now).append(" · ")
                .append(sections.size).append(" messages_")
            sections.forEach { section -> append("\n\n").append(section) }
        }.trimEnd() + "\n"
    }

    /**
     * Shapes the same transcript for [PdfWriter]. Messages longer than 20 000 characters
     * are split into consecutive blocks on line boundaries, so the layout engine never
     * receives one absurd paragraph.
     */
    fun blocks(title: String, messages: List<MessageEntity>): List<DocBlock> = buildList {
        add(DocBlock.Heading(1, title))
        messages.forEach { message ->
            val label = label(message) ?: return@forEach
            if (message.content.isBlank()) return@forEach
            add(DocBlock.Heading(2, label))
            val code = message.role == "tool"
            chunks(message.content).forEach { chunk ->
                add(if (code) DocBlock.Code(chunk) else DocBlock.Paragraph(chunk))
            }
        }
    }

    /**
     * Renders the transcript to PDF bytes. Transcripts carry no images, so the writer's
     * image lookup always returns null.
     */
    fun pdf(title: String, messages: List<MessageEntity>): ByteArray =
        PdfWriter { null }.build(title, blocks(title, messages))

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
