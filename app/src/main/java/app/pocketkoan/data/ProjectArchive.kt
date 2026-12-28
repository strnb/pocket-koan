package app.pocketkoan.data

import app.pocketkoan.api.ApiJson
import app.pocketkoan.data.db.MessageEntity
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable

/**
 * A whole project in one ZIP: every chat plus the files the agent wrote.
 *
 * The per-chat payload reuses the [SessionExport] schema, so each `chats/001.json` entry
 * is also a valid single-chat export. No Android APIs are used, so this runs in plain
 * JVM unit tests too.
 */
class ProjectArchive {

    /** A decoded project: its name, chats in archive order, and file bytes by relative path. */
    data class Archive(
        val name: String,
        val sessions: List<ArchiveSession>,
        val files: Map<String, ByteArray>,
        /** Attachment entries whose file was not among [files]; the entries themselves stay. */
        val missingAttachments: Int = 0,
    )

    /** One chat inside an archive. */
    data class ArchiveSession(
        val title: String,
        val messages: List<ExportedMessage>,
    )

    /** Outcome of reading an archive. [Failed] never carries partial data. */
    sealed interface Result {
        data class Ok(val archive: Archive) : Result
        data class Failed(val reason: Reason) : Result
    }

    /** Why an archive could not be read. */
    enum class Reason {
        /** The bytes are not a ZIP, or reading it failed. */
        NOT_ZIP,

        /** The archive exceeds a size or entry-count limit. */
        TOO_LARGE,

        /** The manifest or a chat payload is missing, unparsable or from another schema. */
        BAD_MANIFEST,

        /** An entry name could escape the project directory. */
        UNSAFE_PATH,
    }

    /**
     * Writes [sessions] and [files] as a ZIP to [out]. The caller owns [out] and must
     * close it; this method only finishes the ZIP and flushes.
     *
     * Files that are missing, have an unsafe relative path, are larger than 25 MB, or
     * would push the file total past 200 MB are skipped, and the rest is still written.
     */
    fun write(
        projectName: String,
        sessions: List<Pair<String, List<MessageEntity>>>,
        files: List<Pair<String, File>>,
        out: OutputStream,
    ) {
        val now = Instant.now()
        val zip = ZipOutputStream(out, Charsets.UTF_8)

        // An empty chat is not worth an entry, and the reader used to reject the whole
        // archive because of it: "create a chat, export, reinstall, import" produced a
        // backup the app refused.
        val chats = sessions.filter { it.second.isNotEmpty() }
        if (chats.size > MAX_CHATS) {
            throw IllegalStateException("project has more than $MAX_CHATS chats with messages")
        }

        zip.putNextEntry(ZipEntry(MANIFEST_NAME))
        zip.write(
            ApiJson.encodeToString(
                Manifest.serializer(),
                Manifest(
                    schema = SCHEMA,
                    name = projectName,
                    chats = chats.size,
                    createdAt = now.toString(),
                ),
            ).toByteArray(Charsets.UTF_8),
        )
        zip.closeEntry()

        chats.forEachIndexed { index, (title, messages) ->
            val entryName = CHATS_PREFIX + (index + 1).toString().padStart(3, '0') + ".json"
            zip.putNextEntry(ZipEntry(entryName))
            zip.write(
                SessionExport.encode(
                    title = title,
                    messages = messages.map { it.toExported() },
                    app = APP,
                    now = now,
                ).toByteArray(Charsets.UTF_8),
            )
            zip.closeEntry()
        }

        var totalBytes = 0L
        for ((path, file) in files) {
            if (isUnsafePath(path) || isInternal(path) || !file.isFile) continue
            if (file.length() > MAX_FILE_BYTES) continue
            if (totalBytes + file.length() > MAX_BYTES) continue
            val source = runCatching { file.inputStream() }.getOrNull() ?: continue

            zip.putNextEntry(ZipEntry(FILES_PREFIX + path))
            val counting = CountingOutputStream(zip)
            source.use { it.copyTo(counting) }
            totalBytes += counting.count
            zip.closeEntry()
        }

        zip.finish()
        zip.flush()
    }

    /**
     * Reads an archive without writing anything to disk: file bytes are returned in
     * [Archive.files] so the caller decides where they land. Never throws.
     */
    fun read(input: InputStream): Result {
        val buffered = BufferedInputStream(input)
        return try {
            if (hasZipSignature(buffered)) readZip(buffered) else Result.Failed(Reason.NOT_ZIP)
        } catch (_: Exception) {
            Result.Failed(Reason.NOT_ZIP)
        } finally {
            runCatching { buffered.close() }
        }
    }

    private fun readZip(input: InputStream): Result {
        var manifest: Manifest? = null
        val sessions = ArrayList<ArchiveSession>()
        val files = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L

        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (isUnsafePath(name)) return Result.Failed(Reason.UNSAFE_PATH)
                if (entry.isDirectory) continue

                val payload = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    totalBytes += read
                    if (totalBytes > MAX_BYTES) return Result.Failed(Reason.TOO_LARGE)
                    // One huge entry is enough to exhaust the heap even under the total cap.
                    if (payload.size() + read > MAX_FILE_BYTES) return Result.Failed(Reason.TOO_LARGE)
                    payload.write(buffer, 0, read)
                }
                val bytes = payload.toByteArray()

