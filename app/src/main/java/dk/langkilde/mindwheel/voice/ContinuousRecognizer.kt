package dk.langkilde.mindwheel.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Android speech recognition in a loop, in one language only: it never detects or switches language by itself.
 * Prefers the on-device recogniser (API 31+) and falls back to the normal one with offline preferred. With
 * [continuous] it starts again at once after every result (meetings, live chat), asking the recogniser to wait
 * [silenceMs] before it ends an utterance; otherwise only after silence or a miss, until the caller stops it. When the
 * recogniser doesn't have the language, the next of [fallbacks] is tried.
 */
class ContinuousRecognizer(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onPartial(text: String)
        fun onFinal(text: String)
        /** An utterance ended without words; it listens on. */
        fun onNothing() {}
        fun onProblem(message: String)
        /** The recogniser really listens now. */
        fun onReady() {}
        /** The microphone's level, as the recogniser reports it (about -2 to 10 dB). */
        fun onLevel(rmsDb: Float) {}
    }

    var continuous = false
    /** How long a pause ends an utterance while [continuous]. */
    var silenceMs = 1_500L
    /** Languages to try next when the recogniser turns down the one asked for. */
    var fallbacks: List<Locale> = emptyList()
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false
    private var onDeviceFailed = false
    private var active = false
    private var listening = false
    private var locale: Locale = Locale.getDefault()
    private var errorsInARow = 0

    val usesOnDevice get() = onDevice

    fun start(locale: Locale) {
        main.post {
            this.locale = locale
            active = true
            errorsInARow = 0
            begin()
        }
    }

    /** Recognises [locale] from the next utterance on. */
    fun updateLocale(locale: Locale) {
        main.post { this.locale = locale }
    }

    fun stop() {
        main.post {
            active = false
            if (listening) recognizer?.cancel()
            listening = false
        }
    }

    fun release() {
        main.post {
            active = false
            listening = false
            recognizer?.destroy()
            recognizer = null
        }
    }

    private fun ensure(): SpeechRecognizer? {
        recognizer?.let { return it }
        val useOnDevice = !onDeviceFailed && Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!useOnDevice && !SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onProblem("This phone has no speech recognition. Install or enable Google's speech services.")
            active = false
            return null
        }
        val r = if (useOnDevice) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        onDevice = useOnDevice
        r.setRecognitionListener(callbacks)
        recognizer = r
        return r
    }

    private fun begin() {
        if (!active) return
        val r = ensure() ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            val tag = locale.toLanguageTag()
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            if (Build.VERSION.SDK_INT >= 33) putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (!onDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, if (continuous) silenceMs else 900L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, if (continuous) silenceMs else 700L)
        }
        listening = true
        runCatching { r.startListening(intent) }.onFailure {
            listening = false
            retry(500)
        }
    }

    private fun retry(delayMs: Long) {
        if (!active) return
        main.postDelayed({ if (active && !listening) begin() }, delayMs)
    }

    private fun dropRecognizer() {
        recognizer?.destroy()
        recognizer = null
    }

    private val callbacks = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = listener.onReady()
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = listener.onLevel(rmsdB)
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) listener.onPartial(text)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            errorsInARow = 0
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (!active) return
            if (text.isBlank()) {
                listener.onNothing()
                retry(RESTART_MS)
                return
            }
            if (!continuous) active = false
            listener.onFinal(text)
            if (continuous) retry(RESTART_MS)
        }

        override fun onError(error: Int) {
            listening = false
            if (!active) return
            errorsInARow++
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    errorsInARow = 0
                    listener.onNothing()
                    retry(RESTART_MS)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    active = false
                    listener.onProblem("MindWheel needs the microphone permission to listen.")
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (onDevice) {
                        onDeviceFailed = true
                        dropRecognizer()
                        retry(100)
                    } else if (fallbacks.isNotEmpty()) {
                        val missing = locale
                        locale = fallbacks.first()
                        fallbacks = fallbacks.drop(1)
                        onDeviceFailed = false
                        dropRecognizer()
                        listener.onProblem("Speech recognition doesn't have ${missing.displayName} on this phone, so it listens in ${locale.displayName}.")
                        retry(100)
                    } else {
                        active = false
                        listener.onProblem("Speech recognition doesn't support ${locale.displayName} on this phone.")
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    recognizer?.cancel()
                    retry(400)
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> {
                    if (onDevice) { onDeviceFailed = true; dropRecognizer() }
                    if (errorsInARow >= 4) {
                        active = false
                        listener.onProblem("Speech recognition isn't available right now. Check the connection or download the offline language.")
                    } else retry(1000)
                }
                else -> {
                    if (errorsInARow >= 6) {
                        active = false
                        listener.onProblem("Speech recognition keeps failing (error $error).")
                    } else {
                        if (errorsInARow >= 3) dropRecognizer()
                        retry(300)
                    }
                }
            }
        }
    }

    private companion object {
        const val RESTART_MS = 30L
    }
}
