package app.pocketkoan.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchLikeEscapeTest {

    @Test
    fun wildcardsBecomeLiteralText() {
        assertThat(escapeLike("100%")).isEqualTo("100\\%")
        assertThat(escapeLike("a_b")).isEqualTo("a\\_b")
    }

    @Test
    fun backslashIsEscapedFirst() {
        assertThat(escapeLike("a\\b")).isEqualTo("a\\\\b")
        assertThat(escapeLike("\\%")).isEqualTo("\\\\\\%")
    }

    @Test
    fun ordinaryTextIsUntouched() {
        assertThat(escapeLike("eigenvalue")).isEqualTo("eigenvalue")
        assertThat(escapeLike("Собственные значения"))
            .isEqualTo("Собственные значения")
    }
}
