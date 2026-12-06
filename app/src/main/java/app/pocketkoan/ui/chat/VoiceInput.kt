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
    /** Called for a missing permission or a recogniser error, with a reason for the user. */
    private val onError: (VoiceError) -> Unit = {},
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
            // Insufficient permission arrives as a plain error code, so it is separated
            // here to give the user the one instruction that actually helps.
            onError(if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                VoiceError.MissingPermission
            } else {
                VoiceError.NotRecognised
            })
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

    /** Starts listening; does nothing when no recogniser is available or permission is absent. */
    fun start() {
        val recognizer = recognizer ?: return
        listeningState.value = true
        runCatching { recognizer.startListening(intent) }
            .onFailure {
                listeningState.value = false
                onError(
                    if (it is SecurityException) {
                        VoiceError.MissingPermission
                    } else {
                        VoiceError.NotRecognised
                    },
                )
            }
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
 * @param onError receives a reason when nothing was recognised; the caller decides
 * whether to show a toast or ask for the microphone permission.
 */
@Composable
fun rememberVoiceInput(
    onResult: (String) -> Unit,
    onError: (VoiceError) -> Unit = {},
): VoiceInputState {
    val context = LocalContext.current
    val latestResult = rememberUpdatedState(onResult)
    val latestError = rememberUpdatedState(onError)
    val state = remember(context) {
        val recognizer = runCatching {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else {
                null
            }
        }.getOrNull()
        VoiceInputState(
            recognizer = recognizer,
            intent = recognitionIntent(),
            onResult = { text -> latestResult.value(text) },
            onError = { error -> latestError.value(error) },
        )
    }

    DisposableEffect(Unit) {
        onDispose { state.release() }
    }
    return state
}

/** Why dictation produced no text. */
enum class VoiceError {
    /** The microphone permission is missing or was refused. */
    MissingPermission,

    /** The recogniser heard nothing, or the device has no speech service. */
    NotRecognised,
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
