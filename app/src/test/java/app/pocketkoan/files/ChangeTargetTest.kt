package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChangeTargetTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root: File get() = temp.root

    private fun resolve(path: String): File {
        val file = File(root, path).canonicalFile
        require(file.path.startsWith(root.canonicalPath + File.separator))
        return file
    }

    @Test
    fun writeEditAndDeleteUsePath() {
        listOf("write_file", "edit_file", "delete_file").forEach { tool ->
            val relative = ChangeTarget.relative(
                tool,
                """{"path":"notes/a.md"}""",
                ::resolve,
                root,
            )
            assertThat(relative).isEqualTo("notes${File.separator}a.md")
        }
    }

    @Test
    fun moveRestoresTheSourceFile() {
        // A move deletes `from` and creates `to`; undo must put the file back where it was.
        val relative = ChangeTarget.relative(
            "move_file",
            """{"from":"old.md","to":"new.md"}""",
            ::resolve,
            root,
        )
        assertThat(relative).isEqualTo("old.md")
    }

    @Test
    fun copyUndoesTheDestination() {
        // A copy leaves the source alone and creates `to`; undo removes the copy.
        val relative = ChangeTarget.relative(
            "copy_file",
            """{"from":"src.md","to":"copy.md"}""",
            ::resolve,
            root,
        )
        assertThat(relative).isEqualTo("copy.md")
    }

    @Test
    fun documentsUsePath() {
        listOf("create_docx", "create_pdf").forEach { tool ->
            val relative = ChangeTarget.relative(
                tool,
                """{"path":"out/report.docx"}""",
                ::resolve,
                root,
            )
            assertThat(relative).isEqualTo("out${File.separator}report.docx")
        }
    }

    @Test
    fun aToolOutsideTheSetHasNoTarget() {
        assertThat(ChangeTarget.relative("read_file", """{"path":"a.md"}""", ::resolve, root))
            .isNull()
        assertThat(ChangeTarget.relative("run_python", """{"code":"1"}""", ::resolve, root))
            .isNull()
    }

    @Test
    fun theWrongArgumentForTheToolIsRejected() {
        // move_file has no `path`, so passing only `to` must not silently undo the wrong file.
        assertThat(ChangeTarget.relative("move_file", """{"to":"new.md"}""", ::resolve, root))
            .isNull()
    }

    @Test
    fun brokenJsonIsNotACrash() {
        assertThat(ChangeTarget.relative("write_file", "{not json", ::resolve, root)).isNull()
        assertThat(ChangeTarget.relative("write_file", null, ::resolve, root)).isNull()
        assertThat(ChangeTarget.relative("write_file", "[]", ::resolve, root)).isNull()
    }

    @Test
    fun aPathOutsideTheProjectIsRefused() {
        // PathGuard throws for a traversal; the mapping must turn that into null, not a crash.
        assertThat(
            ChangeTarget.relative(
                "write_file",
                """{"path":"../../etc/passwd"}""",
                { throw SecurityException("outside") },
                root,
            ),
        ).isNull()
    }

    @Test
    fun theResultIsRelativeAndUsesTheProjectRoot() {
        val relative = ChangeTarget.relative(
            "write_file",
            """{"path":"deep/dir/file.txt"}""",
            ::resolve,
            root,
        )
        assertThat(relative).isNotNull()
        assertThat(relative!!).doesNotContain(root.absolutePath)
        assertThat(File(root, relative).canonicalPath)
            .isEqualTo(File(root, "deep/dir/file.txt").canonicalPath)
    }
}
