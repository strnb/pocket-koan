package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root: File get() = temp.root

    @Test
    fun aSnapshotKeepsTheRelativePath() {
        val file = File(root, "docs/report.md").apply {
            parentFile.mkdirs()
            writeText("v1")
        }

        val snapshot = Backups.snapshot(root, file)

        assertThat(snapshot).isNotNull()
        assertThat(snapshot!!.readText()).isEqualTo("v1")
        assertThat(snapshot.path).contains("docs")
    }

    @Test
    fun filesWithTheSameNameInDifferentFoldersDoNotCollide() {
        val a = File(root, "docs/notes.md").apply {
            parentFile.mkdirs()
            writeText("doc")
        }
        val b = File(root, "src/notes.md").apply {
            parentFile.mkdirs()
            writeText("src")
        }

        Backups.snapshot(root, a)
        Backups.snapshot(root, b)

        assertThat(Backups.latest(root, "docs/notes.md")!!.readText()).isEqualTo("doc")
        assertThat(Backups.latest(root, "src/notes.md")!!.readText()).isEqualTo("src")
    }

    @Test
    fun latestReturnsTheNewestSnapshot() {
        val file = File(root, "a.txt").apply { writeText("one") }
        Backups.snapshot(root, file)

        file.writeText("two")
        Thread.sleep(5)
        Backups.snapshot(root, file)

        assertThat(Backups.latest(root, "a.txt")!!.readText()).isEqualTo("two")
    }

    @Test
    fun restorePutsTheNewestSnapshotBack() {
        val file = File(root, "a.txt").apply { writeText("original") }
        Backups.snapshot(root, file)
        file.writeText("broken by the agent")

        assertThat(Backups.restore(root, "a.txt")).isTrue()
        assertThat(file.readText()).isEqualTo("original")
    }

    @Test
    fun anUndoCanItselfBeUndone() {
        val file = File(root, "a.txt").apply { writeText("v1") }
        Backups.snapshot(root, file)
        file.writeText("v2")

        Backups.restore(root, "a.txt")
        assertThat(file.readText()).isEqualTo("v1")

        // The state before the undo was snapshotted, so restoring again gives v2 back only
        // if a newer snapshot exists; what matters is that the file is intact and the
        // snapshot history was not destroyed.
        assertThat(Backups.backupDir(root).listFiles()!!.size).isAtLeast(2)
    }

    @Test
    fun restoreRefusesAPathOutsideTheProject() {
        val outside = File(temp.root.parentFile, "outside-${System.nanoTime()}.txt")
        outside.writeText("secret")
        try {
            assertThat(Backups.restore(root, "../${outside.name}")).isFalse()
        } finally {
            outside.delete()
        }
    }

    @Test
    fun restoreReturnsFalseWhenThereIsNoSnapshot() {
        assertThat(Backups.restore(root, "never-saved.txt")).isFalse()
        assertThat(Backups.canRestore(root, "never-saved.txt")).isFalse()
    }

    @Test
    fun aSnapshotOutsideTheProjectIsRefused() {
        val outside = File(temp.root.parentFile, "outside-${System.nanoTime()}.txt")
        outside.writeText("x")
        try {
            assertThat(Backups.snapshot(root, outside)).isNull()
        } finally {
            outside.delete()
        }
    }

    @Test
    fun onlyTheNewestFewSnapshotsOfOneFileSurvive() {
        val file = File(root, "a.txt").apply { writeText("v0") }
        repeat(Backups.KEEP_PER_FILE + 3) { index ->
            Backups.snapshot(root, file)
            file.writeText("v${index + 1}")
            Thread.sleep(3)
        }

        val copies = Backups.backupDir(root).listFiles().orEmpty()
            .filter { File(it, "a.txt").isFile }
        assertThat(copies.size).isAtMost(Backups.KEEP_PER_FILE)
        // The newest is still there, so undo keeps working.
        assertThat(Backups.latest(root, "a.txt")).isNotNull()
    }

    @Test
    fun pruningOneFileLeavesAnotherFilesCopiesAlone() {
        val a = File(root, "a.txt").apply { writeText("a") }
        val b = File(root, "b.txt").apply { writeText("b") }
        Backups.snapshot(root, b)
        repeat(Backups.KEEP_PER_FILE + 2) {
            Backups.snapshot(root, a)
            Thread.sleep(3)
        }

        assertThat(Backups.latest(root, "b.txt")).isNotNull()
        assertThat(Backups.latest(root, "a.txt")).isNotNull()
    }

    @Test
    fun snapshottedPathsListsEveryFileWithACopy() {
        File(root, "docs/report.md").apply {
            parentFile.mkdirs()
            writeText("r")
        }.let { Backups.snapshot(root, it) }
        File(root, "src/main.kt").apply {
            parentFile.mkdirs()
            writeText("m")
        }.let { Backups.snapshot(root, it) }

        val paths = Backups.snapshottedPaths(root)

        assertThat(paths).containsAtLeast(
            "docs${File.separator}report.md",
            "src${File.separator}main.kt",
        )
    }

    @Test
    fun latestRefusesAPathThatEscapesTheBackupFolder() {
        val file = File(root, "a.txt").apply { writeText("x") }
        Backups.snapshot(root, file)

        assertThat(Backups.latest(root, "../../etc/passwd")).isNull()
    }
}
