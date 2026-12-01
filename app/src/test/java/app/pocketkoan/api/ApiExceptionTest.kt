package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ApiExceptionTest {

    @Test
    fun mapsStatusCodesToKinds() {
        assertThat(ApiException(401).kind()).isEqualTo(ApiErrorKind.AUTH)
        assertThat(ApiException(403).kind()).isEqualTo(ApiErrorKind.FORBIDDEN)
        assertThat(ApiException(404).kind()).isEqualTo(ApiErrorKind.NOT_FOUND)
        assertThat(ApiException(429).kind()).isEqualTo(ApiErrorKind.RATE_LIMIT)
        assertThat(ApiException(503).kind()).isEqualTo(ApiErrorKind.SERVER)
        assertThat(ApiException(418).kind()).isEqualTo(ApiErrorKind.UNKNOWN)
    }

    @Test
    fun extractsNestedErrorMessage() {
        val body = """{"error":{"type":"authentication_error","message":"Invalid credential"}}"""
        assertThat(parseServerDetail(body)).isEqualTo("Invalid credential")
    }

    @Test
    fun fallsBackToErrorTypeWhenMessageIsMissing() {
        val body = """{"error":{"type":"insufficient_quota"}}"""
        assertThat(parseServerDetail(body)).isEqualTo("insufficient_quota")
    }

    @Test
    fun readsFlatMessage() {
        assertThat(parseServerDetail("""{"message":"model not found"}"""))
            .isEqualTo("model not found")
    }

    @Test
    fun returnsNullForNonJsonBodies() {
        assertThat(parseServerDetail("<html>502 Bad Gateway</html>")).isNull()
        assertThat(parseServerDetail("")).isNull()
    }

    @Test
    fun capsLongDetail() {
        val long = "x".repeat(500)
        assertThat(parseServerDetail("""{"message":"$long"}""")!!.length).isEqualTo(200)
    }
}
