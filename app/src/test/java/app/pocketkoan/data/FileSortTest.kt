package app.pocketkoan.data

import app.pocketkoan.files.FileGrouping
import app.pocketkoan.files.FileSortField
import app.pocketkoan.files.ProjectFile
import app.pocketkoan.files.sortFiles
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class FileSortTest {

    private fun file(
        name: String,
        size: Long = 1,
        modifiedAt: Long = 1_000,
        directory: String = "project",
    ) = ProjectFile(
        relativePath = "$directory/$name",
        file = File(name),
        size = size,
        modifiedAt = modifiedAt,
    )

    @Test
    fun emptyListStaysEmpty() {
        assertThat(sortFiles(emptyList(), FileSortField.NAME, true)).isEmpty()
    }

    @Test
    fun nameSortsCaseInsensitivelyBothWays() {
        val files = listOf(file("cherry.txt"), file("Apple.txt"), file("banana.txt"))

        assertThat(sortFiles(files, FileSortField.NAME, true).map { it.file.name })
            .containsExactly("Apple.txt", "banana.txt", "cherry.txt")
            .inOrder()
        assertThat(sortFiles(files, FileSortField.NAME, false).map { it.file.name })
            .containsExactly("cherry.txt", "banana.txt", "Apple.txt")
            .inOrder()
    }

    @Test
    fun russianNamesSortNaturally() {
        val files = listOf(file("яблоко.md"), file("арбуз.md"), file("банан.md"))

        assertThat(sortFiles(files, FileSortField.NAME, true).map { it.file.name })
            .containsExactly("арбуз.md", "банан.md", "яблоко.md")
            .inOrder()
        assertThat(sortFiles(files, FileSortField.NAME, false).map { it.file.name })
            .containsExactly("яблоко.md", "банан.md", "арбуз.md")
            .inOrder()
    }

    @Test
    fun equalNamesBreakTiesByPathInBothDirections() {
        val files = listOf(
            file("notes.md", directory = "b"),
            file("notes.md", directory = "a"),
        )

        assertThat(sortFiles(files, FileSortField.NAME, true).map { it.relativePath })
            .containsExactly("a/notes.md", "b/notes.md")
            .inOrder()
        assertThat(sortFiles(files, FileSortField.NAME, false).map { it.relativePath })
            .containsExactly("a/notes.md", "b/notes.md")
            .inOrder()
    }

    @Test
    fun dateSortsBothWaysAndUnknownDatesGoLast() {
        val old = file("old.md", modifiedAt = 1_000)
        val new = file("new.md", modifiedAt = 2_000)
        val missing = file("missing.md", modifiedAt = 0)
        val broken = file("broken.md", modifiedAt = -1)
        val files = listOf(missing, old, new, broken)

        assertThat(sortFiles(files, FileSortField.DATE, true).map { it.file.name })
            .containsExactly("old.md", "new.md", "broken.md", "missing.md")
            .inOrder()
        assertThat(sortFiles(files, FileSortField.DATE, false).map { it.file.name })
            .containsExactly("new.md", "old.md", "broken.md", "missing.md")
            .inOrder()
    }

    @Test
    fun sizeSortsBothWaysAndUnknownSizesGoLast() {
        val small = file("small.md", size = 10)
        val big = file("big.md", size = 100)
        val empty = file("u0.md", size = 0)
        val negative = file("uneg.md", size = -1)
        val files = listOf(big, empty, small, negative)

        assertThat(sortFiles(files, FileSortField.SIZE, true).map { it.file.name })
            .containsExactly("small.md", "big.md", "u0.md", "uneg.md")
            .inOrder()
        assertThat(sortFiles(files, FileSortField.SIZE, false).map { it.file.name })
            .containsExactly("big.md", "small.md", "u0.md", "uneg.md")
            .inOrder()
    }

    @Test
    fun typeSortsByKindBothWays() {
        val files = listOf(
            file("notes.md"),
            file("report.docx"),
            file("photo.png"),
            file("script.py"),
            file("paper.pdf"),
            file("bundle.zip"),
            file("data.bin"),
        )

        assertThat(sortFiles(files, FileSortField.TYPE, true).map { it.file.name })
            .containsExactly(
                "report.docx",
                "paper.pdf",
                "script.py",
                "photo.png",
                "bundle.zip",
                "notes.md",
                "data.bin",
            )
            .inOrder()
        assertThat(sortFiles(files, FileSortField.TYPE, false).map { it.file.name })
            .containsExactly(
                "data.bin",
                "notes.md",
                "bundle.zip",
                "photo.png",
                "script.py",
                "paper.pdf",
                "report.docx",
            )
            .inOrder()
    }

    @Test
    fun storedValuesFallBackToDefaults() {
        assertThat(FileSortField.from("size")).isEqualTo(FileSortField.SIZE)
        assertThat(FileSortField.from("nonsense")).isEqualTo(FileSortField.DATE)
        assertThat(FileSortField.from(null)).isEqualTo(FileSortField.DATE)
        assertThat(FileGrouping.from("type")).isEqualTo(FileGrouping.TYPE)
        assertThat(FileGrouping.from("nonsense")).isEqualTo(FileGrouping.SECTIONS)
        assertThat(FileGrouping.from(null)).isEqualTo(FileGrouping.SECTIONS)
    }
}
