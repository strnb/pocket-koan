package app.pocketkoan.agent

import app.pocketkoan.api.ApiJson
import app.pocketkoan.files.Attachment
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** One attachment of a queued turn, as it is written to disk. */
@Serializable
private data class StoredFile(
    val path: String,
    val name: String,
    val mime: String,
    val size: Long,
)

/** One queued turn as it is written to disk. */
@Serializable
private data class StoredTurn(
    val text: String,
    val files: List<StoredFile> = emptyList(),
    val mode: String = "build",
    val rules: String? = null,
)

/** A session's queue as it is written to disk. */
@Serializable
private data class StoredQueue(
    val sessionId: String,
    val turns: List<StoredTurn>,
)

/**
 * Keeps the send-while-running queue on disk.
 *
 * The queue used to live only in memory, so a process death between "Send" and the pump
 * lost the message with no trace. A queued turn is a message the user already pressed Send
 * on, and it must not vanish. Restored on app start, removed as each turn is taken.
 */
class QueueStore(private val file: File) {

    private val lock = Any()

    fun load(): Map<String, List<QueuedTurn>> {
        if (!file.isFile) return emptyMap()
        return runCatching {
            val text = file.readText()
            val queues = ApiJson.decodeFromString(
                ListSerializer(StoredQueue.serializer()),
                text,
            )
            queues.associate { queue ->
                queue.sessionId to queue.turns.mapIndexed { index, turn ->
                    QueuedTurn(
                        id = index + 1,
                        text = turn.text,
                        attachments = turn.files.map { stored ->
                            Attachment(
                                relativePath = stored.path,
                                name = stored.name,
                                mime = stored.mime,
                                size = stored.size,
                            )
                        },
                        mode = AgentMode.from(turn.mode),
                        rules = turn.rules,
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    /** Writes every non-empty queue; an empty map removes the file. */
    fun save(queues: Map<String, List<QueuedTurn>>) {
        synchronized(lock) {
            val stored = queues
                .filterValues { it.isNotEmpty() }
                .map { (sessionId, turns) ->
                    StoredQueue(
                        sessionId = sessionId,
                        turns = turns.map { turn ->
                            StoredTurn(
                                text = turn.text,
                                // Every attachment, not just the first: a turn with three
                                // photos used to come back with one and no warning.
                                files = turn.attachments.map { attachment ->
                                    StoredFile(
                                        path = attachment.relativePath,
                                        name = attachment.name,
                                        mime = attachment.mime,
                                        size = attachment.size,
                                    )
                                },
                                mode = turn.mode.storageValue,
                                rules = turn.rules,
                            )
                        },
                    )
                }
            runCatching {
                file.parentFile?.mkdirs()
                if (stored.isEmpty()) {
                    file.delete()
                } else {
                    val temp = File(file.parentFile, "${file.name}.tmp")
                    temp.writeText(
                        ApiJson.encodeToString(ListSerializer(StoredQueue.serializer()), stored),
                    )
                    if (!temp.renameTo(file)) {
                        file.delete()
                        temp.renameTo(file)
                    }
                }
            }
        }
    }
}
