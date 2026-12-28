package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Assert.assertThrows
import org.junit.Test

class MemoryNotesTest {

    private val template = """
        # Project memory

        Notes carried into every chat in this project. The agent adds short dated notes
        when it decides something is worth keeping; you can edit them here.
    """.trimIndent() + "\n"

    /** Header, manual prose, plain and pinned notes, ending with a newline. */
    private val longMemory = listOf(
        "# Notes",
        "",
        "Keep this intro.",
        "",
        "- 2024-01-01: unpinned one",
        "- [pin] 2024-01-02: pinned one",
        "- 2024-01-03: unpinned two",
        "- [pin] 2024-01-04: pinned two",
        "- 2024-01-05: unpinned three",
        "",
    ).joinToString("\n")

    // --- parse / render ---

    @Test
    fun parsesOldPlainNotesAndPinnedNotes() {
        val doc = MemoryNotes.parse("- 2025-01-02: Old plain note\n- [pin] 2025-03-04: Always true")
        assertThat(doc.notes).containsExactly(
            MemoryNote(0, "2025-01-02", "Old plain note", false),
            MemoryNote(1, "2025-03-04", "Always true", true),
        ).inOrder()
        assertThat(doc.lines).containsExactly(
            "- 2025-01-02: Old plain note",
            "- [pin] 2025-03-04: Always true",
        ).inOrder()
    }

    @Test
    fun matchesOnlyExactNoteLinesAndKeepsEmptyText() {
        val doc = MemoryNotes.parse(
            listOf(
                "- 2025-01-01: plain",
                "- [pin] 2025-01-02: pinned",
                "- 2025-01-03: ",
                "- [pin] 2025-01-04:    ",
                "- 2025-01-05:    trailing spaces   ",
                "- [PIN] 2025-01-06: wrong marker",
                "- [pin] 2025-01-07:no space after colon",
                "- 2025-1-08: short month",
                "  - 2025-01-09: indented",
                "- 2025-01-10: two: colons: fine",
                "- 2025-01-11:with no space",
                "* 2025-01-12: bullet star",
                "",
            ).joinToString("\n"),
        )
        assertThat(doc.notes).containsExactly(
            MemoryNote(0, "2025-01-01", "plain", false),
            MemoryNote(1, "2025-01-02", "pinned", true),
            MemoryNote(2, "2025-01-03", "", false),
            MemoryNote(3, "2025-01-04", "", true),
            MemoryNote(4, "2025-01-05", "trailing spaces", false),
            MemoryNote(9, "2025-01-10", "two: colons: fine", false),
        ).inOrder()
        // Everything else is still a line of the document, verbatim.
        assertThat(doc.lines).hasSize(13)
    }

    @Test
    fun roundTripsManualParagraphsWithAndWithoutTrailingNewline() {
        val text = "# Project memory\n\nHand-written intro\nsecond line.\n\n- 2025-01-01: plain\n- [pin] 2025-01-02: pinned\n\n- not a note\n- 2025-1-3: bad date\n  - 2025-01-04: indented\n\nTail paragraph.\n"
        val doc = MemoryNotes.parse(text)

        assertThat(doc.notes).hasSize(2)
        assertThat(MemoryNotes.render(doc)).isEqualTo(text)
        assertThat(doc.lines.last()).isEmpty()

        val withoutTrailingNewline = text.trimEnd('\n')
        val noNewlineDoc = MemoryNotes.parse(withoutTrailingNewline)
        assertThat(noNewlineDoc.notes).isEqualTo(doc.notes)
        assertThat(noNewlineDoc.lines.last()).isEqualTo("Tail paragraph.")
        assertThat(MemoryNotes.render(noNewlineDoc)).isEqualTo(withoutTrailingNewline)
    }

    @Test
    fun templateRoundTripsWithoutBeingTreatedAsNotes() {
        val doc = MemoryNotes.parse(template)
        assertThat(doc.notes).isEmpty()
        assertThat(doc.lines.last()).isEmpty()
        assertThat(MemoryNotes.render(doc)).isEqualTo(template)
    }

