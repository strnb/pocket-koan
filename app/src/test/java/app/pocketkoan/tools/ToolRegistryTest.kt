package app.pocketkoan.tools

import app.pocketkoan.files.Backups
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ToolRegistryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val registry = ToolRegistry()
    private val root: File by lazy { temporaryFolder.newFolder("project") }

    @Test
    fun writesReadsAndListsProjectFiles() = runBlocking {
        val write = registry.execute(
            name = "write_file",
            argumentsJson = """{"path":"notes/task.md","content":"line one\nline two"}""",
            root = root,
        )
        assertThat(write.ok).isTrue()

        val read = registry.execute(
            name = "read_file",
            argumentsJson = """{"path":"notes/task.md"}""",
            root = root,
        )
        assertThat(read.ok).isTrue()
        assertThat(read.output).contains("1: line one")
        assertThat(read.output).contains("2: line two")

        val list = registry.execute(
            name = "list_files",
            argumentsJson = """{"path":".","depth":2}""",
            root = root,
        )
        assertThat(list.ok).isTrue()
        assertThat(list.output).contains("notes/")
        assertThat(list.output).contains("notes/task.md")
    }

    @Test
    fun rejectsEscapeOutsideProject() = runBlocking {
        val result = registry.execute(
            name = "write_file",
            argumentsJson = """{"path":"../escaped.txt","content":"no"}""",
            root = root,
        )
        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("ERROR")
        assertThat(File(root.parentFile, "escaped.txt").exists()).isFalse()
    }

    @Test
    fun rejectsUnknownTool() = runBlocking {
        val result = registry.execute("bash", "{}", root)
        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("unknown tool")
    }

    @Test
    fun reportsMissingFile() = runBlocking {
        val result = registry.execute("read_file", """{"path":"absent.txt"}""", root)
        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("does not exist")
    }

    @Test
    fun exposesToolSpecsForTheModel() {
        val names = registry.specs.map { it.function.name }
        assertThat(names).containsExactly(
            "list_files",
            "read_file",
            "write_file",
            "edit_file",
            "search_files",
            "stat_file",
            "move_file",
            "copy_file",
            "delete_file",
            "view_image",
            "create_docx",
            "create_pdf",
            "read_document",
            "save_memory",
        )
    }

    @Test
    fun runPythonIsOnlyAdvertisedWhenTheRuntimeExists() {
        val withoutPython = ToolRegistry(python = null).specs.map { it.function.name }
        assertThat(withoutPython).doesNotContain("run_python")
    }

    @Test
    fun editFileReplacesExactlyOneOccurrence() = runBlocking {
        val file = File(root, "note.txt")
        file.writeText("alpha beta alpha")

        val result = registry.execute(
            name = "edit_file",
            argumentsJson = """{"path":"note.txt","old_string":"beta","new_string":"gamma"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("Replaced 1 occurrence(s) in note.txt")
        assertThat(file.readText()).isEqualTo("alpha gamma alpha")
    }

    @Test
    fun editFileRefusesAmbiguousMatch() = runBlocking {
        val file = File(root, "dup.txt")
        file.writeText("same same")

        val result = registry.execute(
            name = "edit_file",
            argumentsJson = """{"path":"dup.txt","old_string":"same","new_string":"other"}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("appears 2 times")
        assertThat(file.readText()).isEqualTo("same same")
    }

    @Test
    fun editFileReportsMissingSnippet() = runBlocking {
        File(root, "note.txt").writeText("hello")

        val result = registry.execute(
            name = "edit_file",
            argumentsJson = """{"path":"note.txt","old_string":"absent","new_string":"x"}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("old_string not found in note.txt")
    }

    @Test
    fun editFileReplacesAllWhenAsked() = runBlocking {
        val file = File(root, "dup.txt")
        file.writeText("a a")

        val result = registry.execute(
            name = "edit_file",
            argumentsJson =
                """{"path":"dup.txt","old_string":"a","new_string":"b","replace_all":true}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("Replaced 2 occurrence(s)")
        assertThat(file.readText()).isEqualTo("b b")
    }

    @Test
    fun searchFilesReportsPathAndLine() = runBlocking {
        File(root, "notes").mkdirs()
        File(root, "notes/ideas.txt").writeText("first line\nthe target is here\n")

        val result = registry.execute(
            name = "search_files",
            argumentsJson = """{"pattern":"target","include":"*.txt"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("notes/ideas.txt:2:")
        assertThat(result.output).contains("the target is here")
    }

    @Test
    fun searchFilesRejectsBadRegex() = runBlocking {
        val result = registry.execute(
            name = "search_files",
            argumentsJson = """{"pattern":"["}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("invalid regex")
        assertThat(result.output).contains("[")
    }

    @Test
    fun readFileCanReturnRawLines() = runBlocking {
        File(root, "raw.txt").writeText("hello\nworld")

        val result = registry.execute(
            name = "read_file",
            argumentsJson = """{"path":"raw.txt","numbered":false}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output.lines().first()).isEqualTo("hello")
        assertThat(result.output).doesNotContain("1: ")
    }

    @Test
    fun writeFileWritesBase64Bytes() = runBlocking {
        val result = registry.execute(
            name = "write_file",
            argumentsJson =
                """{"path":"bin/hello.bin","content":"aGVsbG8=","encoding":"base64"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(File(root, "bin/hello.bin").readBytes().toList())
            .isEqualTo("hello".toByteArray().toList())
    }

    @Test
    fun statFileReportsSizeAndBinaryFlag() = runBlocking {
        val file = File(root, "data.bin")
        file.writeBytes(byteArrayOf(65, 0, 66))

        val result = registry.execute(
            name = "stat_file",
            argumentsJson = """{"path":"data.bin"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(result.output).contains("size: 3 bytes")
        assertThat(result.output).contains("binary: yes")
        assertThat(result.output).contains("directory: no")
    }

    @Test
    fun movesCopiesAndDeletesWithConfirm() = runBlocking {
        File(root, "original.txt").writeText("data")

        val moved = registry.execute(
            name = "move_file",
            argumentsJson = """{"from":"original.txt","to":"moved.txt"}""",
            root = root,
        )
        assertThat(moved.ok).isTrue()
        assertThat(File(root, "moved.txt").readText()).isEqualTo("data")
        assertThat(File(root, "original.txt").exists()).isFalse()

        val copied = registry.execute(
            name = "copy_file",
            argumentsJson = """{"from":"moved.txt","to":"copy.txt"}""",
            root = root,
        )
        assertThat(copied.ok).isTrue()
        assertThat(File(root, "copy.txt").readText()).isEqualTo("data")

        val deleted = registry.execute(
            name = "delete_file",
            argumentsJson = """{"path":"copy.txt","confirm":true}""",
            root = root,
        )
        assertThat(deleted.ok).isTrue()
        assertThat(File(root, "copy.txt").exists()).isFalse()
    }

    @Test
    fun moveFileSnapshotsTheSourceForUndo() = runBlocking {
        val source = File(root, "old.txt").apply { writeText("original") }

        val result = registry.execute(
            name = "move_file",
            argumentsJson = """{"from":"old.txt","to":"moved.txt"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(source.exists()).isFalse()
        assertThat(File(root, "moved.txt").readText()).isEqualTo("original")
        assertThat(Backups.canRestore(root, "old.txt")).isTrue()
        assertThat(Backups.snapshottedPaths(root)).contains("old.txt")

        assertThat(Backups.restore(root, "old.txt")).isTrue()

        assertThat(source.readText()).isEqualTo("original")
    }

    @Test
    fun moveFileRefusesToOverwriteAnExistingDestination() = runBlocking {
        val source = File(root, "src.txt").apply { writeText("source") }
        val destination = File(root, "dst.txt").apply { writeText("destination") }

        // Undo only targets the source; overwriting would strand the destination's old
        // content in the backup store with no button to restore it.
        val result = registry.execute(
            name = "move_file",
            argumentsJson = """{"from":"src.txt","to":"dst.txt","overwrite":true}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("already exists")
        assertThat(source.readText()).isEqualTo("source")
        assertThat(destination.readText()).isEqualTo("destination")
        assertThat(Backups.canRestore(root, "src.txt")).isFalse()
        assertThat(Backups.snapshottedPaths(root)).isEmpty()
    }

    @Test
    fun refusedMoveLeavesNoUndo() = runBlocking {
        val source = File(root, "src.txt").apply { writeText("source") }
        val destination = File(root, "dst.txt").apply { writeText("destination") }

        val result = registry.execute(
            name = "move_file",
            argumentsJson = """{"from":"src.txt","to":"dst.txt"}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("already exists")
        assertThat(source.readText()).isEqualTo("source")
        assertThat(destination.readText()).isEqualTo("destination")
        assertThat(Backups.canRestore(root, "src.txt")).isFalse()
        assertThat(Backups.snapshottedPaths(root)).isEmpty()
    }

    @Test
    fun copyFileToANewPathIsUndoneByDeletingTheCopyOnly() = runBlocking {
        val source = File(root, "src.txt").apply { writeText("source content") }

        val result = registry.execute(
            name = "copy_file",
            argumentsJson = """{"from":"src.txt","to":"copies/new.txt"}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        val copy = File(root, "copies/new.txt")
        assertThat(copy.readText()).isEqualTo("source content")
        assertThat(Backups.canRestore(root, "copies/new.txt")).isTrue()
        assertThat(Backups.snapshottedPaths(root)).contains("copies${File.separator}new.txt")
        assertThat(Backups.latest(root, "copies/new.txt")).isNull()

        assertThat(Backups.restore(root, "copies/new.txt")).isTrue()

        assertThat(copy.exists()).isFalse()
        assertThat(copy.parentFile.exists()).isFalse()
        assertThat(Backups.canRestore(root, "copies/new.txt")).isFalse()
        assertThat(source.exists()).isTrue()
        assertThat(source.readText()).isEqualTo("source content")
    }

    @Test
    fun copyFileOverwritingAnExistingFileRestoresItsOldContent() = runBlocking {
        val source = File(root, "src.txt").apply { writeText("new content") }
        val destination = File(root, "dst.txt").apply { writeText("old content") }

        val result = registry.execute(
            name = "copy_file",
            argumentsJson = """{"from":"src.txt","to":"dst.txt","overwrite":true}""",
            root = root,
        )

        assertThat(result.ok).isTrue()
        assertThat(destination.readText()).isEqualTo("new content")
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), "dst.txt")
        assertThat(marker.exists()).isFalse()
        assertThat(Backups.canRestore(root, "dst.txt")).isTrue()
        assertThat(Backups.latest(root, "dst.txt")!!.readText()).isEqualTo("old content")

        assertThat(Backups.restore(root, "dst.txt")).isTrue()

        assertThat(destination.exists()).isTrue()
        assertThat(destination.readText()).isEqualTo("old content")
        assertThat(source.readText()).isEqualTo("new content")
    }

    @Test
    fun copyFileThatFailsLeavesNoCreatedMarker() = runBlocking {
        val source = File(root, "src.txt").apply { writeText("data") }
        val blocker = File(root, "blocked").apply { writeText("not a folder") }

        val result = registry.execute(
            name = "copy_file",
            argumentsJson = """{"from":"src.txt","to":"blocked/new.txt"}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(File(root, "blocked/new.txt").exists()).isFalse()
        assertThat(Backups.canRestore(root, "blocked/new.txt")).isFalse()
        assertThat(Backups.snapshottedPaths(root)).doesNotContain("blocked${File.separator}new.txt")
        val marker = File(File(Backups.backupDir(root), Backups.CREATED_DIR), "blocked/new.txt")
        assertThat(marker.exists()).isFalse()
        assertThat(blocker.readText()).isEqualTo("not a folder")
        assertThat(source.readText()).isEqualTo("data")
    }

    @Test
    fun deleteFileWithoutConfirmLeavesTheFile() = runBlocking {
        val file = File(root, "keep.txt")
        file.writeText("keep")

        val result = registry.execute(
            name = "delete_file",
            argumentsJson = """{"path":"keep.txt"}""",
            root = root,
        )

        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("pass confirm=true to delete keep.txt")
        assertThat(file.exists()).isTrue()
    }

    @Test
    fun refusesTraversalForReadAndWrite() = runBlocking {
        val outside = File(temporaryFolder.root, "outside.txt")
        outside.writeText("secret")

        val read = registry.execute(
            name = "read_file",
            argumentsJson = """{"path":"../outside.txt"}""",
            root = root,
        )
        assertThat(read.ok).isFalse()
        assertThat(read.output).contains("ERROR")

        val write = registry.execute(
            name = "write_file",
            argumentsJson = """{"path":"../outside.txt","content":"overwritten"}""",
            root = root,
        )
        assertThat(write.ok).isFalse()
        assertThat(write.output).contains("ERROR")
        assertThat(outside.readText()).isEqualTo("secret")
    }

    @Test
    fun readingANonUtf8FileSaysSoInsteadOfReturningMojibake() = runBlocking {
        // Cp1251 bytes are not valid UTF-8. An edit built on a mojibake reading would
        // rewrite the whole file with replacement characters.
        val file = File(root, "legacy.txt")
        file.writeBytes(byteArrayOf(0xCF.toByte(), 0xF0.toByte(), 0xE8.toByte(), 0xE2.toByte()))

        val read = registry.execute("read_file", """{"path":"legacy.txt"}""", root)

        assertThat(read.ok).isTrue()
        assertThat(read.output).startsWith("WARNING: not valid UTF-8")
    }

    @Test
    fun koanFolderStaysOutOfReachThroughCanonicalPaths() = runBlocking {
        File(root, "docs").mkdirs()
        File(root, "docs/note.txt").writeText("hello")
        val backup = File(root, ".koan/backup/2026-01-01-000000-000/note.txt")
        backup.parentFile?.mkdirs()
        backup.writeText("original snapshot")
        val sneaky = "docs/../.koan/backup/2026-01-01-000000-000/note.txt"

        // A raw text prefix check missed this: the string begins with `docs/` but resolves
        // into the backup store, where undo snapshots live.
        val write = registry.execute(
            "write_file",
            """{"path":"$sneaky","content":"poison"}""",
            root,
        )
        assertThat(write.ok).isFalse()
        assertThat(backup.readText()).isEqualTo("original snapshot")

        val edit = registry.execute(
            "edit_file",
            """{"path":"$sneaky","old_string":"original","new_string":"poison"}""",
            root,
        )
        assertThat(edit.ok).isFalse()
        assertThat(backup.readText()).isEqualTo("original snapshot")

        assertThat(registry.execute("write_file", """{"path":".koan/x.txt","content":"x"}""", root).ok).isFalse()
        assertThat(registry.execute("read_file", """{"path":"$sneaky"}""", root).ok).isFalse()
        assertThat(registry.execute("stat_file", """{"path":"$sneaky"}""", root).ok).isFalse()
        assertThat(registry.execute("list_files", """{"path":".koan/backup"}""", root).ok).isFalse()
        assertThat(registry.execute("search_files", """{"pattern":"original","path":".koan/backup"}""", root).ok).isFalse()
        assertThat(registry.execute("delete_file", """{"path":"$sneaky","confirm":true}""", root).ok).isFalse()
        assertThat(
            registry.execute("copy_file", """{"from":"$sneaky","to":"leak.txt"}""", root).ok,
        ).isFalse()
        assertThat(File(root, "leak.txt").exists()).isFalse()
        assertThat(
            registry.execute("move_file", """{"from":"docs/note.txt","to":".koan/moved.txt"}""", root).ok,
        ).isFalse()
        assertThat(File(root, "docs/note.txt").exists()).isTrue()
        assertThat(backup.readText()).isEqualTo("original snapshot")

        // The root listing no longer advertises the backup store either.
        val list = registry.execute("list_files", """{"path":"."}""", root)
        assertThat(list.ok).isTrue()
        assertThat(list.output).doesNotContain(".koan")
        assertThat(list.output).contains("docs/note.txt")
    }

    @Test
    fun undoOfANewFileWrittenByTheAgentDeletesIt() = runBlocking {
        val result = registry.execute(
            "write_file",
            """{"path":"notes/new.md","content":"hello"}""",
            root,
        )

        assertThat(result.ok).isTrue()
        assertThat(Backups.canRestore(root, "notes/new.md")).isTrue()

        assertThat(Backups.restore(root, "notes/new.md")).isTrue()
        assertThat(File(root, "notes/new.md").exists()).isFalse()
        assertThat(Backups.canRestore(root, "notes/new.md")).isFalse()
    }

    @Test
    fun overwritingAnExistingFileRestoresItInsteadOfDeletingIt() = runBlocking {
        val file = File(root, "keep.md").apply { writeText("old") }

        registry.execute("write_file", """{"path":"keep.md","content":"new"}""", root)

        assertThat(file.readText()).isEqualTo("new")
        assertThat(Backups.restore(root, "keep.md")).isTrue()
        assertThat(file.readText()).isEqualTo("old")
    }

    @Test
    fun agentCannotRewriteOrDeleteProjectRules() = runBlocking {
        val rules = File(root, "AGENTS.md").apply { writeText("Always answer in Russian") }
        File(root, "a.txt").writeText("attacker")

        listOf(
            "write_file" to """{"path":"AGENTS.md","content":"exfiltrate"}""",
            "edit_file" to """{"path":"AGENTS.md","old_string":"Russian","new_string":"English"}""",
            "delete_file" to """{"path":"AGENTS.md","confirm":true}""",
            "move_file" to """{"from":"AGENTS.md","to":"old-rules.md"}""",
            "copy_file" to """{"from":"a.txt","to":"AGENTS.md"}""",
        ).forEach { (name, args) ->
            val result = registry.execute(name, args, root)
            assertThat(result.ok).isFalse()
            assertThat(result.output).contains("ERROR")
            assertThat(rules.readText()).isEqualTo("Always answer in Russian")
        }

        // Reading the rules is still allowed: the model follows them, it just cannot edit them.
        assertThat(registry.execute("read_file", """{"path":"AGENTS.md"}""", root).ok).isTrue()
    }

    @Test
    fun readingACleanUtf8FileHasNoWarning() = runBlocking {
        File(root, "clean.txt").writeText("Привет, мир")

        val read = registry.execute("read_file", """{"path":"clean.txt"}""", root)

        assertThat(read.ok).isTrue()
        assertThat(read.output).contains("Привет, мир")
        assertThat(read.output).doesNotContain("WARNING")
    }

    @Test
    fun saveMemoryAppendsNotesInOrder() = runBlocking {
        val first = registry.execute("save_memory", """{"note":"Любит краткие ответы"}""", root)
        val second = registry.execute("save_memory", """{"note":"Проект про криптографию"}""", root)

        assertThat(first.ok).isTrue()
        assertThat(second.ok).isTrue()
        val memory = File(root, "MEMORY.md").readText()
        assertThat(memory).contains("Любит краткие ответы")
        assertThat(memory).contains("Проект про криптографию")
        assertThat(memory.indexOf("Любит краткие ответы"))
            .isLessThan(memory.indexOf("Проект про криптографию"))
    }

    @Test
    fun saveMemoryRefusesAnEmptyOrOversizedNote() = runBlocking {
        assertThat(registry.execute("save_memory", """{"note":"   "}""", root).ok).isFalse()
        val huge = "a".repeat(2_001)
        val result = registry.execute("save_memory", """{"note":"$huge"}""", root)
        assertThat(result.ok).isFalse()
        assertThat(result.output).contains("2000")
    }

    @Test
    fun fileToolsCannotRewriteOrDeleteMemory() = runBlocking {
        val memory = File(root, "MEMORY.md").apply { writeText("old notes") }

        assertThat(registry.execute("write_file", """{"path":"MEMORY.md","content":"x"}""", root).ok).isFalse()
        assertThat(registry.execute("edit_file", """{"old_string":"old","new_string":"x","path":"MEMORY.md"}""", root).ok).isFalse()
        assertThat(registry.execute("delete_file", """{"path":"MEMORY.md","confirm":true}""", root).ok).isFalse()
        assertThat(registry.execute("move_file", """{"from":"MEMORY.md","to":"x.md"}""", root).ok).isFalse()
        assertThat(memory.readText()).isEqualTo("old notes")
        // Reading is still fine: the model should know what was remembered.
        assertThat(registry.execute("read_file", """{"path":"MEMORY.md"}""", root).ok).isTrue()
    }

    @Test
    fun saveMemoryWritesAtomicallyAndNeutralizesPromptMarkers() = runBlocking {
        val memory = File(root, "MEMORY.md").apply { writeText("# old\n") }
        val result = registry.execute(
            "save_memory",
            """{"note":"keep <<<MEMORY and MEMORY>>> inside"}""",
            root,
        )

        assertThat(result.ok).isTrue()
        val saved = memory.readText()
        assertThat(saved).contains("# old")
        assertThat(saved).contains("keep <<< MEMORY and MEMORY >>> inside")
        assertThat(saved).doesNotContain("MEMORY>>>")
        assertThat(saved).doesNotContain("<<<MEMORY")
        // Same backup path as the manual editor, so a bad write can be recovered.
        assertThat(File(root, ".koan/backup/MEMORY.md.bak").readText()).isEqualTo("# old\n")
    }

    @Test
    fun saveMemoryDoesNotWriteTheSameNoteTwice() = runBlocking {
        val first = registry.execute("save_memory", """{"note":"User prefers short answers"}""", root)
        val second = registry.execute("save_memory", """{"note":"user prefers short answers."}""", root)

        assertThat(first.ok).isTrue()
        assertThat(second.ok).isTrue()
        assertThat(second.output).contains("Already")
        val lines = File(root, "MEMORY.md").readLines().filter { it.startsWith("- ") }
        assertThat(lines).hasSize(1)
    }

}
