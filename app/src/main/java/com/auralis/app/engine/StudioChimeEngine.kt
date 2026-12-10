package com.auralis.app.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.auralis.app.data.AuralisPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

enum class ChimeStyle { OFF, CRYSTAL_AURORA, SOFT_MARIMBA, LUXURY_BELL, ZEN_DROP }

object StudioChimeEngine {

    private const val SAMPLE_RATE = 48000

    fun playChime(style: ChimeStyle, prefs: AuralisPrefs) {
        if (style == ChimeStyle.OFF) return
        val usage = when {
            prefs.useAlarmChannelInSilent || prefs.audioOutputChannel == AudioOutputChannel.ALARM ->
                AudioAttributes.USAGE_ALARM
            prefs.audioOutputChannel == AudioOutputChannel.NOTIFICATION ->
                AudioAttributes.USAGE_NOTIFICATION
            else -> AudioAttributes.USAGE_MEDIA
        }
        val gainScale = (prefs.independentVolumePct.coerceIn(10, 120) / 100f).toDouble()
        playInternal(style, usage, gainScale)
    }

    fun playChime(style: ChimeStyle, useAlarmStream: Boolean = false) {
        if (style == ChimeStyle.OFF) return
        val usage = if (useAlarmStream) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA
        playInternal(style, usage, 1.0)
    }

    private fun playInternal(style: ChimeStyle, usage: Int, gainScale: Double) {
        Thread({
            var track: AudioTrack? = null
            try {
                val pcm = when (style) {
                    ChimeStyle.CRYSTAL_AURORA -> synthesizeChord(doubleArrayOf(880.0, 1108.73, 1318.51), 340, 0.30 * gainScale)
                    ChimeStyle.SOFT_MARIMBA -> synthesizeSequence(doubleArrayOf(587.33, 880.0), 135, 0.34 * gainScale)
                    ChimeStyle.LUXURY_BELL -> synthesizeChord(doubleArrayOf(1046.50, 1567.98, 2093.0), 390, 0.28 * gainScale)
                    ChimeStyle.ZEN_DROP -> synthesizeDrop(620.0, 1180.0, 250, 0.32 * gainScale)
                    ChimeStyle.OFF -> ShortArray(0)
                }
                if (pcm.isEmpty()) return@Thread

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(usage)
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
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((pcm.size * 1000L / SAMPLE_RATE) + 70L)
            } catch (_: Throwable) {
            } finally {
                runCatching {
                    track?.stop()
                    track?.release()
                }
            }
        }, "AuralisChime").start()
    }

    private fun smoothEnvelope(i: Int, total: Int, attackSamples: Int, releaseSamples: Int): Double {
        val atk = if (i < attackSamples) 0.5 * (1.0 - cos(PI * i / attackSamples)) else 1.0
        val relStart = (total - releaseSamples).coerceAtLeast(attackSamples)
        val rel = if (i >= relStart && releaseSamples > 0) {
            0.5 * (1.0 + cos(PI * (i - relStart) / releaseSamples))
        } else {
            1.0
        }
        return atk * rel
    }

    private fun synthesizeChord(freqs: DoubleArray, durationMs: Int, gain: Double): ShortArray {
        val total = (SAMPLE_RATE * durationMs) / 1000
        val buf = ShortArray(total)
        val attack = (SAMPLE_RATE * 0.014).toInt().coerceAtLeast(1)
        val release = (SAMPLE_RATE * 0.045).toInt().coerceAtLeast(1)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val decay = exp(-5.0 * t / (durationMs / 1000.0))
            val env = smoothEnvelope(i, total, attack, release) * decay
            var sum = 0.0
            for (idx in freqs.indices) {
                val stagger = idx * 0.032
                if (t >= stagger) {
                    sum += sin(2.0 * PI * freqs[idx] * (t - stagger)) / freqs.size
                }
            }
            buf[i] = (sum * env * gain * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return buf
    }

    private fun synthesizeSequence(notes: DoubleArray, noteMs: Int, gain: Double): ShortArray {
        val perNote = (SAMPLE_RATE * noteMs) / 1000
        val buf = ShortArray(perNote * notes.size)
        val attack = (SAMPLE_RATE * 0.008).toInt().coerceAtLeast(1)
        val release = (SAMPLE_RATE * 0.025).toInt().coerceAtLeast(1)
        for (nIdx in notes.indices) {
            val freq = notes[nIdx]
            for (i in 0 until perNote) {
                val t = i.toDouble() / SAMPLE_RATE
                val decay = exp(-6.5 * t / (noteMs / 1000.0))
                val env = smoothEnvelope(i, perNote, attack, release) * decay
                val wave = 0.78 * sin(2.0 * PI * freq * t) + 0.22 * sin(4.0 * PI * freq * t)
                buf[nIdx * perNote + i] = (wave * env * gain * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }
        return buf
    }

    private fun synthesizeDrop(startFreq: Double, endFreq: Double, durationMs: Int, gain: Double): ShortArray {
        val total = (SAMPLE_RATE * durationMs) / 1000
        val buf = ShortArray(total)
        val attack = (SAMPLE_RATE * 0.010).toInt().coerceAtLeast(1)
        val release = (SAMPLE_RATE * 0.035).toInt().coerceAtLeast(1)
        var phase = 0.0
        for (i in 0 until total) {
            val progress = i.toDouble() / total
            val freq = startFreq + (endFreq - startFreq) * progress * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val decay = exp(-4.8 * progress)
            val env = smoothEnvelope(i, total, attack, release) * decay
            buf[i] = (sin(phase) * env * gain * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return buf
    }
}
