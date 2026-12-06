package com.gamchat.app.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.gamchat.app.data.Language
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID

/** Platform TTS. Works offline on most devices for English and French. */
class AndroidTtsEngine(context: Context) {

    private val ready = CompletableDeferred<Boolean>()
    private var current: CompletableDeferred<Boolean>? = null
    private var currentId: String? = null

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }

    init {
        tts.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null && utteranceId == currentId) {
                        current?.complete(true)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId != null && utteranceId == currentId) {
                        current?.complete(false)
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (utteranceId != null && utteranceId == currentId) {
                        current?.complete(false)
                    }
                }
            },
        )
    }

    suspend fun speak(text: String, language: Language): Boolean {
        val initialized = withTimeoutOrNull(6_000) { ready.await() } ?: return false
        if (!initialized) return false

        val locale = Locale.forLanguageTag(language.bcp47)
        val availability = tts.setLanguage(locale)
        if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            return false
        }

        val id = UUID.randomUUID().toString()
        val gate = CompletableDeferred<Boolean>()
        current = gate
        currentId = id

        val queued = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (queued != TextToSpeech.SUCCESS) return false
        return withTimeoutOrNull(180_000) { gate.await() } == true
    }

    fun stop() {
        runCatching { tts.stop() }
        current?.complete(false)
    }

    fun shutdown() {
        runCatching { tts.stop() }
        runCatching { tts.shutdown() }
    }
}
