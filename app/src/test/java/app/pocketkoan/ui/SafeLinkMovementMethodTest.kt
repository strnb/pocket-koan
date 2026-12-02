package app.pocketkoan.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SafeLinkMovementMethodTest {

    @Test
    fun allowsWebLinks() {
        assertThat(SafeLinkMovementMethod.isSafeUrl("https://opencode.ai/docs")).isTrue()
        assertThat(SafeLinkMovementMethod.isSafeUrl("http://example.com")).isTrue()
        assertThat(SafeLinkMovementMethod.isSafeUrl("  HTTPS://Example.COM/x ")).isTrue()
    }

    @Test
    fun blocksOtherSchemes() {
        assertThat(SafeLinkMovementMethod.isSafeUrl("intent://scan/#Intent;scheme=zxing;end")).isFalse()
        assertThat(SafeLinkMovementMethod.isSafeUrl("javascript:alert(1)")).isFalse()
        assertThat(SafeLinkMovementMethod.isSafeUrl("file:///data/data/app.projects/x")).isFalse()
        assertThat(SafeLinkMovementMethod.isSafeUrl("content://media/external/images/1")).isFalse()
        assertThat(SafeLinkMovementMethod.isSafeUrl("tel:+10000000000")).isFalse()
    }

    @Test
    fun rejectsEmptyAndNull() {
        assertThat(SafeLinkMovementMethod.isSafeUrl(null)).isFalse()
        assertThat(SafeLinkMovementMethod.isSafeUrl("")).isFalse()
        assertThat(SafeLinkMovementMethod.isSafeUrl("   ")).isFalse()
    }
}
