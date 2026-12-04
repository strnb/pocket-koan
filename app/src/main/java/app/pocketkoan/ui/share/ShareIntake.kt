package app.pocketkoan.ui.share

import android.content.Intent

/** Text handed to the chat by an Android share or text-selection intent. */
data class SharedText(
    val text: String,
    val subject: String?,
    val looksLikeUrl: Boolean,
    val source: Source,
) {
    enum class Source { SEND, PROCESS_TEXT }
}

object ShareIntake {
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_PROCESS_TEXT = "android.intent.action.PROCESS_TEXT"
    const val TYPE_TEXT = "text/plain"
    const val MAX_CHARS = 20_000

    private const val MAX_SUBJECT_CHARS = 200
    private val BLANK_LINES = Regex("\\n{3,}")
    private val URL_ONLY = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

    fun isSupported(action: String?, type: String?): Boolean = when (action) {
        ACTION_SEND -> isTextType(type)
        ACTION_PROCESS_TEXT -> true
        else -> false
    }

    fun parse(
        action: String?,
        type: String?,
        text: String?,
        subject: String? = null,
    ): SharedText? {
        val source = when (action) {
            ACTION_SEND -> SharedText.Source.SEND
            ACTION_PROCESS_TEXT -> SharedText.Source.PROCESS_TEXT
            else -> return null
        }
        if (!isTextType(type)) return null

        val cleaned = text
            ?.replace("\r\n", "\n")
            ?.replace('\r', '\n')
            ?.trim()
            ?.replace(BLANK_LINES, "\n\n")
            ?.take(MAX_CHARS)
            ?.takeIf { it.isNotBlank() }
            ?: return null

        return SharedText(
            text = cleaned,
            subject = subject?.trim()?.take(MAX_SUBJECT_CHARS)?.takeIf { it.isNotBlank() },
            looksLikeUrl = URL_ONLY.matches(cleaned),
            source = source,
        )
    }

    private fun isTextType(type: String?): Boolean =
        type != null && type.startsWith("text/", ignoreCase = true)
}

/** Thin adapter from an incoming [Intent] to [ShareIntake]. */
object ShareIntentReader {
    fun read(intent: Intent): SharedText? {
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            ?: if (intent.action == ShareIntake.ACTION_PROCESS_TEXT) {
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            } else {
                null
            }
        return ShareIntake.parse(
            action = intent.action,
            type = intent.type,
            text = text?.toString(),
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
        )
    }
}
