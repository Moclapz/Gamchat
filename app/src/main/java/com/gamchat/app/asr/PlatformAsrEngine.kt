package com.gamchat.app.asr

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Platform speech recognition.
 *
 * This is the voice-input path that works today. It is online on most devices
 * unless the OEM ships an offline recognizer for the chosen language. The
 * on-device Whisper pack engine plugs into the same callbacks in a later milestone.
 */
class PlatformAsrEngine(private val context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun listen(
        languageTag: String,
        onPartial: (String) -> Unit,
        onResult: (String?) -> Unit,
    ) {
        main.post {
            cancelOnMain()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onResult(null)
                return@post
            }

            val speech = try {
                SpeechRecognizer.createSpeechRecognizer(context)
            } catch (_: Throwable) {
                onResult(null)
                return@post
            }
            recognizer = speech

            speech.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onError(error: Int) {
                        if (recognizer === speech) {
                            onResult(null)
                            cancelOnMain()
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        if (recognizer === speech) {
                            onResult(bestResult(results))
                            cancelOnMain()
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (recognizer === speech) {
                            bestResult(partialResults)?.let(onPartial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                },
            )

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }

            val started = runCatching { speech.startListening(intent) }.isSuccess
            if (!started) {
                onResult(null)
                cancelOnMain()
            }
        }
    }

    fun cancel() {
        main.post { cancelOnMain() }
    }

    private fun cancelOnMain() {
        val speech = recognizer ?: return
        recognizer = null
        runCatching { speech.stopListening() }
        runCatching { speech.cancel() }
        runCatching { speech.destroy() }
    }

    private fun bestResult(bundle: Bundle?): String? {
        return bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
}
