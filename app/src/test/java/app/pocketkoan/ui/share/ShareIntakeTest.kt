package app.pocketkoan.ui.share

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShareIntakeTest {

    @Test
    fun parsesAParagraphFromSend() {
        val shared = ShareIntake.parse(
            action = ShareIntake.ACTION_SEND,
            type = ShareIntake.TYPE_TEXT,
            text = "  A paragraph from the browser.  ",
            subject = "  Page title  ",
        )

        assertThat(shared).isNotNull()
        assertThat(shared!!.text).isEqualTo("A paragraph from the browser.")
        assertThat(shared.subject).isEqualTo("Page title")
        assertThat(shared.source).isEqualTo(SharedText.Source.SEND)
    }

    @Test
    fun recognisesAUrlOnlyShare() {
        assertThat(
            ShareIntake.parse(ShareIntake.ACTION_SEND, ShareIntake.TYPE_TEXT, "HTTPS://example.com/a?b=c")
                ?.looksLikeUrl,
        ).isTrue()
    }

    @Test
    fun doesNotTreatAUrlWithWordsAsUrlOnly() {
        assertThat(
            ShareIntake.parse(
                ShareIntake.ACTION_SEND,
                ShareIntake.TYPE_TEXT,
                "https://example.com is worth reading",
            )?.looksLikeUrl,
        ).isFalse()
    }

    @Test
    fun parsesProcessText() {
        val shared = ShareIntake.parse(
            action = ShareIntake.ACTION_PROCESS_TEXT,
            type = ShareIntake.TYPE_TEXT,
            text = "Selected sentence.",
        )

        assertThat(shared).isNotNull()
        assertThat(shared!!.source).isEqualTo(SharedText.Source.PROCESS_TEXT)
        assertThat(shared.subject).isNull()
    }

    @Test
    fun rejectsAnImageType() {
        assertThat(ShareIntake.isSupported(ShareIntake.ACTION_SEND, "image/png")).isFalse()
        assertThat(ShareIntake.parse(ShareIntake.ACTION_SEND, "image/png", "not an image")).isNull()
    }

    @Test
    fun rejectsBlankText() {
        assertThat(ShareIntake.parse(ShareIntake.ACTION_SEND, ShareIntake.TYPE_TEXT, "  \n\t ")).isNull()
        assertThat(ShareIntake.parse(ShareIntake.ACTION_SEND, ShareIntake.TYPE_TEXT, null)).isNull()
    }

    @Test
    fun truncatesToMaxChars() {
        val long = "x".repeat(ShareIntake.MAX_CHARS + 50)

        val shared = ShareIntake.parse(ShareIntake.ACTION_SEND, ShareIntake.TYPE_TEXT, long)

        assertThat(shared!!.text).hasLength(ShareIntake.MAX_CHARS)
    }

    @Test
    fun collapsesExtraNewlines() {
        val shared = ShareIntake.parse(
            ShareIntake.ACTION_SEND,
            ShareIntake.TYPE_TEXT,
            "a\n\n\n\nb",
        )

        assertThat(shared!!.text).isEqualTo("a\n\nb")
    }

    @Test
    fun rejectsUnknownActions() {
        assertThat(ShareIntake.isSupported("android.intent.action.VIEW", ShareIntake.TYPE_TEXT)).isFalse()
        assertThat(
            ShareIntake.parse("android.intent.action.VIEW", ShareIntake.TYPE_TEXT, "hello"),
        ).isNull()
    }

    @Test
    fun acceptsAnyTextSubtype() {
        assertThat(ShareIntake.isSupported(ShareIntake.ACTION_SEND, "text/html")).isTrue()
    }
}
