package com.gamchat.app.tts

import android.content.Context
import com.gamchat.app.audio.AudioPlayer
import com.gamchat.app.data.Language
import com.gamchat.app.models.InstalledPack
import com.gamchat.app.models.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Chooses the best available voice:
 *   1. an installed on-device VITS pack for the language (works offline)
 *   2. Android's built-in TTS, if it can speak the language
 */
class TtsRouter(
    context: Context,
    private val models: ModelRepository,
) {

    private val android = AndroidTtsEngine(context)
    private val player = AudioPlayer()

    @Volatile
    private var vits: VitsOnnxTtsEngine? = null

    @Volatile
    private var vitsPackId: String? = null

    suspend fun speak(text: String, language: Language): Boolean {
        if (text.isBlank()) return true

        val installed = models.ttsPackFor(language.code)
        if (installed != null && installed.pack.engine.contains("vits", ignoreCase = true)) {
            val ok = runCatching { speakVits(text, installed) }.getOrDefault(false)
            if (ok) return true
        }

        return android.speak(text, language)
    }

    private suspend fun speakVits(text: String, installed: InstalledPack): Boolean {
        val engine = engineFor(installed)
        val samples = engine.synthesize(text)
        if (samples.isEmpty()) return false
        player.play(samples, engine.sampleRate)
        return true
    }

    private suspend fun engineFor(installed: InstalledPack): VitsOnnxTtsEngine {
        val cached = vits
        if (cached != null && vitsPackId == installed.pack.id) return cached

        cached?.close()
        val engine = VitsOnnxTtsEngine(models.packDir(installed.pack))
        withContext(Dispatchers.IO) { engine.load() }
        vits = engine
        vitsPackId = installed.pack.id
        return engine
    }

    fun stop() {
        android.stop()
        player.stop()
    }

    fun close() {
        android.shutdown()
        player.stop()
        vits?.close()
        vits = null
    }
}
