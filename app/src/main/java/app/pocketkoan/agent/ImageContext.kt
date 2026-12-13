package app.pocketkoan.agent

import app.pocketkoan.api.WireMessage
import app.pocketkoan.files.AttachmentPolicy
import app.pocketkoan.files.StoredAttachment

/**
 * Chooses which messages in the conversation get their images sent.
 *
 * Old behaviour sent images only for the newest turn, so a retry or a follow-up question
 * lost them. Sending every image from every turn is worse: a ten-photo question repeated
 * five times is tens of megabytes. This walks the history newest-first and takes whole
 * messages until the count or the payload budget is spent. Older images are dropped, never
 * cut in half, so the JSON stays valid.
 */
object ImageContext {

    /** Messages whose images survive, with the images in the user's order. */
    data class Plan(
        val byMessageIndex: Map<Int, List<StoredAttachment>>,
        val droppedMessages: Int,
    )

    /**
     * @param messages the conversation as it will be sent, in order.
     * @param sizeOf the file size of one attachment, used for the payload budget.
     */
    fun plan(
        messages: List<WireMessage>,
        sizeOf: (StoredAttachment) -> Long,
    ): Plan {
        val picked = LinkedHashMap<Int, List<StoredAttachment>>()
        var images = 0
        var chars = 0L
        var dropped = 0

        for (index in messages.indices.reversed()) {
            val message = messages[index]
            val imagesHere = message.attachments.filter { it.isImage }
            if (imagesHere.isEmpty()) continue

            // Base64 is about 4/3 of the bytes plus the header.
            val estimate = imagesHere.sumOf { (sizeOf(it) * 4) / 3 }
            val fitsCount = images + imagesHere.size <= AttachmentPolicy.MAX_IMAGES_IN_CONTEXT
            val fitsBytes = chars + estimate <= AttachmentPolicy.MAX_IMAGE_CHARS_IN_CONTEXT
            if (!fitsCount || !fitsBytes) {
                // Older turns are less important, and once this one does not fit the rest
                // are older still: stop instead of filling the budget with scrap ends.
                // The message that did not fit counts as dropped too.
                dropped = (0..index).count { position ->
                    messages[position].attachments.any { it.isImage }
                }
                break
            }
            picked[index] = imagesHere
            images += imagesHere.size
            chars += estimate
        }

        return Plan(picked, dropped)
    }
}
