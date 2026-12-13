package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The budget used to be computed from the original file size, so a normal 6 MB phone photo
 * estimated larger than the whole image budget and every real photo was dropped. These tests
 * pin the fix in the pure policy, away from Android.
 */
class AttachmentEstimateTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun aRealPhonePhotoFitsTheBudget() {
        // 6 MB is an ordinary camera photo.
        val photo = File(temp.root, "photo.jpg").apply { writeBytes(ByteArray(6_000_000)) }

        val chars = AttachmentPolicy.preparedChars(
            file = photo,
            cached = File(temp.root, AttachmentPolicy.cacheName(photo, 1_536, 85)),
        )

        // One photo must be far below the whole-context cap.
        assertThat(chars).isLessThan(AttachmentPolicy.MAX_IMAGE_CHARS_IN_CONTEXT / 2)
        // And capped by the prepared-copy estimate, not by the original size.
        assertThat(chars).isAtMost(AttachmentPolicy.IMAGE_COPY_ESTIMATE_BYTES * 4 / 3)
    }

    @Test
    fun tenRealPhotosFitTheBudget() {
        val perPhoto = AttachmentPolicy.IMAGE_COPY_ESTIMATE_BYTES * 4 / 3
        val total = perPhoto * AttachmentPolicy.MAX_IMAGES_IN_CONTEXT
        // The budget must cover the worst case the policy allows, or the plan would drop
        // photos the policy said were fine.
        assertThat(total).isAtMost(AttachmentPolicy.MAX_IMAGE_CHARS_IN_CONTEXT)
    }

    @Test
    fun aCachedCopyIsPreferredOverTheEstimate() {
        val photo = File(temp.root, "photo.jpg").apply { writeBytes(ByteArray(6_000_000)) }
        val cached = File(temp.root, AttachmentPolicy.cacheName(photo, 1_536, 85))
        cached.writeBytes(ByteArray(300_000))

        val chars = AttachmentPolicy.preparedChars(photo, cached)

        // 300 000 bytes -> 400 000 base64 chars.
        assertThat(chars).isEqualTo(400_000L)
    }

    @Test
    fun aSmallFileIsNotInflatedToTheEstimate() {
        val small = File(temp.root, "small.png").apply { writeBytes(ByteArray(50_000)) }

        val chars = AttachmentPolicy.preparedChars(small, cached = null)

        assertThat(chars).isEqualTo(50_000L * 4 / 3)
    }

    @Test
    fun theCacheKeyChangesWhenTheSettingsChange() {
        val photo = File(temp.root, "photo.jpg").apply { writeBytes(ByteArray(1_000)) }

        val a = AttachmentPolicy.cacheName(photo, 1_536, 85)
        val b = AttachmentPolicy.cacheName(photo, 1_024, 85)
        val c = AttachmentPolicy.cacheName(photo, 1_536, 75)

        assertThat(a).isNotEqualTo(b)
        assertThat(a).isNotEqualTo(c)
    }
}
