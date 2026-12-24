package app.pocketkoan.agent

import app.pocketkoan.api.ApiJson
import app.pocketkoan.files.Attachment
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
    val rules: String? = null,
    val forceVision: Boolean = false,
    val interaction: String? = null,
    /** Wall-clock send time; zero for turns written before this field existed. */
    val sentAt: Long = 0L,
    /**
     * Step budget chosen when the message was sent; 0 means unlimited. Older files have
     * no field at all and read as the default 128. The removed Plan/Build `mode` field,
     * if present in an old file, is ignored.
     */
    val stepLimit: Int = AgentLoop.DEFAULT_MAX_STEPS,
    /** Model id at send time; absent in files written by older builds. */
    val model: String? = null,
    /** Network switch at send time; absent in old files, which then use the current one. */
    val networkEnabled: Boolean? = null,
    /** Access level at send time ("read"/"project"/"full"); absent in old files. */
    val toolAccess: String? = null,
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
                        stepLimit = turn.stepLimit.coerceAtLeast(0),
                        rules = turn.rules,
                        forceVision = turn.forceVision,
                        interaction = InteractionMode.from(turn.interaction),
                        sentAt = turn.sentAt,
                        model = turn.model,
                        networkEnabled = turn.networkEnabled,
                        toolAccess = turn.toolAccess?.let { access ->
                            ToolAccess.entries.firstOrNull { it.storageValue == access }
                        },
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    /**
     * Writes every non-empty queue; an empty map removes the file.
     *
     * The new content is written to a temp file and synced before it atomically replaces
     * the old file, so a crash leaves either the previous queue or the new one, never a
     * half-written file. Returns false when the write failed; the old file is kept then.
     */
    fun save(queues: Map<String, List<QueuedTurn>>): Boolean = synchronized(lock) {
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
                            stepLimit = turn.stepLimit.coerceAtLeast(0),
                            rules = turn.rules,
                            forceVision = turn.forceVision,
                            interaction = turn.interaction.storageValue,
                            sentAt = turn.sentAt,
                            model = turn.model,
                            networkEnabled = turn.networkEnabled,
                            toolAccess = turn.toolAccess?.storageValue,
                        )
                    },
                )
            }
        val temp = File(file.parentFile, "${file.name}.tmp")
        runCatching {
            file.parentFile?.mkdirs()
            if (stored.isEmpty()) {
                Files.deleteIfExists(file.toPath())
            } else {
                val bytes = ApiJson.encodeToString(
                    ListSerializer(StoredQueue.serializer()),
                    stored,
                ).toByteArray(Charsets.UTF_8)
                FileOutputStream(temp).use { out ->
                    out.write(bytes)
                    // Without the sync a power loss can leave a renamed empty file.
                    out.fd.sync()
                }
                try {
                    Files.move(
                        temp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        temp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            }
        }.onFailure { temp.delete() }.isSuccess
    }
}