                when {
                    name == MANIFEST_NAME -> {
                        val decoded = runCatching {
                            ApiJson.decodeFromString(
                                Manifest.serializer(),
                                bytes.toString(Charsets.UTF_8),
                            )
                        }.getOrNull() ?: return Result.Failed(Reason.BAD_MANIFEST)
                        if (decoded.schema != SCHEMA) return Result.Failed(Reason.BAD_MANIFEST)
                        manifest = decoded
                    }

                    name.startsWith(CHATS_PREFIX) -> {
                        if (sessions.size >= MAX_CHATS) return Result.Failed(Reason.TOO_LARGE)
                        when (val result = SessionExport.decode(bytes.toString(Charsets.UTF_8))) {
                            is ImportResult.Ok -> sessions +=
                                ArchiveSession(result.session.title, result.session.messages)
                            is ImportResult.Invalid -> {
                                // An older build wrote chats with no messages; skip them
                                // instead of failing the whole restore.
                                if (result.reason == ImportResult.Reason.EMPTY) continue
                                return Result.Failed(
                                    if (result.reason == ImportResult.Reason.TOO_LARGE) {
                                        Reason.TOO_LARGE
                                    } else {
                                        Reason.BAD_MANIFEST
                                    },
                                )
                            }
                        }
                    }

                    name.startsWith(FILES_PREFIX) -> {
                        val relative = name.removePrefix(FILES_PREFIX)
                        if (isUnsafePath(relative)) return Result.Failed(Reason.UNSAFE_PATH)
                        // Backups, undo markers and scratch belong to the app on this device.
                        // Importing them from an archive could plant forged snapshots.
                        if (isInternal(relative)) continue
                        if (files.size >= MAX_FILES) return Result.Failed(Reason.TOO_LARGE)
                        // A foreign archive must not install its own agent rules or memory
                        // as trusted project data. Keep them as inert notes under new names.
                        files[importedName(relative)] = bytes
                    }
                }
            }
        }

        val decoded = manifest ?: return Result.Failed(Reason.BAD_MANIFEST)
        val missing = SessionExport.missingAttachments(sessions.flatMap { it.messages }) {
            files.containsKey(it)
        }
        return Result.Ok(Archive(decoded.name, sessions, files, missing))
    }

    /** Cheap ZIP sanity check, so garbage does not rely on the JDK's lenient parser. */
    private fun hasZipSignature(input: InputStream): Boolean {
        input.mark(4)
        val head = ByteArray(4)
        var read = 0
        while (read < head.size) {
            val count = input.read(head, read, head.size - read)
            if (count < 0) break
            read += count
        }
        input.reset()
        return read >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
    }

    private fun MessageEntity.toExported() = ExportedMessage(
        role = role,
        content = content,
        createdAt = createdAt,
        toolCallsJson = toolCallsJson,
        toolCallId = toolCallId,
        toolName = toolName,
        attachments = app.pocketkoan.files.StoredAttachments.decode(attachmentsJson)
            .map(ExportedAttachment::from),
        durationMs = durationMs,
        generationMs = generationMs,
    )

    /**
     * Keeps ZIP entry names inside the project: no absolute paths, parent hops, dot
     * segments, empty segments or colons. `./AGENTS.md` would otherwise resolve to the
     * project's own rules file on disk under a different map key.
     */
    private fun isUnsafePath(path: String): Boolean {
        val trimmed = path.removeSuffix("/")
        return trimmed.isEmpty() ||
            trimmed.contains("..") ||
            trimmed.startsWith("/") ||
            trimmed.contains('\\') ||
            trimmed.contains(':') ||
            trimmed.contains('\u0000') ||
            trimmed.split('/').any { it.isEmpty() || it == "." }
    }

    /** Foreign rules/memory arrive under inert names instead of taking effect on import. */
    private fun importedName(relative: String): String = when (relative) {
        "AGENTS.md" -> "AGENTS.imported.md"
        "MEMORY.md" -> "MEMORY.imported.md"
        else -> relative
    }

    /** The app's own hidden folder (`.koan`) is never part of an exported or imported project. */
    private fun isInternal(path: String): Boolean {
        val normalized = path.trimStart('/')
        return normalized == ".koan" || normalized.startsWith(".koan/")
    }

    /** Counts streamed bytes without buffering the file. */
    private class CountingOutputStream(private val sink: OutputStream) : OutputStream() {
        var count = 0L
            private set

        override fun write(value: Int) {
            sink.write(value)
            count++
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            sink.write(bytes, offset, length)
            count += length
        }
    }

    @Serializable
    private data class Manifest(
        val schema: Int,
        val name: String,
        val chats: Int,
        val createdAt: String,
    )

    companion object {
        /** Decompressed byte ceiling for a whole archive. */
        /** Total archive budget. Kept low because the reader holds it in memory. */
    const val MAX_BYTES = 64L * 1024 * 1024

        /** Files larger than this are skipped on write. */
        const val MAX_FILE_BYTES = 25L * 1024 * 1024

        /** Maximum number of file entries read from an archive. */
        const val MAX_FILES = 2_000

        /** Maximum number of chats read from an archive. */
        const val MAX_CHATS = 500

        private const val SCHEMA = 1
        private const val APP = "pocket-koan"
        private const val MANIFEST_NAME = "manifest.json"
        private const val CHATS_PREFIX = "chats/"
        private const val FILES_PREFIX = "files/"
    }
}
