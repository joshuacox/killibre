package com.killibre.app.alerts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.killibre.app.data.SoundMode
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object ToneSynthesizer {

    private const val SAMPLE_RATE = 44_100
    private const val CHUNK_SAMPLES = 2_205 // 50 ms per chunk for crisp cancellation and volume ramping
    private const val PAUSE_CHUNKS = 12 // 600 ms breathing pause between loops
    private val silenceChunk = ShortArray(CHUNK_SAMPLES)
    private val sampleCache = ConcurrentHashMap<SoundMode, ShortArray>()

    fun buildPcmSamples(mode: SoundMode): ShortArray {
        sampleCache[mode]?.let { return it }
        val rendered = when (mode) {
            SoundMode.BUILTIN_GENTLE_CHIME -> {
                // Warm C5 -> E5 -> G5 bell arpeggio (~1.4s total with trailing tail)
                renderSequence(
                    totalDurationSec = 1.45,
                    notes = listOf(
                        NoteSpec(startSec = 0.00, durationSec = 0.65, freqHz = 523.25),
                        NoteSpec(startSec = 0.20, durationSec = 0.70, freqHz = 659.25),
                        NoteSpec(startSec = 0.40, durationSec = 0.90, freqHz = 783.99)
                    ),
                    harmonicWeight = 0.22
                )
            }
            SoundMode.BUILTIN_SOFT_PULSE -> {
                // Gentle A4 -> C#5 marimba double-pulse (~1.0s)
                renderSequence(
                    totalDurationSec = 1.05,
                    notes = listOf(
                        NoteSpec(startSec = 0.00, durationSec = 0.40, freqHz = 440.00),
                        NoteSpec(startSec = 0.22, durationSec = 0.55, freqHz = 554.37)
                    ),
                    harmonicWeight = 0.14
                )
            }
            SoundMode.BUILTIN_URGENT_TONE -> {
                // Clear attention-getting ascending triad F5 -> A5 -> C6 + breathing space (~1.5s)
                renderSequence(
                    totalDurationSec = 1.50,
                    notes = listOf(
                        NoteSpec(startSec = 0.00, durationSec = 0.28, freqHz = 698.46),
                        NoteSpec(startSec = 0.16, durationSec = 0.28, freqHz = 880.00),
                        NoteSpec(startSec = 0.32, durationSec = 0.52, freqHz = 1046.50),
                        NoteSpec(startSec = 0.75, durationSec = 0.28, freqHz = 880.00),
                        NoteSpec(startSec = 0.91, durationSec = 0.48, freqHz = 1046.50)
                    ),
                    harmonicWeight = 0.28
                )
            }
            SoundMode.CUSTOM_URI, SoundMode.SILENT -> ShortArray(0)
        }
        return sampleCache.putIfAbsent(mode, rendered) ?: rendered
    }

    suspend fun play(
        mode: SoundMode,
        attributes: AudioAttributes,
        loop: Boolean,
        volumeProvider: () -> Float
    ) {
        val samples = buildPcmSamples(mode)
        if (samples.isEmpty()) return

        val reportedMin = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val minBufferBytes = if (reportedMin > 0) {
            reportedMin.coerceAtLeast(CHUNK_SAMPLES * 4)
        } else {
            CHUNK_SAMPLES * 4
        }

        val audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBufferBytes)
                .build()
        }.getOrNull() ?: return

        if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { audioTrack.release() }
            return
        }

        var writeFailed = false
        var completedNormally = false
        try {
            audioTrack.setVolume(volumeProvider().coerceIn(0f, 1f))
            audioTrack.play()

            do {
                var offset = 0
                while (offset < samples.size && currentCoroutineContext().isActive) {
                    audioTrack.setVolume(volumeProvider().coerceIn(0f, 1f))
                    val count = minOf(CHUNK_SAMPLES, samples.size - offset)
                    val written = audioTrack.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
                    if (written <= 0) {
                        writeFailed = true
                        break
                    }
                    offset += written
                }
                if (writeFailed) break

                if (loop && currentCoroutineContext().isActive) {
                    // Stream silence chunks between loops so Bluetooth/DAC stay warm with zero underrun clicks.
                    repeat(PAUSE_CHUNKS) {
                        if (!currentCoroutineContext().isActive) return@repeat
                        audioTrack.setVolume(volumeProvider().coerceIn(0f, 1f))
                        val silentWritten = audioTrack.write(
                            silenceChunk,
                            0,
                            silenceChunk.size,
                            AudioTrack.WRITE_BLOCKING
                        )
                        if (silentWritten <= 0) {
                            writeFailed = true
                            return@repeat
                        }
                    }
                }
            } while (loop && !writeFailed && currentCoroutineContext().isActive)

            if (!writeFailed && currentCoroutineContext().isActive) {
                delay(250L)
                completedNormally = true
            }
        } finally {
            runCatching {
                if (!completedNormally && audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    audioTrack.pause()
                    audioTrack.flush()
                }
                if (audioTrack.playState != AudioTrack.PLAYSTATE_STOPPED) {
                    audioTrack.stop()
                }
            }
            runCatching { audioTrack.release() }
        }
    }

    private data class NoteSpec(
        val startSec: Double,
        val durationSec: Double,
        val freqHz: Double
    )

    private fun renderSequence(
        totalDurationSec: Double,
        notes: List<NoteSpec>,
        harmonicWeight: Double
    ): ShortArray {
        val totalSamples = (totalDurationSec * SAMPLE_RATE).toInt().coerceAtLeast(1)
        val mix = DoubleArray(totalSamples)

        for (note in notes) {
            val startIdx = (note.startSec * SAMPLE_RATE).toInt().coerceIn(0, totalSamples)
            val noteSamples = (note.durationSec * SAMPLE_RATE).toInt().coerceAtLeast(1)
            val attackSamples = (0.015 * SAMPLE_RATE).toInt().coerceAtLeast(1)
            val endIdx = minOf(totalSamples, startIdx + noteSamples)

            for (i in startIdx until endIdx) {
                val localIdx = i - startIdx
                val t = localIdx.toDouble() / SAMPLE_RATE
                val attack = if (localIdx < attackSamples) {
                    localIdx.toDouble() / attackSamples
                } else {
                    1.0
                }
                val decayRate = 4.2 / note.durationSec
                val env = attack * exp(-decayRate * t)
                val fundamental = sin(2.0 * PI * note.freqHz * t)
                val secondHarmonic = sin(2.0 * PI * note.freqHz * 2.0 * t) * harmonicWeight
                mix[i] += (fundamental + secondHarmonic) * env * 0.45
            }
        }

        val maxAbs = mix.maxOfOrNull { kotlin.math.abs(it) }?.coerceAtLeast(1.0) ?: 1.0
        return ShortArray(totalSamples) { idx ->
            val normalized = (mix[idx] / maxAbs).coerceIn(-0.98, 0.98)
            (normalized * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
