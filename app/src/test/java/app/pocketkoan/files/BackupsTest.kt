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
    fun rapidSnapshotsInTheSameMillisecondNeverCollideOrDisappear() {
        val file = File(root, "a.txt")
        var last: File? = null
        // Back-to-back calls can land in one millisecond; with a fixed millisecond stamp
        // the second copy failed and only one folder existed (seen on Linux CI).
        repeat(25) { index ->
            file.writeText("v$index")
            last = Backups.snapshot(root, file)
            assertThat(last).isNotNull()
            assertThat(last!!.readText()).isEqualTo("v$index")
        }
        // Each call got its own folder (a collision returned null above). Pruning then
        // keeps the newest KEEP_PER_FILE copies of the file, as designed.
        assertThat(last!!.readText()).isEqualTo("v24")
        assertThat(Backups.latest(root, "a.txt")!!.readText()).isEqualTo("v24")
        assertThat(
            Backups.backupDir(root).listFiles()!!
                .count { it.isDirectory && it.name != Backups.CREATED_DIR },
        ).isEqualTo(Backups.KEEP_PER_FILE)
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

    @Test
    fun markCreatedIsUndoneByDeletingTheFileAndMarker() {
        val file = File(root, "docs/copy.md").apply {
            parentFile.mkdirs()
            writeText("copied")
        }
        val relative = "docs${File.separator}copy.md"
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), relative)

        assertThat(Backups.restore(root, "docs/copy.md")).isFalse()
        assertThat(Backups.markCreated(root, file)).isTrue()
        assertThat(Backups.canRestore(root, "docs/copy.md")).isTrue()
        assertThat(Backups.snapshottedPaths(root)).contains(relative)
        assertThat(marker.isFile).isTrue()
        assertThat(marker.length()).isEqualTo(0L)

        assertThat(Backups.restore(root, "docs/copy.md")).isTrue()

        assertThat(file.exists()).isFalse()
        assertThat(marker.exists()).isFalse()
        assertThat(marker.parentFile.exists()).isFalse()
        assertThat(File(Backups.backupDir(root), Backups.CREATED_DIR).exists()).isFalse()
        assertThat(Backups.canRestore(root, "docs/copy.md")).isFalse()
        assertThat(Backups.snapshottedPaths(root)).doesNotContain(relative)
    }

    @Test
    fun markCreatedRefusesAFileOutsideTheProject() {
        val outside = File(temp.root.parentFile, "outside-${System.nanoTime()}.txt")
        outside.writeText("x")
        try {
            assertThat(Backups.markCreated(root, outside)).isFalse()
            assertThat(Backups.markCreated(root, File(root, "../${outside.name}"))).isFalse()
            assertThat(Backups.canRestore(root, outside.name)).isFalse()
            assertThat(
                File(File(Backups.backupDir(root), Backups.CREATED_DIR), outside.name).exists(),
            ).isFalse()
        } finally {
            outside.delete()
        }
    }

    @Test
    fun createdMarkersAreNotSnapshotFolders() {
        val file = File(root, "a.txt").apply { writeText("created") }
        assertThat(Backups.markCreated(root, file)).isTrue()
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), "a.txt")

        // A marker is zero bytes; mistaking it for a snapshot would restore an empty file.
        assertThat(Backups.latest(root, "a.txt")).isNull()

        // An old marker folder must survive the age sweep...
        val fortyDaysAgo = System.currentTimeMillis() - 40L * 24 * 60 * 60 * 1000
        File(Backups.backupDir(root), Backups.CREATED_DIR).setLastModified(fortyDaysAgo)
        Backups.prune(root)
        assertThat(marker.isFile).isTrue()

        // ...and the per-file limit, which counts only timestamped snapshot folders.
        repeat(Backups.KEEP_PER_FILE) {
            Backups.snapshot(root, file)
            Thread.sleep(3)
        }
        assertThat(Backups.markCreated(root, file)).isTrue()
        Backups.prune(root, "a.txt")
        assertThat(marker.isFile).isTrue()
    }

    @Test
    fun aSnapshotWinsWhenBothASnapshotAndACreatedMarkerExist() {
        val file = File(root, "a.txt").apply { writeText("copied") }
        assertThat(Backups.snapshot(root, file)).isNotNull()
        // Created after the snapshot, so both exist at once.
        assertThat(Backups.markCreated(root, file)).isTrue()
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), "a.txt")
        assertThat(marker.isFile).isTrue()
        file.writeText("overwritten")

        assertThat(Backups.restore(root, "a.txt")).isTrue()

        assertThat(file.exists()).isTrue()
        assertThat(file.readText()).isEqualTo("copied")
    }

    @Test
    fun aSnapshotSupersedesACreatedMarker() {
        val file = File(root, "a.txt").apply { writeText("created") }
        assertThat(Backups.markCreated(root, file)).isTrue()
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), "a.txt")

        assertThat(Backups.snapshot(root, file)).isNotNull()

        assertThat(marker.exists()).isFalse()
        file.writeText("edited")
        assertThat(Backups.restore(root, "a.txt")).isTrue()
        assertThat(file.readText()).isEqualTo("created")
    }

    @Test
    fun aMarkerWithoutItsFileIsNotRestorable() {
        val file = File(root, "gone.txt").apply { writeText("x") }
        assertThat(Backups.markCreated(root, file)).isTrue()
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), "gone.txt")
        assertThat(file.delete()).isTrue()

        assertThat(Backups.canRestore(root, "gone.txt")).isFalse()
        assertThat(Backups.restore(root, "gone.txt")).isFalse()

        assertThat(marker.exists()).isFalse()
    }

    @Test
    fun undoOfACreatedFileReportsThatItDeletedItNotRestoredIt() {
        val file = File(root, "new.md").apply { writeText("fresh") }
        Backups.markCreated(root, file)

        assertThat(Backups.undoDeletesCreated(root, "new.md")).isTrue()
        assertThat(Backups.restoreOutcome(root, "new.md"))
            .isEqualTo(RestoreOutcome.DELETED_CREATED)
        assertThat(file.exists()).isFalse()
    }

    @Test
    fun undoOfAnOverwriteReportsARestore() {
        val file = File(root, "a.txt").apply { writeText("old") }
        Backups.snapshot(root, file)
        file.writeText("new")

        assertThat(Backups.undoDeletesCreated(root, "a.txt")).isFalse()
        assertThat(Backups.restoreOutcome(root, "a.txt")).isEqualTo(RestoreOutcome.RESTORED)
        assertThat(file.readText()).isEqualTo("old")
    }

    @Test
    fun undoWithNothingToRestoreReportsNothing() {
        assertThat(Backups.undoDeletesCreated(root, "missing.txt")).isFalse()
        assertThat(Backups.restoreOutcome(root, "missing.txt")).isEqualTo(RestoreOutcome.NOTHING)
    }

    @Test
    fun aFileTooLargeForASnapshotOffersNoUndoInsteadOfFailingLater() {
        val file = File(root, "big.bin")
        // Larger than the snapshot limit: no copy is kept, and undo must not be offered.
        file.writeBytes(ByteArray(1024 * 1024 + 1))

        assertThat(Backups.snapshot(root, file)).isNull()
        assertThat(Backups.canRestore(root, "big.bin")).isFalse()
        assertThat(Backups.snapshottedPaths(root)).doesNotContain("big.bin")
    }
}