    @Test
    fun crlfAndLoneCrAreNormalizedBeforeParsing() {
        val doc = MemoryNotes.parse("# H\r\n- [pin] 2025-02-03: kept\r\n- 2025-02-04: second\rLast\r")

        assertThat(doc.lines).isEqualTo(
            listOf("# H", "- [pin] 2025-02-03: kept", "- 2025-02-04: second", "Last", ""),
        )
        assertThat(doc.notes).containsExactly(
            MemoryNote(1, "2025-02-03", "kept", true),
            MemoryNote(2, "2025-02-04", "second", false),
        ).inOrder()
        assertThat(MemoryNotes.render(doc))
            .isEqualTo("# H\n- [pin] 2025-02-03: kept\n- 2025-02-04: second\nLast\n")
    }

    // --- dedupe ---

    @Test
    fun normalizeForDedupeIgnoresCaseSpacingAndTrailingPunctuation() {
        assertThat(MemoryNotes.normalizeForDedupe("  Fix   THE\tparser!!!  ")).isEqualTo("fix the parser")
        assertThat(MemoryNotes.normalizeForDedupe("Fix the parser")).isEqualTo("fix the parser")
        assertThat(MemoryNotes.normalizeForDedupe("ship it \u2014 ")).isEqualTo("ship it")
        assertThat(MemoryNotes.normalizeForDedupe("ship it -")).isEqualTo("ship it")
        assertThat(MemoryNotes.normalizeForDedupe("Ready?;:,.")).isEqualTo("ready")
        assertThat(MemoryNotes.normalizeForDedupe("keep inner, punctuation."))
            .isEqualTo("keep inner, punctuation")
        assertThat(MemoryNotes.normalizeForDedupe("   ")).isEmpty()
    }

    @Test
    fun isDuplicateSeesThroughCaseWhitespaceAndTrailingPunctuation() {
        val doc = MemoryNotes.parse("- 2025-01-02: Fix the parser.\nManual line")

        assertThat(MemoryNotes.isDuplicate(doc, "fix   the\tparser!!!")).isTrue()
        assertThat(MemoryNotes.isDuplicate(doc, "Fix the parser")).isTrue()
        assertThat(MemoryNotes.isDuplicate(doc, "Fix the lexer")).isFalse()
        // Hand-written prose is not a note, so it is not part of the duplicate check.
        assertThat(MemoryNotes.isDuplicate(doc, "Manual line")).isFalse()
        assertThat(MemoryNotes.isDuplicate(MemoryNotes.parse("# empty"), "anything")).isFalse()
    }

    // --- add ---

    @Test
    fun addNoteAppendsWhenThereIsNoTrailingNewline() {
        val doc = MemoryNotes.parse("# Project memory\n\nManual paragraph.")
        val updated = MemoryNotes.addNote(doc, "Uses JUnit 4", "2025-05-06")

        assertThat(MemoryNotes.render(updated))
            .isEqualTo("# Project memory\n\nManual paragraph.\n- 2025-05-06: Uses JUnit 4")
        assertThat(updated.lines.take(doc.lines.size)).isEqualTo(doc.lines)
        assertThat(updated.notes).containsExactly(MemoryNote(3, "2025-05-06", "Uses JUnit 4", false))
    }

    @Test
    fun addNoteInsertsBeforeTrailingEmptyLineAndKeepsExistingNotes() {
        val doc = MemoryNotes.parse(template + "- 2025-01-01: first\n")
        val updated = MemoryNotes.addNote(doc, "second", "2025-01-02", pinned = true)

        assertThat(MemoryNotes.render(updated))
            .isEqualTo(template + "- 2025-01-01: first\n- [pin] 2025-01-02: second\n")
        assertThat(updated.lines.dropLast(1)).isEqualTo(doc.lines.dropLast(1) + "- [pin] 2025-01-02: second")
        assertThat(updated.lines.last()).isEmpty()
        assertThat(updated.notes).containsExactly(
            MemoryNote(doc.lines.indexOf("- 2025-01-01: first"), "2025-01-01", "first", false),
            MemoryNote(doc.lines.size - 1, "2025-01-02", "second", true),
        ).inOrder()
    }

