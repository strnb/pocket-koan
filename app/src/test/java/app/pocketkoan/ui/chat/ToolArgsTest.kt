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
    fun clipsLongContent() {
        val payload = "x".repeat(9_000)

        assertThat(ToolArgs.display("write_file", """{"path":"a.md","content":"$payload"}""").length)
            .isAtMost(3_000 + 10)
    }

    @Test
    fun makesAShortSummaryForCollapsedCards() {
        val code = """{"code":"import sympy\nprint(1)","timeout_s":30}"""

        assertThat(ToolArgs.summary("run_python", code)).isEqualTo("import sympy")
        assertThat(ToolArgs.summary("write_file", """{"path":"a/b.md"}""")).isEqualTo("a/b.md")
        assertThat(ToolArgs.summary("list_files", "{}")).isEqualTo("list_files")
    }
}
