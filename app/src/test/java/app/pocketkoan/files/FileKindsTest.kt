package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileKindsTest {

    @Test
    fun recognisesDocuments() {
        assertThat(FileKinds.of("report.docx")).isEqualTo(FileKind.DOCUMENT)
        assertThat(FileKinds.of("data.CSV")).isEqualTo(FileKind.DOCUMENT)
        assertThat(FileKinds.of("notes.txt")).isEqualTo(FileKind.DOCUMENT)
    }

    @Test
    fun markdownGetsItsOwnKindSoItCanBeRendered() {
        // A .md file used to be plain text; it now opens in the Markdown reader.
        assertThat(FileKinds.of("notes.md")).isEqualTo(FileKind.MARKDOWN)
        assertThat(FileKinds.of("README.MARKDOWN")).isEqualTo(FileKind.MARKDOWN)
        assertThat(FileKinds.isDeliverable("notes.md")).isTrue()
    }

    @Test
    fun recognisesPdfCodeImagesAndArchives() {
        assertThat(FileKinds.of("paper.pdf")).isEqualTo(FileKind.PDF)
        assertThat(FileKinds.of("solve.py")).isEqualTo(FileKind.CODE)
        assertThat(FileKinds.of("plot.png")).isEqualTo(FileKind.IMAGE)
        assertThat(FileKinds.of("bundle.zip")).isEqualTo(FileKind.ARCHIVE)
    }

    @Test
    fun unknownAndMissingExtensionsFallBackToGeneric() {
        assertThat(FileKinds.of("archive.bin")).isEqualTo(FileKind.OTHER)
        assertThat(FileKinds.of("README")).isEqualTo(FileKind.OTHER)
        assertThat(FileKinds.of("trailing.")).isEqualTo(FileKind.OTHER)
    }

    @Test
    fun everyKindHasAnIcon() {
        FileKind.entries.forEach { kind ->
            assertThat(kind.icon).isNotEqualTo(0)
        }
    }

    @Test
    fun onlyUserFacingFilesGetAChatCard() {
        assertThat(FileKinds.isDeliverable("report.docx")).isTrue()
        assertThat(FileKinds.isDeliverable("paper.PDF")).isTrue()
        assertThat(FileKinds.isDeliverable("plot.png")).isTrue()
        // Scratch writes on the way to an answer stay out of the conversation.
        assertThat(FileKinds.isDeliverable("scratch.json")).isFalse()
        assertThat(FileKinds.isDeliverable("helper.py")).isFalse()
        assertThat(FileKinds.isDeliverable("no-extension")).isFalse()
    }

    @Test
    fun extensionIsLowercased() {
        assertThat(FileKinds.extension("Report.DOCX")).isEqualTo("docx")
        assertThat(FileKinds.extension("a.b.c")).isEqualTo("c")
    }
}
