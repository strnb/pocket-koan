package app.pocketkoan.tools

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
            "create_docx",
            "create_pdf",
        )
    }

    @Test
    fun runPythonIsOnlyAdvertisedWhenTheRuntimeExists() {
        val withoutPython = ToolRegistry(python = null).specs.map { it.function.name }
        assertThat(withoutPython).doesNotContain("run_python")
    }
}
