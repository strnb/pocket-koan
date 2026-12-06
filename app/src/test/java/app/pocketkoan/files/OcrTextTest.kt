package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OcrTextTest {

    @Test
    fun trimsDropsBlankLinesAndKeepsOrder() {
        val raw = "  first line  \n\n   \n\tsecond\t\n third \n"

        assertThat(Ocr.clean(raw)).isEqualTo("first line\nsecond\nthird")
    }

    @Test
    fun blankInputBecomesEmpty() {
        assertThat(Ocr.clean("")).isEmpty()
        assertThat(Ocr.clean(" \n\t\n")).isEmpty()
    }

    @Test
    fun cutsAtTheLastLineBoundaryAndMarksTheCut() {
        val first = "a".repeat(19_000)
        val second = "b".repeat(2_000)

        val cleaned = Ocr.clean("$first\n$second")

        assertThat(cleaned).isEqualTo("$first\n…")
    }

    @Test
    fun keepsTwentyThousandCharactersBeforeTheMarker() {
        val line = "x".repeat(20_000)

        assertThat(Ocr.clean("$line\nnext")).isEqualTo("$line\n…")
    }

    @Test
    fun cutsASingleLongLineAtTheLimitWithoutAMarker() {
        val cleaned = Ocr.clean("x".repeat(20_001))

        assertThat(cleaned).isEqualTo("x".repeat(20_000))
        assertThat(cleaned).doesNotContain("…")
    }
}
