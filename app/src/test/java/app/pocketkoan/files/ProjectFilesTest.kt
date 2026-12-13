package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectFilesTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun project(): File = temporaryFolder.newFolder("project")

    @Test
    fun listsNestedFilesWithRelativePaths() {
        val root = project()
        File(root, "notes").mkdirs()
        File(root, "notes/answer.md").writeText("x")
        File(root, "report.docx").writeText("y")

        val paths = ProjectFiles.list(root).map { it.relativePath }

        assertThat(paths).containsExactly("notes/answer.md", "report.docx")
    }

    @Test
    fun hidesTheInternalScratchFolder() {
        val root = project()
        File(root, ".koan/tmp").mkdirs()
        File(root, ".koan/tmp/run.txt").writeText("scratch")
        File(root, "visible.md").writeText("x")

        val paths = ProjectFiles.list(root).map { it.relativePath }

        assertThat(paths).containsExactly("visible.md")
    }

    @Test
    fun reportsFileSize() {
        val root = project()
        File(root, "a.md").writeText("0123456789")

        assertThat(ProjectFiles.list(root).single().size).isEqualTo(10)
    }

    @Test
    fun sortsNewestFirst() {
        val root = project()
        val older = File(root, "old.md").apply { writeText("1"); setLastModified(1_000) }
        val newer = File(root, "new.md").apply { writeText("2"); setLastModified(2_000) }

        val paths = ProjectFiles.list(root).map { it.relativePath }

        assertThat(paths).containsExactly("new.md", "old.md").inOrder()
        assertThat(older.exists() && newer.exists()).isTrue()
    }

    @Test
    fun missingFolderGivesAnEmptyList() {
        assertThat(ProjectFiles.list(File(temporaryFolder.root, "absent"))).isEmpty()
    }

    @Test
    fun listedFilesSortByNameThroughTheSharedSorter() {
        val root = project()
        File(root, "beta.md").writeText("1")
        File(root, "alpha.md").writeText("2")

        val sorted = sortFiles(ProjectFiles.list(root), FileSortField.NAME, true)

        assertThat(sorted.map { it.relativePath }).containsExactly("alpha.md", "beta.md").inOrder()
    }

    @Test
    fun formatsSizesForHumans() {
        assertThat(ProjectFiles.formatSize(512)).isEqualTo("512 B")
        assertThat(ProjectFiles.formatSize(2048)).isEqualTo("2 KB")
        assertThat(ProjectFiles.formatSize(3L * 1024 * 1024)).isEqualTo("3.0 MB")
    }

    @Test
    fun mapsExtensionsToMimeTypes() {
        assertThat(MimeTypes.of("a.docx"))
            .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        assertThat(MimeTypes.of("a.pdf")).isEqualTo("application/pdf")
        assertThat(MimeTypes.of("a.MD")).isEqualTo("text/markdown")
        assertThat(MimeTypes.of("no-extension")).isEqualTo("application/octet-stream")
        assertThat(MimeTypes.of(File("x.png"))).isEqualTo("image/png")
    }
}
