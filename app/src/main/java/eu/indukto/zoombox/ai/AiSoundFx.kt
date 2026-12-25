package eu.indukto.zoombox.ai

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Resilient zero-asset sound effects for the interactive AI framing flow:
 * - Primary: synthesized PCM crystalline bell chime ("Ting!") & crisp click via AudioTrack
 * - Backup 1: Android ToneGenerator (for OEM audio HALs where MODE_STATIC AudioTrack fails)
 * - Backup 2: Graceful silent no-op (UI haptic feedback still fires independently)
 */
object AiSoundFx {

    private const val SAMPLE_RATE = 44_100

    suspend fun playTing() = withContext(Dispatchers.IO) {
        val primaryOk = runCatching {
            val durationSec = 0.42
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / SAMPLE_RATE
                val attack = (t / 0.008).coerceAtMost(1.0)
                val env = attack * exp(-t * 7.5)
                // Clean crystalline bell: A5 (880 Hz) + E6 (1318.5 Hz) + A6 (1760 Hz)
                val wave = 0.55 * sin(2.0 * PI * 880.0 * t) +
                    0.30 * sin(2.0 * PI * 1318.5 * t) +
                    0.15 * sin(2.0 * PI * 1760.0 * t)
                pcm[i] = (wave * env * 22_000.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            playPcm(pcm)
            true
        }.getOrDefault(false)

        if (!primaryOk) {
            playToneFallback(ToneGenerator.TONE_PROP_ACK, 180)
        }
    }

    suspend fun playTick() = withContext(Dispatchers.IO) {
        val primaryOk = runCatching {
            val durationSec = 0.045
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-t * 85.0)
                val wave = sin(2.0 * PI * 1250.0 * t)
                pcm[i] = (wave * env * 14_000.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            playPcm(pcm)
            true
        }.getOrDefault(false)

        if (!primaryOk) {
            playToneFallback(ToneGenerator.TONE_PROP_BEEP, 45)
        }
    }

    private fun playPcm(pcm: ShortArray) {
        val byteSize = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(byteSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                error("AudioTrack not initialized")
            }
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((pcm.size * 1000L) / SAMPLE_RATE + 40L)
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun playToneFallback(toneType: Int, durationMs: Int) {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            try {
                tg.startTone(toneType, durationMs)
                Thread.sleep(durationMs.toLong() + 30L)
            } finally {
                runCatching { tg.release() }
            }
        }
    }
}
