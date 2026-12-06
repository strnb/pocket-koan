package app.pocketkoan.data

import app.pocketkoan.data.db.MessageEntity
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectArchiveTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val archive = ProjectArchive()

    private fun message(
        id: String = "m1",
        content: String = "hello",
        role: String = "user",
    ) = MessageEntity(
        id = id,
        sessionId = "s1",
        role = role,
        content = content,
        createdAt = 1_766_000_000_000,
    )

    private fun written(
        sessions: List<Pair<String, List<MessageEntity>>>,
        files: List<Pair<String, File>> = emptyList(),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        archive.write("Pocket Koan", sessions, files, out)
        return out.toByteArray()
    }

    @Test
    fun roundTripPreservesNameChatsMessagesAndFileBytes() {
        val root = temporaryFolder.newFolder("project")
        val note = File(root, "notes/today.md").apply {
            parentFile.mkdirs()
            writeText("# Today")
        }
        val data = File(root, "data.bin").apply {
            writeBytes(byteArrayOf(0, 1, 2, 3))
        }

        val bytes = written(
            sessions = listOf(
                "Trip planning" to listOf(
                    message(id = "m1", content = "Where to?"),
                    message(id = "m2", content = "Kyoto", role = "assistant"),
                ),
                "Groceries" to listOf(message(id = "m3", content = "Milk")),
            ),
            files = listOf("notes/today.md" to note, "data.bin" to data),
        )

        val result = archive.read(ByteArrayInputStream(bytes))

        assertThat(result).isInstanceOf(ProjectArchive.Result.Ok::class.java)
        val decoded = (result as ProjectArchive.Result.Ok).archive
        assertThat(decoded.name).isEqualTo("Pocket Koan")
        assertThat(decoded.sessions.map { it.title })
            .containsExactly("Trip planning", "Groceries")
            .inOrder()
        assertThat(decoded.sessions[0].messages.map { it.content })
            .containsExactly("Where to?", "Kyoto")
            .inOrder()
        assertThat(decoded.sessions[0].messages.map { it.role })
            .containsExactly("user", "assistant")
            .inOrder()
        assertThat(decoded.sessions[1].messages.single().content).isEqualTo("Milk")
        assertThat(decoded.files.keys)
            .containsExactly("notes/today.md", "data.bin")
        assertThat(decoded.files.getValue("notes/today.md").toString(Charsets.UTF_8))
            .isEqualTo("# Today")
        assertThat(decoded.files.getValue("data.bin").asList())
            .isEqualTo(listOf(0.toByte(), 1.toByte(), 2.toByte(), 3.toByte()))
    }

    @Test
    fun chatPayloadIsDecodableBySessionExport() {
        val bytes = written(
            sessions = listOf("Trip planning" to listOf(message(content = "Hello"))),
        )

        val chatJson = zipEntry(bytes, "chats/001.json")

        assertThat(chatJson).isNotNull()
        val result = SessionExport.decode(chatJson!!)
        assertThat(result).isInstanceOf(ImportResult.Ok::class.java)
        val session = (result as ImportResult.Ok).session
        assertThat(session.title).isEqualTo("Trip planning")
        assertThat(session.messages.single().content).isEqualTo("Hello")
    }

    @Test
    fun corruptBytesAreNotZip() {
        val garbage = ByteArray(64) { 0x7F.toByte() }

        assertThat(reasonOf(garbage)).isEqualTo(ProjectArchive.Reason.NOT_ZIP)
    }

    @Test
    fun missingManifestIsBadManifest() {
        val chat = SessionExport.encode(
            title = "Trip",
            messages = listOf(ExportedMessage(role = "user", content = "hi", createdAt = 1)),
            app = "test",
            now = Instant.parse("2026-12-06T10:00:00Z"),
        )

        assertThat(reasonOf(zip("chats/001.json" to chat.toByteArray())))
            .isEqualTo(ProjectArchive.Reason.BAD_MANIFEST)
    }

    @Test
    fun traversalEntryIsRejectedAndCreatesNoFile() {
        val escape = File(temporaryFolder.root.parentFile, "escape.txt")
        escape.delete()
        val bytes = zip(
            "manifest.json" to manifestJson().toByteArray(),
            "../escape.txt" to "boom".toByteArray(),
        )

        assertThat(reasonOf(bytes)).isEqualTo(ProjectArchive.Reason.UNSAFE_PATH)
        assertThat(escape.exists()).isFalse()
    }

    @Test
    fun futureManifestSchemaIsBadManifest() {
        val bytes = zip("manifest.json" to manifestJson(schema = 2).toByteArray())

        assertThat(reasonOf(bytes)).isEqualTo(ProjectArchive.Reason.BAD_MANIFEST)
    }

    @Test
    fun backslashEntryIsRejected() {
        val bytes = zip(
            "manifest.json" to manifestJson().toByteArray(),
            "files\\notes.txt" to "boom".toByteArray(),
        )

        assertThat(reasonOf(bytes)).isEqualTo(ProjectArchive.Reason.UNSAFE_PATH)
    }

    @Test
    fun unsafeWritePathIsSkipped() {
        val root = temporaryFolder.newFolder("project")
        val safe = File(root, "notes.md").apply { writeText("ok") }
        val unsafe = File(root, "escape.md").apply { writeText("no") }

        val bytes = written(
            sessions = listOf("Trip" to listOf(message())),
            files = listOf("../escape.md" to unsafe, "notes.md" to safe),
        )

        val result = archive.read(ByteArrayInputStream(bytes))
        assertThat(result).isInstanceOf(ProjectArchive.Result.Ok::class.java)
        val decoded = (result as ProjectArchive.Result.Ok).archive
        assertThat(decoded.files.keys).containsExactly("notes.md")
        assertThat(decoded.files.getValue("notes.md").toString(Charsets.UTF_8)).isEqualTo("ok")
    }

    private fun reasonOf(bytes: ByteArray): ProjectArchive.Reason {
        val result = archive.read(ByteArrayInputStream(bytes))
        assertThat(result).isInstanceOf(ProjectArchive.Result.Failed::class.java)
        return (result as ProjectArchive.Result.Failed).reason
    }

    private fun zipEntry(bytes: ByteArray, name: String): String? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == name) {
                    return zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        return null
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun manifestJson(
        schema: Int = 1,
        name: String = "Pocket Koan",
        chats: Int = 1,
    ): String =
        """{"schema":$schema,"name":"$name","chats":$chats,"createdAt":"2026-12-06T10:00:00Z"}"""
}
