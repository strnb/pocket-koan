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
    fun projectLevelAddsWritingButNotDestructionOrPython() {
        val allowed = allowedTools(ToolAccess.PROJECT)

        assertThat(allowed).containsAtLeast("write_file", "edit_file", "copy_file")
        assertThat(allowed).doesNotContain("delete_file")
        assertThat(allowed).doesNotContain("move_file")
        // Python is an explicit opt-in, never part of an access level.
        assertThat(allowed).doesNotContain(PYTHON_TOOL)
    }

    @Test
    fun fullAccessIsTheOnlyLevelWithDestructiveTools() {
        val allowed = allowedTools(ToolAccess.FULL)

        assertThat(allowed).containsAtLeast("delete_file", "move_file")
        assertThat(allowed).containsAtLeast("write_file", "copy_file")
        assertThat(allowed).doesNotContain(PYTHON_TOOL)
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
    fun everyWriteToolIsARealToolName() {
        // Guards against a typo: a misspelled name would silently allow nothing.
        val expected = setOf(
            "write_file",
            "edit_file",
            "create_docx",
            "create_pdf",
            "copy_file",
            "save_memory",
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
            assertThat(isToolPermitted(it, ToolAccess.READ_ONLY, true)).isFalse()
        }
        assertThat(isToolPermitted("read_file", ToolAccess.READ_ONLY, true)).isTrue()
    }

    @Test
    fun projectLevelRefusesDestruction() {
        assertThat(isToolPermitted("write_file", ToolAccess.PROJECT, true)).isTrue()
        assertThat(isToolPermitted("delete_file", ToolAccess.PROJECT, true)).isFalse()
        assertThat(isToolPermitted("move_file", ToolAccess.PROJECT, true)).isFalse()
    }

    @Test
    fun fullAccessAllowsDestruction() {
        assertThat(isToolPermitted("delete_file", ToolAccess.FULL, true)).isTrue()
        assertThat(isToolPermitted("move_file", ToolAccess.FULL, true)).isTrue()
    }

    @Test
    fun pythonNeedsTheExplicitSwitchAndAtLeastProjectAccess() {
        // Off by default even at full access.
        listOf(ToolAccess.READ_ONLY, ToolAccess.PROJECT, ToolAccess.FULL).forEach { access ->
            assertThat(isToolPermitted(PYTHON_TOOL, access, true)).isFalse()
        }
        assertThat(isToolPermitted(PYTHON_TOOL, ToolAccess.PROJECT, true, pythonEnabled = true)).isTrue()
        assertThat(isToolPermitted(PYTHON_TOOL, ToolAccess.FULL, true, pythonEnabled = true)).isTrue()
        assertThat(isToolPermitted(PYTHON_TOOL, ToolAccess.READ_ONLY, true, pythonEnabled = true)).isFalse()
        // Chat has no tools even when Python is switched on.
        assertThat(
            isToolPermitted(
                PYTHON_TOOL,
                ToolAccess.FULL,
                true,
                interaction = InteractionMode.CHAT,
                pythonEnabled = true,
            ),
        ).isFalse()
    }

    @Test
    fun theNetworkSwitchBeatsEveryAccessLevel() {
        assertThat(isToolPermitted("fetch_url", ToolAccess.FULL, false)).isFalse()
        assertThat(isToolPermitted("web_search", ToolAccess.PROJECT, false)).isFalse()
        assertThat(isToolPermitted("fetch_url", ToolAccess.PROJECT, true)).isTrue()
        // Network tools never touch the device, so even read-only may search when online.
        assertThat(isToolPermitted("web_search", ToolAccess.READ_ONLY, true)).isTrue()
        // The switch only removes network tools; it never blocks local ones.
        assertThat(isToolPermitted("read_file", ToolAccess.PROJECT, false)).isTrue()
    }

    @Test
    fun chatRefusesEveryToolAtEveryAccessLevelAndNetworkSetting() {
        val everyTool = READ_ONLY_TOOLS + WRITE_TOOLS + DESTRUCTIVE_TOOLS + NETWORK_TOOLS +
            PYTHON_TOOL
        listOf(ToolAccess.READ_ONLY, ToolAccess.PROJECT, ToolAccess.FULL).forEach { access ->
            listOf(true, false).forEach { network ->
                everyTool.forEach { name ->
                    assertThat(
                        isToolPermitted(
                            name = name,
                            access = access,
                            networkEnabled = network,
                            interaction = InteractionMode.CHAT,
                            pythonEnabled = true,
                        ),
                    ).isFalse()
                }
            }
        }
    }

    @Test
    fun workGetsTheToolsItsAccessLevelAllows() {
        listOf("read_file", "write_file", "save_memory").forEach { name ->
            assertThat(
                isToolPermitted(
                    name = name,
                    access = ToolAccess.PROJECT,
                    networkEnabled = true,
                    interaction = InteractionMode.WORK,
                ),
            ).isTrue()
        }
        assertThat(
            isToolPermitted(
                name = "fetch_url",
                access = ToolAccess.FULL,
                networkEnabled = true,
                interaction = InteractionMode.WORK,
            ),
        ).isTrue()
        assertThat(
            isToolPermitted(
                name = "fetch_url",
                access = ToolAccess.FULL,
                networkEnabled = false,
                interaction = InteractionMode.WORK,
            ),
        ).isFalse()
    }

    @Test
    fun interactionModeRoundTripsAndFallsBackToWork() {
        assertThat(InteractionMode.CHAT.storageValue).isEqualTo("chat")
        assertThat(InteractionMode.WORK.storageValue).isEqualTo("work")
        assertThat(InteractionMode.from("chat")).isEqualTo(InteractionMode.CHAT)
        assertThat(InteractionMode.from("work")).isEqualTo(InteractionMode.WORK)
        assertThat(InteractionMode.from(null)).isEqualTo(InteractionMode.WORK)
        assertThat(InteractionMode.from("garbage")).isEqualTo(InteractionMode.WORK)
    }
}
