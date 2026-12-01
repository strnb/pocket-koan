package app.pocketkoan.tools

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PathGuardTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val root: File by lazy {
        temporaryFolder.newFolder("project")
    }

    @Test
    fun resolvesNestedPathInsideRoot() {
        val file = PathGuard.resolve(root, "notes/task.md")
        assertThat(file.path).isEqualTo(File(root, "notes/task.md").canonicalPath)
    }

    @Test
    fun allowsRootItself() {
        val file = PathGuard.resolve(root, ".")
        assertThat(file.path).isEqualTo(root.canonicalPath)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsParentTraversal() {
        PathGuard.resolve(root, "../secrets.txt")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNestedTraversal() {
        PathGuard.resolve(root, "a/../../secrets.txt")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAbsolutePath() {
        PathGuard.resolve(root, File(temporaryFolder.root, "outside.txt").absolutePath)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankPath() {
        PathGuard.resolve(root, "  ")
    }

    @Test
    fun deniesSiblingWithSharedPrefix() {
        val sibling = File(root.parentFile, "${root.name}-other")
        val result = runCatching { PathGuard.resolve(root, "../${sibling.name}/file.txt") }
        assertThat(result.isFailure).isTrue()
    }
}
