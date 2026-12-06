package app.pocketkoan.ui.chat

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Push-to-talk speech input backed by the device recogniser.
 *
 * [available] is false when the device has no speech recogniser, which is common on
 * emulators. Nothing here requests RECORD_AUDIO: the caller must hold the permission
 * before [start], and a missing permission surfaces as an error that clears [listening].
 */
class VoiceInputState internal constructor(
    private val recognizer: SpeechRecognizer?,
    private val intent: Intent,
    private val onResult: (String) -> Unit,
) {
    private val listeningState = mutableStateOf(false)

    /** True when the device exposes a speech recogniser. */
    val available: State<Boolean> = mutableStateOf(recognizer != null)

    /** True between [start] and the final result, an error or the end of speech. */
    val listening: State<Boolean> = listeningState

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            listeningState.value = false
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
            if (!text.isNullOrBlank()) onResult(text)
        }

        override fun onError(error: Int) {
            listeningState.value = false
        }

        override fun onEndOfSpeech() {
            listeningState.value = false
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    init {
        runCatching { recognizer?.setRecognitionListener(listener) }
    }

    /** Starts listening; does nothing when no recogniser is available. */
    fun start() {
        val recognizer = recognizer ?: return
        listeningState.value = true
        runCatching { recognizer.startListening(intent) }
            .onFailure { listeningState.value = false }
    }

    /** Stops listening and lets the recogniser deliver what it already heard. */
    fun stop() {
        runCatching { recognizer?.stopListening() }
    }

    /** Drops the current utterance without a result. */
    fun cancel() {
        runCatching { recognizer?.cancel() }
        listeningState.value = false
    }

    /** Cancels and destroys the recogniser; the state is unusable afterwards. */
    internal fun release() {
        cancel()
        runCatching { recognizer?.destroy() }
    }
}

/**
 * Remembers a speech recogniser for the current composition and releases it on dispose.
 *
 * @param onResult receives trimmed, non-blank recognised text; the latest lambda is
 * always used, even after a recomposition.
 */
@Composable
fun rememberVoiceInput(onResult: (String) -> Unit): VoiceInputState {
    val context = LocalContext.current
    val latestResult = rememberUpdatedState(onResult)
    val state = remember(context) {
        val recognizer = runCatching {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else {
                null
            }
        }.getOrNull()
        VoiceInputState(recognizer, recognitionIntent()) { text ->
            latestResult.value(text)
        }
    }

    DisposableEffect(Unit) {
        onDispose { state.release() }
    }
    return state
}

private fun recognitionIntent(): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
        )
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    }
