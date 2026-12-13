package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StoredAttachmentsTest {

    private fun stored(
        path: String,
        order: Int,
        name: String = path.substringAfterLast('/'),
        mime: String = "image/jpeg",
    ) = StoredAttachment(
        path = path,
        name = name,
        mime = mime,
        size = 1024L,
        order = order,
    )

    @Test
    fun encodeDecodeRoundTripKeepsOrderAndFields() {
        val original = listOf(
            stored("uploads/a.jpg", order = 0),
            stored("uploads/b.md", order = 1, name = "b.md", mime = "text/markdown"),
        )

        val json = StoredAttachments.encode(original)

        assertThat(json).isNotNull()
        assertThat(StoredAttachments.decode(json)).isEqualTo(original)
    }

    @Test
    fun emptyListEncodesToNull() {
        assertThat(StoredAttachments.encode(emptyList())).isNull()
    }

    @Test
    fun nullOrBlankJsonDecodesToEmpty() {
        assertThat(StoredAttachments.decode(null)).isEmpty()
        assertThat(StoredAttachments.decode("")).isEmpty()
        assertThat(StoredAttachments.decode("   ")).isEmpty()
    }

    @Test
    fun brokenJsonDecodesToEmptyInsteadOfThrowing() {
        assertThat(StoredAttachments.decode("not json at all")).isEmpty()
        assertThat(StoredAttachments.decode("[{\"path\": ")).isEmpty()
        assertThat(StoredAttachments.decode("[{\"path\": 1, \"name\": true}]")).isEmpty()
        assertThat(StoredAttachments.decode("{\"path\": \"uploads/a.jpg\"}")).isEmpty()
    }

    @Test
    fun fromAttachmentsSetsOrderByIndex() {
        val result = StoredAttachments.fromAttachments(
            listOf(
                Attachment("uploads/a.jpg", "a.jpg", "image/jpeg", 10L),
                Attachment("uploads/b.txt", "b.txt", "text/plain", 20L),
                Attachment("uploads/c.pdf", "c.pdf", "application/pdf", 30L),
            ),
        )

        assertThat(result.map { it.path })
            .containsExactly("uploads/a.jpg", "uploads/b.txt", "uploads/c.pdf")
            .inOrder()
        assertThat(result.map { it.order }).containsExactly(0, 1, 2).inOrder()
        assertThat(result[1].name).isEqualTo("b.txt")
        assertThat(result[1].mime).isEqualTo("text/plain")
        assertThat(result[1].size).isEqualTo(20L)
    }

    @Test
    fun toAttachmentsSortsByOrder() {
        val result = StoredAttachments.toAttachments(
            listOf(
                stored("uploads/third.jpg", order = 2),
                stored("uploads/first.jpg", order = 0),
                stored("uploads/second.jpg", order = 1),
            ),
        )

        assertThat(result.map { it.relativePath })
            .containsExactly("uploads/first.jpg", "uploads/second.jpg", "uploads/third.jpg")
            .inOrder()
    }
}
