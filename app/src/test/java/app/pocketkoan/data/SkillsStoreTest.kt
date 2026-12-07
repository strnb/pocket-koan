package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Before
import org.junit.Test

class SkillsStoreTest {

    private lateinit var root: File
    private lateinit var store: SkillsStore

    @Before
    fun setUp() {
        root = Files.createTempDirectory("pocket-koan-skills").toFile()
        store = SkillsStore(root)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun missingOrEmptyFolderListsNothing() {
        assertThat(SkillsStore(File(root, "missing")).list()).isEmpty()
        assertThat(store.list()).isEmpty()
    }

    @Test
    fun listsMarkdownFilesSortedAndIgnoresOtherFiles() {
        File(root, "beta.md").writeText("Beta body", Charsets.UTF_8)
        File(root, "alpha.md").writeText("Alpha body", Charsets.UTF_8)
        File(root, "notes.txt").writeText("not a skill", Charsets.UTF_8)

        assertThat(store.list().map { it.id }).containsExactly("alpha", "beta").inOrder()
    }

    @Test
    fun nameComesFromHeadingOrFileName() {
        File(root, "with-heading.md").writeText("# My Skill\n\nBody", Charsets.UTF_8)
        File(root, "no-heading.md").writeText("Body", Charsets.UTF_8)

        val byId = store.list().associateBy { it.id }

        assertThat(byId.getValue("with-heading").name).isEqualTo("My Skill")
        assertThat(byId.getValue("no-heading").name).isEqualTo("no heading")
    }

    @Test
    fun saveCreatesFileAndListsSkill() {
        val saved = store.save("My Skill", "body")

        assertThat(saved?.id).isEqualTo("my-skill")
        assertThat(saved?.name).isEqualTo("My Skill")
        assertThat(File(root, "my-skill.md").isFile).isTrue()
        assertThat(store.list().map { it.id }).containsExactly("my-skill")
    }

    @Test
    fun punctuationOnlyNameIsRejectedWithoutWriting() {
        assertThat(store.save("***", "body")).isNull()

        assertThat(root.listFiles().orEmpty()).isEmpty()
        assertThat(store.list()).isEmpty()
    }

    @Test
    fun blankBodyIsRejected() {
        assertThat(store.save("My Skill", " \n\t ")).isNull()

        assertThat(root.listFiles().orEmpty()).isEmpty()
        assertThat(store.list()).isEmpty()
    }

    @Test
    fun deleteRemovesSkillFromList() {
        store.save("My Skill", "body")
        assertThat(store.list().map { it.id }).containsExactly("my-skill")

        store.delete("my-skill")

        assertThat(store.list()).isEmpty()
    }

    @Test
    fun traversalNameStaysInsideTheFolder() {
        val saved = store.save("../../evil", "x")

        assertThat(saved).isNotNull()
        assertThat(saved!!.id).doesNotContain("..")
        assertThat(root.listFiles().orEmpty().map { it.name }).contains("${saved.id}.md")
        assertThat(File(root, "../../evil.md").exists()).isFalse()
    }
}
