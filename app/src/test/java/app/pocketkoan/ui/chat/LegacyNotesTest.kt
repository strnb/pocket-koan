package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LegacyNotesTest {

    @Test
    fun imageNoteAloneLeavesNoText() {
        val parsed = parseLegacyNotes("Attached image: uploads/171234-photo.jpg")

        assertThat(parsed.text).isEmpty()
        assertThat(parsed.notes)
            .containsExactly("Attached image: uploads/171234-photo.jpg")
    }

    @Test
    fun textBeforeANoteIsKept() {
        val parsed = parseLegacyNotes(
            "What is in this photo?\n\nAttached image: uploads/a.jpg",
        )

        assertThat(parsed.text).isEqualTo("What is in this photo?")
        assertThat(parsed.notes).containsExactly("Attached image: uploads/a.jpg")
    }

    @Test
    fun fileNoteAndItsExcerptAreRemoved() {
        val parsed = parseLegacyNotes(
            """
            Summarise this.

            Attached file: uploads/notes.md (1 KB). Use read_file if you need the rest.

            ```
            line one
            Attached image: not a note, inside the excerpt
            ```
            """.trimIndent(),
        )

        assertThat(parsed.text).isEqualTo("Summarise this.")
        assertThat(parsed.notes)
            .containsExactly("Attached file: uploads/notes.md (1 KB). Use read_file if you need the rest.")
    }

    @Test
    fun consecutiveNotesAreAllRemoved() {
        val parsed = parseLegacyNotes(
            "Compare them.\n\n" +
                "Attached image: uploads/a.jpg\n\n" +
                "Attached image: uploads/b.jpg\n\n" +
                "Attached file: uploads/c.txt (2 KB). Use read_file if you need the rest.",
        )

        assertThat(parsed.text).isEqualTo("Compare them.")
        assertThat(parsed.notes).hasSize(3)
    }

    @Test
    fun noteInsideUserCodeFenceStaysText() {
        val source = "Look:\n```\nAttached image: uploads/a.jpg\n```"
        val parsed = parseLegacyNotes(source)

        assertThat(parsed.text).isEqualTo(source)
        assertThat(parsed.notes).isEmpty()
    }

    @Test
    fun anImageNoteDoesNotSwallowTheFenceThatFollowsIt() {
        val parsed = parseLegacyNotes(
            "Attached image: uploads/a.jpg\n\n```\nuser code\n```",
        )

        assertThat(parsed.text).isEqualTo("```\nuser code\n```")
        assertThat(parsed.notes).hasSize(1)
    }

    @Test
    fun matchingIsCaseInsensitiveAndTrimmed() {
        val parsed = parseLegacyNotes("  attached IMAGE: uploads/a.jpg  ")

        assertThat(parsed.text).isEmpty()
        assertThat(parsed.notes).containsExactly("attached IMAGE: uploads/a.jpg")
    }

    @Test
    fun ordinaryTextIsUntouched() {
        val parsed = parseLegacyNotes("Just a question about Attached files.")

        assertThat(parsed.text).isEqualTo("Just a question about Attached files.")
        assertThat(parsed.notes).isEmpty()
    }

    @Test
    fun blankContentParsesToEmpty() {
        assertThat(parseLegacyNotes("   \n  ")).isEqualTo(ParsedContent("", emptyList()))
        assertThat(parseLegacyNotes("")).isEqualTo(ParsedContent("", emptyList()))
    }
}