    @Test
    fun addNoteCollapsesWhitespaceToASingleLine() {
        val updated = MemoryNotes.addNote(MemoryNotes.parse(""), "  uses\n  tabs\tand   spaces  ", "2025-07-08")

        assertThat(updated.notes).containsExactly(
            MemoryNote(0, "2025-07-08", "uses tabs and spaces", false),
        )
        assertThat(updated.lines).containsExactly("- 2025-07-08: uses tabs and spaces", "").inOrder()
        assertThat(MemoryNotes.render(updated)).isEqualTo("- 2025-07-08: uses tabs and spaces\n")
    }

    @Test
    fun addNoteRejectsDuplicateAndReturnsSameDoc() {
        val doc = MemoryNotes.parse("- 2025-01-02: Fix the parser.\n")

        val duplicate = MemoryNotes.addNote(doc, "  FIX   the\tparser!!! ", "2025-02-01")
        assertThat(duplicate).isSameInstanceAs(doc)
        assertThat(MemoryNotes.render(duplicate)).isEqualTo("- 2025-01-02: Fix the parser.\n")

        val dashed = MemoryNotes.parse("- 2025-01-02: ship it")
        assertThat(MemoryNotes.addNote(dashed, "Ship it \u2014", "2025-02-01")).isSameInstanceAs(dashed)

        val added = MemoryNotes.addNote(doc, "Fix the lexer", "2025-02-01")
        assertThat(added.notes).hasSize(2)
        assertThat(added.notes.last()).isEqualTo(MemoryNote(1, "2025-02-01", "Fix the lexer", false))
    }

    @Test
    fun addNoteThrowsOnBlankText() {
        val doc = MemoryNotes.parse("")
        for (blank in listOf("", "   ", "\n\t \r\n")) {
            assertThrows(IllegalArgumentException::class.java) {
                MemoryNotes.addNote(doc, blank, "2025-01-01")
            }
        }
    }

    @Test
    fun addNoteEnforcesLengthLimitAfterCollapsingWhitespace() {
        val doc = MemoryNotes.parse("")

        val added = MemoryNotes.addNote(doc, "  $EXACT_10  ", "2025-01-01", maxChars = 10)
        assertThat(added.notes.single().text).isEqualTo(EXACT_10)
        val collapsed = MemoryNotes.addNote(doc, "aaaaa     bbbb", "2025-01-02", maxChars = 10)
        assertThat(collapsed.notes.single().text).isEqualTo("aaaaa bbbb")
        assertThrows(IllegalArgumentException::class.java) {
            MemoryNotes.addNote(doc, "a".repeat(11), "2025-01-01", maxChars = 10)
        }
    }

    @Test
    fun addNoteDefaultLimitIsTwoThousandCharacters() {
        val doc = MemoryNotes.parse("")
        val exact = "x".repeat(2000)

        assertThat(MemoryNotes.addNote(doc, exact, "2025-01-01").notes.single().text).isEqualTo(exact)
        assertThrows(IllegalArgumentException::class.java) {
            MemoryNotes.addNote(doc, "x".repeat(2001), "2025-01-01")
        }
    }

    // --- pin / update / delete ---

    @Test
    fun togglePinRewritesOnlyThatNoteLineAndPreservesLayout() {
        val doc = MemoryNotes.parse(
            "# Memory\n\n- [pin] 2025-01-01: pinned note\nmanual line\n- 2025-01-02: plain note\n\nTail.\n",
        )

        val pinned = MemoryNotes.togglePin(doc, 1)
        assertThat(pinned.lines).isEqualTo(
            listOf(
                "# Memory",
                "",
                "- [pin] 2025-01-01: pinned note",
                "manual line",
                "- [pin] 2025-01-02: plain note",
                "",
                "Tail.",
                "",
            ),
        )
        assertThat(pinned.notes).containsExactly(
            MemoryNote(2, "2025-01-01", "pinned note", true),
            MemoryNote(4, "2025-01-02", "plain note", true),
        ).inOrder()
        assertThat(MemoryNotes.togglePin(pinned, 1)).isEqualTo(doc)

        val unpinned = MemoryNotes.togglePin(doc, 0)
        assertThat(unpinned.lines[2]).isEqualTo("- 2025-01-01: pinned note")
        assertThat(unpinned.notes[0]).isEqualTo(MemoryNote(2, "2025-01-01", "pinned note", false))
        assertThat(unpinned.notes[1]).isEqualTo(doc.notes[1])
        assertThat(unpinned.lines.last()).isEmpty()
    }

