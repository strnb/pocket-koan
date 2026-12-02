package app.pocketkoan.ui

import android.text.Spannable
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.MotionEvent
import android.widget.TextView

/**
 * Model output is untrusted text. Markdown links become [URLSpan]s and the default
 * movement method opens whatever scheme is written — including `intent:` URLs that can
 * trigger arbitrary app intents. Only web links are allowed to open.
 */
class SafeLinkMovementMethod : LinkMovementMethod() {

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val layout = widget.layout ?: return super.onTouchEvent(widget, buffer, event)
            var x = event.x.toInt()
            var y = event.y.toInt()
            x -= widget.totalPaddingLeft
            y -= widget.totalPaddingTop
            x += widget.scrollX
            y += widget.scrollY

            val line = layout.getLineForVertical(y)
            val offset = layout.getOffsetForHorizontal(line, x.toFloat())
            val span = buffer.getSpans(offset, offset, ClickableSpan::class.java).firstOrNull()
            if (span != null) {
                if (span is URLSpan && !isSafeUrl(span.url)) return true
                span.onClick(widget)
                return true
            }
        }
        return super.onTouchEvent(widget, buffer, event)
    }

    companion object {
        /** Only http(s) links are opened; everything else is ignored silently. */
        internal fun isSafeUrl(url: String?): Boolean {
            val value = url?.trim()?.lowercase() ?: return false
            return value.startsWith("https://") || value.startsWith("http://")
        }
    }
}
