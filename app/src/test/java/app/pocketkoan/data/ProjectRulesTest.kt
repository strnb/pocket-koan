package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Before
import org.junit.Test

class ProjectRulesTest {

    private lateinit var dir: File
    private val rules = ProjectRules()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("pocket-koan-rules").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun missingFileReadsAsNull() {
        assertThat(rules.read(dir)).isNull()
    }

    @Test
    fun whitespaceOnlyFileReadsAsNull() {
        agentsFile().writeText(" \n\t\n  ", Charsets.UTF_8)

        assertThat(rules.read(dir)).isNull()
    }

    @Test
    fun normalFileIsTrimmed() {
        agentsFile().writeText("\n# Rules\n\nBe careful.\n\n", Charsets.UTF_8)

        assertThat(rules.read(dir)).isEqualTo("# Rules\n\nBe careful.")
    }

    @Test
    fun longFileIsCutOnALineBoundaryAndMarked() {
        agentsFile().writeText(("word ".repeat(7) + "end\n").repeat(300), Charsets.UTF_8)

        val read = rules.read(dir)

        assertThat(read).isNotNull()
        assertThat(read!!.length).isAtMost(ProjectRules.MAX_CHARS + 2)
        assertThat(read).endsWith("\n…")
    }

    @Test
    fun writeThenReadReturnsTheSameText() {
        val text = "# Rules\nBe kind."

        rules.write(dir, text)

        assertThat(rules.read(dir)).isEqualTo(text)
    }

    @Test
    fun blankWriteDeletesTheFile() {
        rules.write(dir, "# Rules")
        assertThat(agentsFile().isFile).isTrue()

        rules.write(dir, "")

        assertThat(agentsFile().exists()).isFalse()
        assertThat(rules.read(dir)).isNull()
    }

    private fun agentsFile() = File(dir, ProjectRules.FILE_NAME)
}
