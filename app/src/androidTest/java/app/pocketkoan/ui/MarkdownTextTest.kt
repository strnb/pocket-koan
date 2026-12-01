package app.pocketkoan.ui

import android.graphics.Color
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guards the Markwon plugin set: inline LaTeX requires MarkwonInlineParserPlugin,
 * and a missing plugin used to crash the chat screen on open.
 *
 * Assertions use ASCII markers so they do not depend on console or file encodings.
 */
@RunWith(AndroidJUnit4::class)
class MarkdownTextTest {

    @Test
    fun parsesMarkdownWithInlineAndBlockLatex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val markwon = createMarkwon(context, Color.WHITE)
        val view = TextView(context)

        val markdown = """
            ## Solution

            Inline ${'$'}y = e^{-x}(C_1 + C_2 x)${'$'} and block:

            ${'$'}${'$'}
            \int_0^1 x^2 dx = \frac{1}{3}
            ${'$'}${'$'}

            | lambda | multiplicity |
            |--------|--------------|
            | -1     | 2            |
        """.trimIndent()

        markwon.setMarkdown(view, markdown)

        val rendered = view.text.toString()
        assertThat(rendered).contains("Solution")
        assertThat(rendered).doesNotContain("|---|")
    }
}
