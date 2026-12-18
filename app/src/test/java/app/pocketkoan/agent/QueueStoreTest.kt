package app.pocketkoan.agent

import app.pocketkoan.files.Attachment
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QueueStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val file: File get() = File(temp.root, "queued.json")

    private fun attachment(name: String) = Attachment(
        relativePath = "uploads/$name",
        name = name,
        mime = "image/jpeg",
        size = 100,
    )

    @Test
    fun aQueuedTurnSurvivesARestart() {
        val store = QueueStore(file)
        store.save(
            mapOf(
                "chat-1" to listOf(
                    QueuedTurn(
                        id = 1,
                        text = "second question",
                        attachments = listOf(attachment("a.jpg")),
                        mode = AgentMode.PLAN,
                        rules = "be short",
                    ),
                ),
            ),
        )

        val restored = QueueStore(file).load()

        val turn = restored["chat-1"]!!.single()
        assertThat(turn.text).isEqualTo("second question")
        assertThat(turn.attachments.single().relativePath).isEqualTo("uploads/a.jpg")
        assertThat(turn.mode).isEqualTo(AgentMode.PLAN)
        assertThat(turn.rules).isEqualTo("be short")
    }

    @Test
    fun everyAttachmentOfAQueuedTurnSurvives() {
        // Only the first attachment used to be written, so three photos came back as one.
        QueueStore(file).save(
            mapOf(
                "chat-1" to listOf(
                    QueuedTurn(
                        id = 1,
                        text = "three photos",
                        attachments = listOf(
                            attachment("a.jpg"),
                            attachment("b.jpg"),
                            attachment("c.jpg"),
                        ),
                    ),
                ),
            ),
        )

        val restored = QueueStore(file).load()["chat-1"]!!.single()

        assertThat(restored.attachments.map { it.name })
            .containsExactly("a.jpg", "b.jpg", "c.jpg").inOrder()
    }

    @Test
    fun severalTurnsKeepTheirOrder() {
        QueueStore(file).save(
            mapOf(
                "chat-1" to listOf(
                    QueuedTurn(1, "first"),
                    QueuedTurn(2, "second"),
                    QueuedTurn(3, "third"),
                ),
            ),
        )

        val restored = QueueStore(file).load()["chat-1"]!!

        assertThat(restored.map { it.text }).containsExactly("first", "second", "third").inOrder()
    }

    @Test
    fun anEmptyQueueRemovesTheFile() {
        val store = QueueStore(file)
        store.save(mapOf("chat-1" to listOf(QueuedTurn(1, "one"))))
        assertThat(file.isFile).isTrue()

        store.save(emptyMap())

        assertThat(file.isFile).isFalse()
    }

    @Test
    fun aBrokenFileLoadsAsNothingInsteadOfCrashing() {
        file.writeText("{not json")

        assertThat(QueueStore(file).load()).isEmpty()
    }

    @Test
    fun aMissingFileLoadsAsNothing() {
        assertThat(QueueStore(file).load()).isEmpty()
    }

    @Test
    fun repeatedSavesReplaceTheFileAtomicallyAndKeepOnlyTheLatestContent() {
        val store = QueueStore(file)
        // Alternate long and short payloads: a non-atomic truncate-then-write could leave
        // a torn file, and an old temp file must never be what the next save keeps.
        repeat(25) { index ->
            val text = if (index % 2 == 0) "v$index-" + "x".repeat(2_000) else "v$index"
            assertThat(store.save(mapOf("chat-1" to listOf(QueuedTurn(1, text))))).isTrue()

            val restored = QueueStore(file).load()["chat-1"]!!.single()
            assertThat(restored.text).isEqualTo(text)
            assertThat(File(temp.root, "${file.name}.tmp").exists()).isFalse()
        }
    }

    @Test
    fun theNewVisionAndInteractionSnapshotSurviveARestart() {
        val store = QueueStore(file)
        store.save(
            mapOf(
                "chat-1" to listOf(
                    QueuedTurn(
                        id = 1,
                        text = "look at this",
                        mode = AgentMode.BUILD,
                        rules = "be kind",
                        forceVision = true,
                        interaction = InteractionMode.CHAT,
                    ),
                ),
            ),
        )

        val restored = QueueStore(file).load()["chat-1"]!!.single()

        assertThat(restored.forceVision).isTrue()
        assertThat(restored.interaction).isEqualTo(InteractionMode.CHAT)
        assertThat(restored.rules).isEqualTo("be kind")
    }

    @Test
    fun anOlderQueueFileWithoutNewFieldsStillLoads() {
        // Format written before interaction/forceVision existed: only text is required.
        file.writeText(
            """[{"sessionId":"chat-1","turns":[{"text":"legacy","mode":"plan"}]}]""",
        )

        val restored = QueueStore(file).load()["chat-1"]!!.single()

        assertThat(restored.text).isEqualTo("legacy")
        assertThat(restored.mode).isEqualTo(AgentMode.PLAN)
        assertThat(restored.forceVision).isFalse()
        assertThat(restored.interaction).isEqualTo(InteractionMode.WORK)
        assertThat(restored.sentAt).isEqualTo(0L)
    }

    @Test
    fun theSendTimeSurvivesARestartSoAnOldDraftCanBeCleared() {
        val store = QueueStore(file)
        store.save(
            mapOf(
                "chat-1" to listOf(
                    QueuedTurn(1, "already sent", sentAt = 1_766_000_000_000L),
                ),
            ),
        )

        val restored = QueueStore(file).load()["chat-1"]!!.single()

        assertThat(restored.sentAt).isEqualTo(1_766_000_000_000L)
    }
}