    @Test
    fun togglePinReturnsSameDocWhenNoteIndexIsMissing() {
        val doc = MemoryNotes.parse("# Memory\n- 2025-01-01: one")
        assertThat(MemoryNotes.togglePin(doc, -1)).isSameInstanceAs(doc)
        assertThat(MemoryNotes.togglePin(doc, 1)).isSameInstanceAs(doc)
    }

    @Test
    fun updateNoteKeepsDatePinAndLayout() {
        val doc = MemoryNotes.parse(
            "# Memory\n\n- [pin] 2025-01-01: old pinned text\n- 2025-01-02: old plain text\n\nTail.\n",
        )

        val pinnedUpdated = MemoryNotes.updateNote(doc, 0, "  new\n  pinned\ttext  ")
        assertThat(pinnedUpdated.notes[0]).isEqualTo(MemoryNote(2, "2025-01-01", "new pinned text", true))
        assertThat(pinnedUpdated.lines[2]).isEqualTo("- [pin] 2025-01-01: new pinned text")
        assertThat(pinnedUpdated.notes[1]).isEqualTo(doc.notes[1])
        assertThat(pinnedUpdated.lines.filterIndexed { index, _ -> index != 2 })
            .isEqualTo(doc.lines.filterIndexed { index, _ -> index != 2 })

        val plainUpdated = MemoryNotes.updateNote(doc, 1, "new plain text", maxChars = 14)
        assertThat(plainUpdated.notes[1]).isEqualTo(MemoryNote(3, "2025-01-02", "new plain text", false))
        assertThat(plainUpdated.lines[3]).isEqualTo("- 2025-01-02: new plain text")
        assertThat(plainUpdated.notes[0]).isEqualTo(doc.notes[0])
        assertThat(plainUpdated.lines.last()).isEmpty()
    }

