package dev.wifiscan.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

private const val SAMPLE_RATE = 44_100
private const val BEEP_SAMPLES = SAMPLE_RATE * 140 / 1000
private const val FADE_SAMPLES = SAMPLE_RATE * 8 / 1000

/** Plays short sine beeps on the media stream. */
class Beeper {
    private val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build(),
        )
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(BEEP_SAMPLES * 2)
        .build()

    fun play(hz: Double) {
        val pcm = ShortArray(BEEP_SAMPLES) { i ->
            // Without a fade, the abrupt edges are audible as clicks.
            val fade = min(1.0, min(i, BEEP_SAMPLES - i) / FADE_SAMPLES.toDouble())
            (sin(2 * PI * hz * i / SAMPLE_RATE) * fade * 0.6 * Short.MAX_VALUE).toInt().toShort()
        }
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
        track.write(pcm, 0, pcm.size)
        track.reloadStaticData()
        track.play()
    }

    fun release() = track.release()
}
