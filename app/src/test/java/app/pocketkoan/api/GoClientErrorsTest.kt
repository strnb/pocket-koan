package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GoClientErrorsTest {

    @Test
    fun mapsAuthenticationAndRateLimitErrors() {
        assertThat(GoClient.httpErrorMessage(401, "")).contains("Ключ")
        assertThat(GoClient.httpErrorMessage(403, "")).contains("Go")
        assertThat(GoClient.httpErrorMessage(429, "")).contains("Лимит")
        assertThat(GoClient.httpErrorMessage(503, "busy")).contains("Ошибка сервера")
        assertThat(GoClient.httpErrorMessage(503, "busy")).contains("busy")
    }
}
