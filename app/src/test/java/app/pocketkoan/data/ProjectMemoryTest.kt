package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectMemoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root: File get() = temp.root

    @Test
    fun missingFileIsNotAnError() {
        assertThat(ProjectMemory.read(root, enabled = true)).isEqualTo(Memory.Missing)
    }

    @Test
    fun emptyFileIsEmpty() {
        ProjectMemory.file(root).writeText("  \n\n")
        assertThat(ProjectMemory.read(root, enabled = true)).isEqualTo(Memory.Empty)
    }

    @Test
    fun shortFileIsReturnedWhole() {
        ProjectMemory.file(root).writeText("# Notes\n\nA fact.\n")
        val memory = ProjectMemory.read(root, enabled = true) as Memory.Text
        assertThat(memory.body).isEqualTo("# Notes\n\nA fact.")
        assertThat(memory.truncated).isFalse()
    }

    @Test
    fun longFileKeepsTheNewestTail() {
        val old = "OLD\n".repeat(3_000)
        val new = "NEWEST ENTRY\n"
        ProjectMemory.file(root).writeText(old + new)

        val memory = ProjectMemory.read(root, enabled = true) as Memory.Text
        assertThat(memory.truncated).isTrue()
        assertThat(memory.body).contains(new.trim())
        assertThat(memory.body.length).isAtMost(ProjectMemory.LIMIT)
        // The cut lands on a line break, so the first kept line is complete.
        assertThat(memory.body.lines().first()).isEqualTo("OLD")
    }

    @Test
    fun fileOfExactlyTheLimitIsNotTruncated() {
        val line = "x".repeat(79) + "\n"
        ProjectMemory.file(root).writeText(line.repeat(100))
        val memory = ProjectMemory.read(root, enabled = true) as Memory.Text
        assertThat(memory.truncated).isFalse()
    }

    @Test
    fun disabledMeansTheFileIsNotReadAtAll() {
        ProjectMemory.file(root).writeText("secret")
        assertThat(ProjectMemory.read(root, enabled = false)).isEqualTo(Memory.Disabled)
    }

    @Test
    fun brokenUtf8FallsBackInsteadOfCrashing() {
        // A latin-1 byte is invalid UTF-8; the reader must not take the app down.
        ProjectMemory.file(root).writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x41))
        val memory = ProjectMemory.read(root, enabled = true)
        assertThat(memory).isNotInstanceOf(Memory.Missing.javaClass)
    }

    @Test
    fun writeCreatesAFileAndKeepsThePreviousOne() {
        ProjectMemory.file(root).writeText("first")
        val backup = File(root, ".koan/backup")

        assertThat(ProjectMemory.write(root, "second", backup)).isTrue()
        assertThat(ProjectMemory.file(root).readText()).isEqualTo("second")
        // The previous version survives, which is what makes an undo possible.
        assertThat(File(backup, "MEMORY.md.bak").readText()).isEqualTo("first")
    }

    @Test
    fun theEditorReadsTheWholeFileNotJustThePromptTail() {
        val long = "OLD\n".repeat(3_000) + "NEWEST ENTRY\n"
        ProjectMemory.file(root).writeText(long)

        val prompt = ProjectMemory.read(root, enabled = true) as Memory.Text
        val full = ProjectMemory.readFull(root)

        assertThat(prompt.truncated).isTrue()
        // Saving the prompt tail back would delete every older note; the editor must not
        // be handed that tail.
        assertThat(full).hasLength(long.length)
        assertThat(full).startsWith("OLD")
        assertThat(full).contains("NEWEST ENTRY")
    }

    @Test
    fun templateIsAPlainHeaderWithoutMandatedSections() {
        val template = ProjectMemory.template()
        assertThat(template).startsWith("# Project memory")
        assertThat(template).contains("short dated notes")
        // The old skeleton promised sections the prompt never asks for.
        assertThat(template).doesNotContain("## What is done")
        assertThat(template).doesNotContain("## What is next")
        assertThat(template).doesNotContain("## Open questions")
    }

    @Test
    fun windowsLineEndingsAreNormalized() {
        ProjectMemory.file(root).writeText("a\r\nb\r\n")
        val memory = ProjectMemory.read(root, enabled = true) as Memory.Text
        assertThat(memory.body).isEqualTo("a\nb")
    }

    @Test
    fun pinnedNotesSurviveWhenTheFileOutgrowsTheWindow() {
        val filler = (1..1200).joinToString("\n") { "- 2026-01-01: old note number $it padding padding padding" }
        val pinned = "- [pin] 2025-12-01: NEVER FORGET THIS"
        val newest = "- 2026-12-25: newest note"
        ProjectMemory.file(root).writeText("# Project memory\n\n$filler\n$pinned\n$newest\n")

        val memory = ProjectMemory.read(root, enabled = true) as Memory.Text

        assertThat(memory.truncated).isTrue()
        assertThat(memory.body).contains("NEVER FORGET THIS")
        assertThat(memory.body).contains("newest note")
        assertThat(memory.body.length).isAtMost(ProjectMemory.LIMIT)
        // Pinned comes before the ordinary notes it was saved with.
        assertThat(memory.body.indexOf("NEVER FORGET THIS"))
            .isLessThan(memory.body.indexOf("newest note"))
    }

}
