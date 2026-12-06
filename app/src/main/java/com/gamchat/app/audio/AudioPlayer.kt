package com.gamchat.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plays mono float PCM produced by an on-device TTS pack. */
class AudioPlayer {

    @Volatile
    private var track: AudioTrack? = null

    suspend fun play(samples: FloatArray, sampleRate: Int) = withContext(Dispatchers.IO) {
        if (samples.isEmpty()) return@withContext
        stop()

        val shorts = ShortArray(samples.size) { index ->
            (samples[index].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        val bytes = shorts.size * 2

        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(bytes.coerceAtLeast(4096))
            .build()

        track = audioTrack
        try {
            audioTrack.write(shorts, 0, shorts.size)
            audioTrack.play()
            val durationMs = (shorts.size * 1000L / sampleRate).coerceAtLeast(1L)
            delay(durationMs)
        } finally {
            if (track === audioTrack) {
                runCatching { audioTrack.stop() }
                runCatching { audioTrack.release() }
                track = null
            }
        }
    }

    fun stop() {
        val current = track ?: return
        track = null
        runCatching { current.pause() }
        runCatching { current.flush() }
        runCatching { current.stop() }
        runCatching { current.release() }
    }
}
