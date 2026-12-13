package app.pocketkoan.data

import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.DocBlock
import app.pocketkoan.files.StoredAttachment
import app.pocketkoan.files.StoredAttachments
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Assume.assumeTrue
import org.junit.Test

class TranscriptExportTest {

    private val now = LocalDate.of(2026, 12, 6)

    private fun message(
        role: String,
        content: String,
        toolName: String? = null,
        toolCallsJson: String? = null,
        attachmentsJson: String? = null,
    ) = MessageEntity(
        id = "message-$role-${content.length}",
        sessionId = "session",
        role = role,
        content = content,
        toolCallsJson = toolCallsJson,
        toolName = toolName,
        createdAt = 1_766_000_000_000,
        attachmentsJson = attachmentsJson,
    )

    private fun attachmentsJson() = StoredAttachments.encode(
        listOf(
            StoredAttachment("uploads/IMG_1234.jpg", "IMG_1234.jpg", "image/jpeg", 2_048, order = 0),
            StoredAttachment("uploads/report.pdf", "report.pdf", "application/pdf", 4_096, order = 1),
        ),
    )

    @Test
    fun markdownHasTitleMetadataAndRoleHeadersInOrder() {
        val markdown = TranscriptExport.markdown(
            title = "Trip planning",
            projectName = "Pocket Koan",
            messages = listOf(
                message("user", "Where should we go?"),
                message("assistant", "Kyoto in spring."),
            ),
            now = now,
        )

        assertThat(markdown).startsWith("# Trip planning\n\n")
        assertThat(markdown).contains("*Pocket Koan · 2026-12-06 · 2 messages*")
        assertThat(markdown).contains("## You\n\nWhere should we go?")
        assertThat(markdown).contains("## Pocket Koan\n\nKyoto in spring.")
        assertThat(markdown.indexOf("## You")).isLessThan(markdown.indexOf("## Pocket Koan"))
        assertThat(markdown.endsWith("\n")).isTrue()
        assertThat(markdown.endsWith("\n\n")).isFalse()
    }

    @Test
    fun assistantAndToolHeadersMapCorrectlyAndLongToolOutputIsTruncated() {
        val markdown = TranscriptExport.markdown(
            title = "Tools",
            projectName = "Project",
            messages = listOf(
                message("assistant", "**bold** stays verbatim"),
                message("tool", "x".repeat(2_500), toolName = "read_file"),
            ),
            now = now,
        )

        assertThat(markdown).contains("## Pocket Koan\n\n**bold** stays verbatim")
        assertThat(markdown).contains("### Tool: read_file\n\n" + "x".repeat(2_000))
        assertThat(markdown).contains("_[tool output truncated]_")
        assertThat(markdown).doesNotContain("x".repeat(2_001))
    }

    @Test
    fun blankMessagesAreSkippedAndOnlyRenderedOnesAreCounted() {
        val markdown = TranscriptExport.markdown(
            title = "Counted",
            projectName = "Project",
            messages = listOf(
                message("user", "   \n  "),
                message("assistant", ""),
                message("assistant", "", toolCallsJson = """[{"id":"call_1"}]"""),
                message("user", "kept"),
            ),
            now = now,
        )

        assertThat(markdown).contains("· 1 messages*")
        assertThat(markdown).contains("## You\n\nkept")
        assertThat(markdown.split("## You")).hasSize(2)
    }

    @Test
    fun fileNameFollowsTheChatSlugRules() {
        assertThat(TranscriptExport.fileName("Мой чат", "md")).isEqualTo("transcript.md")
        assertThat(TranscriptExport.fileName("Hello, World!!", "md"))
            .isEqualTo("hello-world.md")
        assertThat(TranscriptExport.fileName("A".repeat(100), "pdf"))
            .isEqualTo("a".repeat(40) + ".pdf")
    }

    @Test
    fun blocksUseTheExpectedHeadingsAndCodeBlockType() {
        val blocks = TranscriptExport.blocks(
            title = "Trip",
            messages = listOf(
                message("user", "Hello"),
                message("assistant", "Hi"),
                message("tool", "file body", toolName = "read_file"),
            ),
        )

        assertThat(blocks).containsExactly(
            DocBlock.Heading(1, "Trip"),
            DocBlock.Heading(2, "You"),
            DocBlock.Paragraph("Hello"),
            DocBlock.Heading(2, "Pocket Koan"),
            DocBlock.Paragraph("Hi"),
            DocBlock.Heading(2, "Tool: read_file"),
            DocBlock.Code("file body"),
        ).inOrder()
    }

    @Test
    fun storedAttachmentsRenderReadableLabels() {
        val markdown = TranscriptExport.markdown(
            title = "Photos",
            projectName = "Project",
            messages = listOf(message("user", "Look at this", attachmentsJson = attachmentsJson())),
            now = now,
        )

        assertThat(markdown).contains(
            "## You\n\nLook at this\n\n[Image: IMG_1234.jpg]\n[File: report.pdf]",
        )
    }

    @Test
    fun legacyAttachmentNotesAreReplacedByLabels() {
        val markdown = TranscriptExport.markdown(
            title = "Old chat",
            projectName = "Project",
            messages = listOf(
                message(
                    "user",
                    "Look\n\nAttached image: uploads/IMG_1234.jpg\nAttached file: report.pdf",
                ),
            ),
            now = now,
        )

        assertThat(markdown).contains("[Image: IMG_1234.jpg]")
        assertThat(markdown).contains("[File: report.pdf]")
        assertThat(markdown).doesNotContain("Attached image:")
        assertThat(markdown).doesNotContain("Attached file:")
    }

    @Test
    fun blocksUseTheProvidedLocalizedLabels() {
        val blocks = TranscriptExport.blocks(
            title = "Photos",
            messages = listOf(message("user", "Look", attachmentsJson = attachmentsJson())),
            labels = TranscriptExport.Labels(
                image = "[Bild: %1\$s]",
                file = "[Datei: %1\$s]",
            ),
        )

        val paragraphs = blocks.filterIsInstance<DocBlock.Paragraph>()
        assertThat(paragraphs.single().text)
            .isEqualTo("Look\n\n[Bild: IMG_1234.jpg]\n[Datei: report.pdf]")
    }

    @Test
    fun pdfStartsWithThePdfSignature() {
        val rendered = runCatching {
            TranscriptExport.pdf("Trip", listOf(message("user", "Hello")))
        }
        // Plain JVM tests stub android.graphics.pdf.PdfDocument. The same header is covered
        // on a device by PdfWriterTest; here the assertion runs wherever rendering works.
        assumeTrue("PDF rendering needs an Android runtime", rendered.isSuccess)

        val bytes = rendered.getOrThrow()
        assertThat(String(bytes.copyOfRange(0, 4), Charsets.US_ASCII)).isEqualTo("%PDF")
    }

    @Test
    fun longMessageIsSplitIntoParagraphChunksThatRestoreTheText() {
        val content = (1..45).joinToString("") { number ->
            number.toString().padStart(3, '0') + " " + "y".repeat(995) + "\n"
        }
        assertThat(content).hasLength(45_000)

        val paragraphs = TranscriptExport.blocks(
            title = "Long",
            messages = listOf(message("assistant", content)),
        ).filterIsInstance<DocBlock.Paragraph>()

        assertThat(paragraphs).hasSize(3)
        assertThat(paragraphs.maxOf { it.text.length }).isAtMost(20_000)
        assertThat(paragraphs.joinToString("") { it.text }).isEqualTo(content)
    }
}
