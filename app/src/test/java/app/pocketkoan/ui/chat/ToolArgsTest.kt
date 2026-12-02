package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolArgsTest {

    @Test
    fun showsPythonCodeInsteadOfJson() {
        val raw = """{"code":"import sympy as sp\nprint(sp.dsolve(...))","timeout_s":60}"""

        val shown = ToolArgs.display("run_python", raw)

        assertThat(shown).startsWith("import sympy as sp")
        assertThat(shown).doesNotContain("\"code\"")
        assertThat(shown).contains("timeout: 60s")
    }

    @Test
    fun showsPathAndContentForWrites() {
        val raw = """{"path":"notes/answer.md","content":"# Ответ"}"""

        val shown = ToolArgs.display("write_file", raw)

        assertThat(shown).contains("notes/answer.md")
        assertThat(shown).contains("# Ответ")
        assertThat(shown).doesNotContain("content")
    }

    @Test
    fun summarisesFileTools() {
        assertThat(ToolArgs.display("read_file", """{"path":"a.md","offset":10,"limit":20}"""))
            .isEqualTo("a.md from line 10, 20 lines")
        assertThat(ToolArgs.display("list_files", """{"path":".","depth":3}"""))
            .contains("depth 3")
        assertThat(ToolArgs.display("list_files", "{}")).isEqualTo("project root")
    }

    @Test
    fun describesADocxCall() {
        val shown = ToolArgs.display(
            "create_docx",
            """{"path":"report.docx","title":"Отчёт","blocks":[]}""",
        )

        assertThat(shown).isEqualTo("report.docx — Отчёт")
    }

    @Test
    fun describesAPdfCallTheSameWay() {
        val shown = ToolArgs.display(
            "create_pdf",
            """{"path":"report.pdf","title":"Отчёт","blocks":[]}""",
        )

        assertThat(shown).isEqualTo("report.pdf — Отчёт")
        assertThat(shown).doesNotContain("blocks")
    }

    @Test
    fun fallsBackToRawTextWhenJsonIsBroken() {
        assertThat(ToolArgs.display("run_python", "not json")).isEqualTo("not json")
        // Empty arguments show the tool name rather than "{}".
        assertThat(ToolArgs.display("create_docx", "")).isEqualTo("create_docx")
    }

    @Test
    fun clipsLongContentKeepingBothEnds() {
        val payload = "start-" + "x".repeat(9_000) + "-end"

        val shown = ToolArgs.display("write_file", """{"path":"a.md","content":"$payload"}""")

        assertThat(shown.length).isLessThan(3_200)
        assertThat(shown).contains("start-")
        assertThat(shown).contains("-end")
    }

    @Test
    fun clipMiddleIsANoOpWhenShortEnough() {
        assertThat(ToolArgs.clipMiddle("abc", 10)).isEqualTo("abc")
    }
}