    @Test
    fun updateNoteRejectsBlankAndTooLongText() {
        val doc = MemoryNotes.parse("- [pin] 2025-01-01: keep me")

        assertThrows(IllegalArgumentException::class.java) {
            MemoryNotes.updateNote(doc, 0, " \n\t ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoryNotes.updateNote(doc, 0, "x".repeat(2001))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoryNotes.updateNote(doc, 0, "four", maxChars = 3)
        }
        assertThat(MemoryNotes.updateNote(doc, 0, "abc", maxChars = 3).notes[0].text).isEqualTo("abc")
        // Failed edits leave the source document alone.
        assertThat(doc.notes.single().text).isEqualTo("keep me")
    }

    @Test
    fun updateNoteReturnsSameDocWhenNoteIndexIsMissing() {
        val doc = MemoryNotes.parse("- 2025-01-01: one")
        assertThat(MemoryNotes.updateNote(doc, -1, "changed")).isSameInstanceAs(doc)
        assertThat(MemoryNotes.updateNote(doc, 1, "changed")).isSameInstanceAs(doc)
    }

    @Test
    fun deleteNoteRemovesOnlyThatLineAndReparsesIndexes() {
        val doc = MemoryNotes.parse(
            "# Memory\n\n- 2025-01-01: one\n- [pin] 2025-01-02: two\nmanual\n- 2025-01-03: three\n",
        )
        assertThat(doc.notes.map { it.lineIndex }).containsExactly(2, 3, 5).inOrder()

        val afterFirst = MemoryNotes.deleteNote(doc, 0)
        assertThat(MemoryNotes.render(afterFirst))
            .isEqualTo("# Memory\n\n- [pin] 2025-01-02: two\nmanual\n- 2025-01-03: three\n")
        assertThat(afterFirst.notes).containsExactly(
            MemoryNote(2, "2025-01-02", "two", true),
            MemoryNote(4, "2025-01-03", "three", false),
        ).inOrder()

        val afterPinned = MemoryNotes.deleteNote(doc, 1)
        assertThat(MemoryNotes.render(afterPinned))
            .isEqualTo("# Memory\n\n- 2025-01-01: one\nmanual\n- 2025-01-03: three\n")
        assertThat(afterPinned.notes).containsExactly(
            MemoryNote(2, "2025-01-01", "one", false),
            MemoryNote(4, "2025-01-03", "three", false),
        ).inOrder()
    }

    @Test
    fun deleteNoteCanRemoveEveryNoteAndReturnsSameDocWhenMissing() {
        val doc = MemoryNotes.parse("- 2025-01-01: one")
        val emptied = MemoryNotes.deleteNote(doc, 0)
        assertThat(emptied.notes).isEmpty()
        assertThat(MemoryNotes.render(emptied)).isEmpty()
        assertThat(MemoryNotes.deleteNote(doc, -1)).isSameInstanceAs(doc)
        assertThat(MemoryNotes.deleteNote(doc, 1)).isSameInstanceAs(doc)
    }

    // --- prompt text / ordering ---

    @Test
    fun promptTextReturnsFullTextUntouchedWhenItFits() {
        val doc = MemoryNotes.parse(longMemory)
        val full = MemoryNotes.render(doc)

        assertThat(MemoryNotes.promptText(doc, full.length)).isEqualTo(full to false)
        assertThat(MemoryNotes.promptText(doc, 10_000)).isEqualTo(full to false)
        // Even when unpinned notes come first in the file, nothing is reordered without truncation.
        assertThat(full.indexOf("unpinned one")).isLessThan(full.indexOf("pinned one"))
        assertThat(full).endsWith("\n")
    }

    @Test
    fun promptTextOnEmptyDocumentIsEmptyAndNotTruncated() {
        assertThat(MemoryNotes.promptText(MemoryNotes.parse(""), 100)).isEqualTo("" to false)
        assertThat(MemoryNotes.promptText(MemoryNotes.parse(""), 0)).isEqualTo("" to false)
    }

    @Test
    fun promptTextKeepsTrimmedHeaderAndPinnedNotesFirstInOriginalOrder() {
        val doc = MemoryNotes.parse(longMemory)
        val (text, truncated) = MemoryNotes.promptText(doc, 88)

        assertThat(truncated).isTrue()
        assertThat(text).isEqualTo(
            "# Notes\nKeep this intro.\n- [pin] 2024-01-02: pinned one\n- [pin] 2024-01-04: pinned two",
        )
        assertThat(text.length).isAtMost(88)
        assertThat(text).doesNotContain("unpinned")
        assertThat(text).doesNotContain("\n\n")
    }

    @Test
    fun promptTextDropsHeaderThatDoesNotFitRatherThanPinnedNotes() {
        val doc = MemoryNotes.parse(longMemory)
        val (text, truncated) = MemoryNotes.promptText(doc, 63)

        assertThat(truncated).isTrue()
        assertThat(text).isEqualTo("- [pin] 2024-01-02: pinned one\n- [pin] 2024-01-04: pinned two")
        assertThat(text).doesNotContain("# Notes")
        assertThat(text).doesNotContain("Keep this intro.")
        assertThat(text.length).isAtMost(63)
    }

    @Test
    fun promptTextFillsWhatIsLeftWithNewestUnpinnedNotesInChronologicalOrder() {
        val doc = MemoryNotes.parse(longMemory)

        val (twoNewest, twoNewestTruncated) = MemoryNotes.promptText(doc, 144)
        assertThat(twoNewestTruncated).isTrue()
        assertThat(twoNewest).isEqualTo(
            "# Notes\nKeep this intro.\n- [pin] 2024-01-02: pinned one\n- [pin] 2024-01-04: pinned two\n- 2024-01-03: unpinned two\n- 2024-01-05: unpinned three",
        )
        assertThat(twoNewest.length).isAtMost(144)
        assertThat(twoNewest).doesNotContain("unpinned one")

        val (onlyNewest, onlyNewestTruncated) = MemoryNotes.promptText(doc, 117)
        assertThat(onlyNewestTruncated).isTrue()
        assertThat(onlyNewest).isEqualTo(
            "# Notes\nKeep this intro.\n- [pin] 2024-01-02: pinned one\n- [pin] 2024-01-04: pinned two\n- 2024-01-05: unpinned three",
        )
        assertThat(onlyNewest.length).isAtMost(117)
        assertThat(onlyNewest).doesNotContain("unpinned one")
        assertThat(onlyNewest).doesNotContain("unpinned two")
    }

    @Test
    fun promptTextKeepsNewestPinnedThatFitWhenPinnedAloneExceedBudget() {
        val doc = MemoryNotes.parse(
            listOf(
                "- [pin] 2024-01-01: oldest pinned note is far too long to keep",
                "- [pin] 2024-01-02: middle pinned",
                "- [pin] 2024-01-03: newest pinned",
                "- 2024-01-04: recent plain note",
            ).joinToString("\n"),
        )

        val (tight, tightTruncated) = MemoryNotes.promptText(doc, 42)
        assertThat(tightTruncated).isTrue()
        assertThat(tight).isEqualTo("- [pin] 2024-01-03: newest pinned")
        assertThat(tight.length).isAtMost(42)

        val (roomier, roomierTruncated) = MemoryNotes.promptText(doc, 76)
        assertThat(roomierTruncated).isTrue()
        assertThat(roomier)
            .isEqualTo("- [pin] 2024-01-02: middle pinned\n- [pin] 2024-01-03: newest pinned")
        assertThat(roomier.length).isAtMost(76)
        assertThat(roomier).doesNotContain("oldest")
        assertThat(roomier).doesNotContain("recent plain")
    }

    // --- staleness ---

    @Test
    fun isStaleIsFalseForPinnedNotesEvenWhenVeryOld() {
        val today = LocalDate.of(2026, 3, 1)
        assertThat(MemoryNotes.isStale("2000-01-01", pinned = true, today = today)).isFalse()
        assertThat(MemoryNotes.isStale(today.minusDays(100).toString(), pinned = true, today = today, staleDays = 2))
            .isFalse()
    }

    @Test
    fun isStaleIsTrueForOldUnpinnedNotesAndFalseForRecentOnes() {
        val today = LocalDate.of(2026, 3, 1)
        assertThat(MemoryNotes.isStale("2025-12-01", pinned = false, today = today)).isTrue()
        assertThat(MemoryNotes.isStale("2026-02-20", pinned = false, today = today)).isFalse()
        assertThat(MemoryNotes.isStale("2026-03-05", pinned = false, today = today)).isFalse()
    }

    @Test
    fun isStaleStartsStrictlyAfterStaleDays() {
        val today = LocalDate.of(2026, 3, 1)
        assertThat(MemoryNotes.isStale(today.minusDays(60).toString(), pinned = false, today = today)).isFalse()
        assertThat(MemoryNotes.isStale(today.minusDays(61).toString(), pinned = false, today = today)).isTrue()
        assertThat(MemoryNotes.isStale(today.minusDays(2).toString(), pinned = false, today = today, staleDays = 2))
            .isFalse()
        assertThat(MemoryNotes.isStale(today.minusDays(3).toString(), pinned = false, today = today, staleDays = 2))
            .isTrue()
    }

    @Test
    fun isStaleIgnoresUnparseableOrImpossibleDates() {
        val today = LocalDate.of(2026, 3, 1)
        for (bad in listOf("", "not-a-date", "2026-02-30", "2026-2-1", "01.02.2025", "2025-12-01T00:00")) {
            assertThat(MemoryNotes.isStale(bad, pinned = false, today = today)).isFalse()
        }
    }

    private companion object {
        const val EXACT_10 = "0123456789"
    }
}
