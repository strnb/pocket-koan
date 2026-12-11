package app.pocketkoan.agent

import app.pocketkoan.tools.ToolRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolDisplayNameTest {

    /** Every name ToolRegistry.execute() knows, including the optional Python/web tools. */
    private val registryTools = listOf(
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
        "run_python",
        "create_docx",
        "create_pdf",
        "fetch_url",
        "web_search",
        "read_document",
    )

    @Test
    fun everyRegistryToolHasANonEmptyLabel() {
        // The no-argument registry exposes the always-available subset; the test list adds
        // the tools that depend on Python, web access or documents.
        assertThat(ToolRegistry().specs).isNotEmpty()
        for (name in registryTools) {
            assertThat(toolDisplayName(name)).isNotEmpty()
        }
    }

    @Test
    fun mapsToolsToSmallHumanGroups() {
        assertThat(toolDisplayName("run_python")).isEqualTo("Python")
        assertThat(toolDisplayName("fetch_url")).isEqualTo("Network")
        assertThat(toolDisplayName("web_search")).isEqualTo("Network")
        assertThat(toolDisplayName("write_file")).isEqualTo("Files")
        assertThat(toolDisplayName("edit_file")).isEqualTo("Files")
        assertThat(toolDisplayName("read_file")).isEqualTo("Files")
        assertThat(toolDisplayName("list_files")).isEqualTo("Files")
        assertThat(toolDisplayName("search_files")).isEqualTo("Files")
        assertThat(toolDisplayName("stat_file")).isEqualTo("Files")
        assertThat(toolDisplayName("move_file")).isEqualTo("Files")
        assertThat(toolDisplayName("copy_file")).isEqualTo("Files")
        assertThat(toolDisplayName("delete_file")).isEqualTo("Files")
        assertThat(toolDisplayName("create_docx")).isEqualTo("Document")
        assertThat(toolDisplayName("create_pdf")).isEqualTo("Document")
        assertThat(toolDisplayName("read_document")).isEqualTo("Document")
        assertThat(toolDisplayName("view_image")).isEqualTo("Image")
    }

    @Test
    fun unknownToolKeepsItsRawName() {
        assertThat(toolDisplayName("bash")).isEqualTo("bash")
        assertThat(toolDisplayName("some_future_tool")).isEqualTo("some_future_tool")
    }
}
