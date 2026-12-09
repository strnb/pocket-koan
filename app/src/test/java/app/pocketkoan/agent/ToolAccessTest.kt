package app.pocketkoan.agent

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolAccessTest {

    @Test
    fun readOnlyOffersNoWritingAndNoPython() {
        val allowed = allowedTools(ToolAccess.READ_ONLY)

        assertThat(allowed).containsAtLeast("list_files", "read_file", "search_files", "stat_file")
        assertThat(allowed).doesNotContain("write_file")
        assertThat(allowed).doesNotContain("edit_file")
        assertThat(allowed).doesNotContain("run_python")
        assertThat(allowed).doesNotContain("delete_file")
        assertThat(allowed).doesNotContain("move_file")
    }

    @Test
    fun projectLevelAddsWritingButNotDestruction() {
        val allowed = allowedTools(ToolAccess.PROJECT)

        assertThat(allowed).containsAtLeast("write_file", "edit_file", "run_python", "copy_file")
        assertThat(allowed).doesNotContain("delete_file")
        assertThat(allowed).doesNotContain("move_file")
    }

    @Test
    fun fullAccessIsTheOnlyLevelWithDestructiveTools() {
        val allowed = allowedTools(ToolAccess.FULL)

        assertThat(allowed).containsAtLeast("delete_file", "move_file")
        assertThat(allowed).containsAtLeast("write_file", "run_python")
    }

    @Test
    fun levelsNestSoATighterLevelNeverGainsATool() {
        val read = allowedTools(ToolAccess.READ_ONLY)
        val project = allowedTools(ToolAccess.PROJECT)
        val full = allowedTools(ToolAccess.FULL)

        assertThat(project).containsAtLeastElementsIn(read)
        assertThat(full).containsAtLeastElementsIn(project)
    }

    @Test
    fun planModeAddsPythonToTheReadSet() {
        assertThat(PLAN_TOOLS).contains("run_python")
        assertThat(PLAN_TOOLS).contains("read_file")
        assertThat(PLAN_TOOLS).doesNotContain("write_file")
        assertThat(PLAN_TOOLS).doesNotContain("edit_file")
        assertThat(PLAN_TOOLS).doesNotContain("delete_file")
    }

    @Test
    fun everyWriteToolIsARealToolName() {
        // Guards against a typo: a misspelled name would silently allow nothing.
        val expected = setOf(
            "write_file",
            "edit_file",
            "create_docx",
            "create_pdf",
            "run_python",
            "copy_file",
        )
        assertThat(WRITE_TOOLS).containsExactlyElementsIn(expected)
    }

    @Test
    fun storedValuesRoundTrip() {
        ToolAccess.entries.forEach { level ->
            assertThat(ToolAccess.from(level.storageValue)).isEqualTo(level)
        }
        assertThat(ToolAccess.from(null)).isEqualTo(ToolAccess.PROJECT)
        assertThat(ToolAccess.from("garbage")).isEqualTo(ToolAccess.PROJECT)
    }

    @Test
    fun readOnlyRefusesEveryWriteEvenWhenTheModelAsks() {
        listOf("write_file", "edit_file", "create_docx", "delete_file", "run_python").forEach {
            assertThat(isToolPermitted(it, ToolAccess.READ_ONLY, AgentMode.BUILD, true))
                .isFalse()
        }
        assertThat(isToolPermitted("read_file", ToolAccess.READ_ONLY, AgentMode.BUILD, true))
            .isTrue()
    }

    @Test
    fun projectLevelRefusesDestruction() {
        assertThat(isToolPermitted("write_file", ToolAccess.PROJECT, AgentMode.BUILD, true))
            .isTrue()
        assertThat(isToolPermitted("delete_file", ToolAccess.PROJECT, AgentMode.BUILD, true))
            .isFalse()
        assertThat(isToolPermitted("move_file", ToolAccess.PROJECT, AgentMode.BUILD, true))
            .isFalse()
    }

    @Test
    fun fullAccessAllowsDestruction() {
        assertThat(isToolPermitted("delete_file", ToolAccess.FULL, AgentMode.BUILD, true))
            .isTrue()
    }

    @Test
    fun planModeRefusesWritesEvenAtFullAccess() {
        assertThat(isToolPermitted("write_file", ToolAccess.FULL, AgentMode.PLAN, true))
            .isFalse()
        assertThat(isToolPermitted("delete_file", ToolAccess.FULL, AgentMode.PLAN, true))
            .isFalse()
        assertThat(isToolPermitted("read_file", ToolAccess.FULL, AgentMode.PLAN, true))
            .isTrue()
        assertThat(isToolPermitted("run_python", ToolAccess.FULL, AgentMode.PLAN, true))
            .isTrue()
    }

    @Test
    fun theNetworkSwitchBeatsEveryAccessLevel() {
        assertThat(isToolPermitted("fetch_url", ToolAccess.FULL, AgentMode.BUILD, false))
            .isFalse()
        assertThat(isToolPermitted("web_search", ToolAccess.PROJECT, AgentMode.BUILD, false))
            .isFalse()
        assertThat(isToolPermitted("fetch_url", ToolAccess.PROJECT, AgentMode.BUILD, true))
            .isTrue()
        // Plan mode may read the web: those tools never touch the device.
        assertThat(isToolPermitted("web_search", ToolAccess.READ_ONLY, AgentMode.PLAN, true))
            .isTrue()
        // The switch only removes network tools; it never blocks local ones.
        assertThat(isToolPermitted("read_file", ToolAccess.PROJECT, AgentMode.BUILD, false))
            .isTrue()
    }
}
