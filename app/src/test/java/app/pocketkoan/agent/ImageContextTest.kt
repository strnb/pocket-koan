package app.pocketkoan.agent

import app.pocketkoan.api.WireMessage
import app.pocketkoan.files.AttachmentPolicy
import app.pocketkoan.files.StoredAttachment
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImageContextTest {

    private fun image(order: Int, path: String = "uploads/$order.jpg") = StoredAttachment(
        path = path,
        name = "photo$order.jpg",
        mime = "image/jpeg",
        size = 200_000,
        order = order,
    )

    private fun message(vararg images: StoredAttachment) = WireMessage(
        role = "user",
        content = "text",
        attachments = images.toList(),
    )

    /** The production estimate: a prepared copy, never the original size. */
    private fun estimate(attachment: StoredAttachment): Long =
        minOf(attachment.size, AttachmentPolicy.IMAGE_COPY_ESTIMATE_BYTES) * 4 / 3

    @Test
    fun everyMessageFitsWhenTheBudgetIsLargeEnough() {
        val plan = ImageContext.plan(
            listOf(message(image(0)), message(image(1)), message(image(2))),
            ::estimate,
        )

        assertThat(plan.byMessageIndex.keys).containsExactly(0, 1, 2)
        assertThat(plan.droppedMessages).isEqualTo(0)
    }

    @Test
    fun imagesFromTheSameMessageStayTogether() {
        val plan = ImageContext.plan(
            listOf(message(image(0), image(1), image(2))),
            ::estimate,
        )

        assertThat(plan.byMessageIndex[0]).hasSize(3)
    }

    @Test
    fun theCountBudgetStopsAtTheOldestThatFits() {
        // Fifteen messages with one photo each: only the newest ten may go.
        val messages = (0 until 15).map { index -> message(image(index)) }

        val plan = ImageContext.plan(messages, ::estimate)

        val total = plan.byMessageIndex.values.sumOf { it.size }
        assertThat(total).isAtMost(AttachmentPolicy.MAX_IMAGES_IN_CONTEXT)
        assertThat(plan.byMessageIndex.keys.min())
            .isEqualTo(15 - AttachmentPolicy.MAX_IMAGES_IN_CONTEXT)
    }

    @Test
    fun aRealSixMegabytePhotoStillFits() {
        // This is the regression: the budget used to use the original 6 MB, which exceeded
        // the whole cap and dropped the newest message's photos entirely.
        val big = StoredAttachment(
            path = "uploads/big.jpg",
            name = "big.jpg",
            mime = "image/jpeg",
            size = 6_000_000,
        )
        val plan = ImageContext.plan(listOf(message(big)), ::estimate)

        assertThat(plan.byMessageIndex.keys).containsExactly(0)
        assertThat(plan.droppedMessages).isEqualTo(0)
    }

    @Test
    fun aPayloadOverTheCapDropsWholeMessagesOnly() {
        // Ten prepared copies already exceed the char budget: they are dropped together,
        // never cut in half.
        val plan = ImageContext.plan(
            listOf(message(*(0 until 10).map { image(it) }.toTypedArray())),
            sizeOf = { AttachmentPolicy.MAX_IMAGE_CHARS_IN_CONTEXT.toLong() },
        )

        assertThat(plan.byMessageIndex).isEmpty()
        assertThat(plan.droppedMessages).isEqualTo(1)
    }

    @Test
    fun aMessageWithoutImagesIsSkipped() {
        val plan = ImageContext.plan(
            listOf(message(), WireMessage(role = "assistant", content = "ok"), message(image(0))),
            ::estimate,
        )

        assertThat(plan.byMessageIndex.keys).containsExactly(2)
    }

    @Test
    fun documentsCountAsNoImages() {
        val pdf = StoredAttachment(
            path = "uploads/doc.pdf",
            name = "doc.pdf",
            mime = "application/pdf",
            size = 500_000,
        )
        val plan = ImageContext.plan(listOf(message(pdf)), ::estimate)

        assertThat(plan.byMessageIndex).isEmpty()
    }
}
