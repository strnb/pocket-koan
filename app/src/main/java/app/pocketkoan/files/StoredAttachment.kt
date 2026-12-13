package app.pocketkoan.files

import app.pocketkoan.api.ApiJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * An attachment as it is stored on a message.
 *
 * It holds a reference, never the pixels: Room must not carry base64, and the file already
 * lives in the project folder. [order] is the order the user chose, and it is the same order
 * the UI, the wire request and the export use.
 */
@Serializable
data class StoredAttachment(
    /** Path relative to the project root, e.g. `uploads/171234-photo.jpg`. */
    val path: String,
    val name: String,
    val mime: String,
    val size: Long,
    val order: Int = 0,
    // Kept for stored JSON compatibility and future use in the editor.
    // shortcut: never populated by the request path, which estimates from the prepared
    // copy's bytes instead; fill these if a feature ever needs real dimensions.
    val width: Int? = null,
    val height: Int? = null,
) {
    val isImage: Boolean get() = mime.startsWith("image/") && mime != "application/pdf"
}

/**
 * One place for every attachment limit.
 *
 * The old code had three answers to the same question: the gallery allowed ten photos, the
 * store silently kept four, and the run kept six. A user could pick ten and send four with
 * no warning. Now the UI, the importer, the queue and the request all read these numbers.
 */
object AttachmentPolicy {

    /** Photos a message may carry. The gallery stops at this number with a message. */
    const val MAX_PHOTOS = 10

    /** Attachments of any kind a message may carry (photos, documents). */
    const val MAX_ATTACHMENTS = 12

    /** Source file cap; unchanged from before. */
    const val MAX_SOURCE_BYTES = 20L * 1024 * 1024

    /** Longest side of the API copy of an image. */
    const val IMAGE_MAX_SIDE = 1_536

    /** JPEG quality of the API copy. */
    const val IMAGE_QUALITY = 85

    /**
     * Upper bound on a prepared API copy, used only before the copy exists.
     *
     * A 1536 px JPEG at quality 85 stays well under this; the original file may be many
     * times larger, and budgeting from the original dropped every real camera photo.
     */
    const val IMAGE_COPY_ESTIMATE_BYTES = 700_000L

    /**
     * Images sent for the *whole* context, not per message.
     *
     * A ten-photo question is fine; sending ten photos from every earlier turn is not. The
     * budget walks the history newest-first and stops here.
     */
    const val MAX_IMAGES_IN_CONTEXT = 10

    /**
     * Base64 characters of images in one request. Ten prepared copies at the estimate above
     * come to about 9.3 million, so this leaves a little headroom.
     */
    const val MAX_IMAGE_CHARS_IN_CONTEXT = 10_000_000

    fun attachmentLimitReached(current: Int): Boolean = current >= MAX_ATTACHMENTS

    /** Cache file name for a prepared copy; changes when the source or the settings do. */
    fun cacheName(file: java.io.File, maxSide: Int, quality: Int): String {
        val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        return Integer.toHexString(key.hashCode()) + "-" + file.length() + "-$maxSide-$quality.jpg"
    }

    /**
     * Base64 characters the prepared copy will occupy, without preparing it.
     *
     * Uses the cached copy when it exists, otherwise a bounded estimate. Budgeting from the
     * original file was the bug that dropped every real camera photo: a 6 MB JPEG estimated
     * larger than the whole budget.
     */
    fun preparedChars(file: java.io.File, cached: java.io.File?): Long {
        val bytes = when {
            cached != null && cached.isFile && cached.length() > 0 -> cached.length()
            else -> minOf(file.length(), IMAGE_COPY_ESTIMATE_BYTES)
        }
        // Base64 is 4/3 of the bytes.
        return (bytes * 4) / 3
    }
}

/** JSON helpers: one format for Room, export and the wire layer. */
object StoredAttachments {

    private val serializer = ListSerializer(StoredAttachment.serializer())

    fun encode(list: List<StoredAttachment>): String? =
        list.takeIf { it.isNotEmpty() }?.let { ApiJson.encodeToString(serializer, it) }

    /** A broken or hand-edited column must not take the chat down. */
    fun decode(json: String?): List<StoredAttachment> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { ApiJson.decodeFromString(serializer, json) }.getOrDefault(emptyList())
    }

    fun fromAttachments(attachments: List<Attachment>): List<StoredAttachment> =
        attachments.mapIndexed { index, attachment ->
            StoredAttachment(
                path = attachment.relativePath,
                name = attachment.name,
                mime = attachment.mime,
                size = attachment.size,
                order = index,
            )
        }

    fun toAttachments(stored: List<StoredAttachment>): List<Attachment> =
        stored.sortedBy { it.order }.map {
            Attachment(
                relativePath = it.path,
                name = it.name,
                mime = it.mime,
                size = it.size,
            )
        }
}
