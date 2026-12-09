package com.auralis.app.engine

import android.content.Context
import android.media.*
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.MediaBehavior
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tanh

enum class EqPreset { STUDIO_VOICE, STREET_LOUD, BASS_WARMTH, SOFT_NIGHT, FLAT_PURE }
enum class AudioOutputChannel { MEDIA, ALARM, ASSISTANT }

object MasterAudioPipeline {

    private val executor = Executors.newSingleThreadExecutor()
    private val stopRequested = AtomicBoolean(false)
    @Volatile private var activeTrack: AudioTrack? = null

    fun speak(
        context: Context,
        tts: TextToSpeech?,
        text: String,
        prefs: AuralisPrefs,
        onStart: () -> Unit = {},
        onComplete: () -> Unit = {}
    ) {
        if (text.isBlank()) {
            onComplete()
            return
        }
        stopRequested.set(false)

        executor.execute {
            if (stopRequested.get()) {
                onComplete()
                return@execute
            }

            val wavFile = File(context.cacheDir, "auralis_${UUID.randomUUID()}.wav")
            var playedViaPipeline = false

            try {
                if (tts != null) {
                    val utteranceId = "render_${System.nanoTime()}"
                    val latch = CountDownLatch(1)
                    var synthSuccess = false

                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) {
                            if (id == utteranceId) {
                                synthSuccess = true
                                latch.countDown()
                            }
                        }
                        override fun onError(id: String?) {
                            if (id == utteranceId) latch.countDown()
                        }
                    })

                    val synthParams = Bundle().apply {
                        putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
                    }
                    val res = tts.synthesizeToFile(text, synthParams, wavFile, utteranceId)
                    if (res == TextToSpeech.SUCCESS) {
                        latch.await(6, TimeUnit.SECONDS)
                    }

                    if (synthSuccess && wavFile.exists() && wavFile.length() > 64 && !stopRequested.get()) {
                        val wavData = parseAndProcessWav(wavFile.readBytes(), prefs)
                        if (wavData != null && wavData.pcm.isNotEmpty()) {
                            onStart()
                            playProcessedPcm(context, wavData.pcm, wavData.sampleRate, prefs)
                            playedViaPipeline = true
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { wavFile.delete() }
            }

            if (!playedViaPipeline && !stopRequested.get() && tts != null) {
                onStart()
                playDirectFallback(context, tts, text, prefs)
            }
            onComplete()
        }
    }

    fun stopAll(tts: TextToSpeech? = null) {
        stopRequested.set(true)
        runCatching { tts?.stop() }
        runCatching {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
            activeTrack?.release()
        }
        activeTrack = null
    }

    private data class WavResult(val sampleRate: Int, val pcm: ShortArray)

    private fun parseAndProcessWav(bytes: ByteArray, prefs: AuralisPrefs): WavResult? {
        if (bytes.size < 44) return null
        var pos = 12
        var sampleRate = 22050
        var channels = 1
        var bitsPerSample = 16
        var dataOffset = -1
        var dataLength = 0

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(bytes, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (size < 0) break
            if (id == "fmt " && pos + 24 <= bytes.size) {
                channels = ByteBuffer.wrap(bytes, pos + 10, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceAtLeast(1)
                sampleRate = ByteBuffer.wrap(bytes, pos + 12, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 96000)
                bitsPerSample = ByteBuffer.wrap(bytes, pos + 22, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
            } else if (id == "data") {
                dataOffset = pos + 8
                dataLength = if (size == 0) bytes.size - dataOffset else minOf(size, bytes.size - dataOffset)
                break
            }
            pos += 8 + size + (size and 1)
        }

        if (dataOffset < 0 || dataLength <= 2 || bitsPerSample != 16) return null

        val totalShorts = dataLength / 2
        val bb = ByteBuffer.wrap(bytes, dataOffset, dataLength).order(ByteOrder.LITTLE_ENDIAN)
        val monoCount = totalShorts / channels
        val floats = FloatArray(monoCount)

        for (i in 0 until monoCount) {
            var sum = 0f
            for (c in 0 until channels) {
                sum += bb.short.toFloat() / 32768f
            }
            floats[i] = sum / channels
        }

        applyStudioDsp(floats, prefs)

        val out = ShortArray(monoCount)
        for (i in floats.indices) {
            out[i] = (floats[i] * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return WavResult(sampleRate, out)
    }

    private fun applyStudioDsp(samples: FloatArray, prefs: AuralisPrefs) {
        var peak = 0.001f
        for (s in samples) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        val normGain = (0.86f / peak).coerceIn(1.0f, 8.0f)

        val clarity = (prefs.vocalClarityPct / 100f).coerceIn(0f, 1f)
        val eq = prefs.eqPreset
        val volScale = (prefs.independentVolumePct / 100f).coerceIn(0.15f, 2.5f)
        val preAmpGain = 10.0.pow((prefs.preAmpBoostDb.coerceIn(0, 18)) / 20.0).toFloat()
        val masterDrive = normGain * volScale * preAmpGain

        var prev = 0f
        var lpState = 0f

        for (i in samples.indices) {
            val x = samples[i]
            val hp = x - prev
            prev = x
            lpState = lpState * 0.85f + x * 0.15f

            val eqSample = when (eq) {
                EqPreset.STUDIO_VOICE -> x + hp * (0.42f + 0.45f * clarity)
                EqPreset.STREET_LOUD -> (x + hp * (0.65f + 0.50f * clarity)) * 1.18f
                EqPreset.BASS_WARMTH -> x + lpState * 0.35f + hp * (0.20f * clarity)
                EqPreset.SOFT_NIGHT -> lpState * 0.45f + x * 0.55f
                EqPreset.FLAT_PURE -> x + hp * (0.15f * clarity)
            }

            val driven = eqSample * masterDrive
            samples[i] = if (abs(driven) > 0.72f) tanh(driven.toDouble()).toFloat() else driven
        }
    }

    private fun playProcessedPcm(context: Context, pcm: ShortArray, sampleRate: Int, prefs: AuralisPrefs) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val channel = prefs.audioOutputChannel
        val streamType = if (prefs.useAlarmChannelInSilent || channel == AudioOutputChannel.ALARM) {
            AudioManager.STREAM_ALARM
        } else {
            AudioManager.STREAM_MUSIC
        }
        val usage = when {
            prefs.useAlarmChannelInSilent || channel == AudioOutputChannel.ALARM -> AudioAttributes.USAGE_ALARM
            channel == AudioOutputChannel.ASSISTANT -> AudioAttributes.USAGE_ASSISTANT
            else -> AudioAttributes.USAGE_MEDIA
        }

        val savedVol = am.getStreamVolume(streamType)
        val maxVol = am.getStreamMaxVolume(streamType)
        val targetHwRatio = (prefs.independentVolumePct.coerceIn(25, 100)) / 100f
        val targetVol = (maxVol * targetHwRatio).toInt().coerceIn(1, maxVol)
        var volOverridden = false

        val focusReq = requestFocus(am, prefs.mediaBehavior, usage)

        try {
            if (prefs.overrideHardwareVolume && savedVol < targetVol) {
                runCatching {
                    am.setStreamVolume(streamType, targetVol, 0)
                    volOverridden = true
                }
            }

            val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            activeTrack = track
            val totalDurationMs = (pcm.size.toLong() * 1000L) / sampleRate
            val playStartMs = SystemClock.elapsedRealtime()

            track.play()
            var offset = 0
            val chunk = 2048
            while (offset < pcm.size && !stopRequested.get()) {
                val len = minOf(chunk, pcm.size - offset)
                track.write(pcm, offset, len)
                offset += len
            }

            // সম্পূর্ণ কথা স্পিকার দিয়ে বের হওয়া পর্যন্ত নিরাপদ অপেক্ষা (কখনোই মাঝপথে কাটবে না)
            while (!stopRequested.get()) {
                val headPos = runCatching { track.playbackHeadPosition }.getOrDefault(pcm.size)
                val elapsed = SystemClock.elapsedRealtime() - playStartMs
                if (headPos >= pcm.size || elapsed >= totalDurationMs + 900L) break
                Thread.sleep(35L)
            }
        } finally {
            runCatching {
                activeTrack?.stop()
                activeTrack?.release()
            }
            activeTrack = null
            if (volOverridden) {
                runCatching { am.setStreamVolume(streamType, savedVol, 0) }
            }
            focusReq?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        }
    }

    private fun playDirectFallback(context: Context, tts: TextToSpeech, text: String, prefs: AuralisPrefs) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val usage = if (prefs.useAlarmChannelInSilent || prefs.audioOutputChannel == AudioOutputChannel.ALARM) {
            AudioAttributes.USAGE_ALARM
        } else {
            AudioAttributes.USAGE_MEDIA
        }
        val streamType = if (usage == AudioAttributes.USAGE_ALARM) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC
        val savedVol = am.getStreamVolume(streamType)
        val maxVol = am.getStreamMaxVolume(streamType)
        var changed = false

        val latch = CountDownLatch(1)
        val id = "fb_${System.nanoTime()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) {}
            override fun onDone(u: String?) { if (u == id) latch.countDown() }
            override fun onError(u: String?) { if (u == id) latch.countDown() }
        })

        try {
            if (prefs.overrideHardwareVolume && savedVol < maxVol) {
                runCatching {
                    am.setStreamVolume(streamType, maxVol, 0)
                    changed = true
                }
            }
            tts.setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, streamType)
            }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
            latch.await(15, TimeUnit.SECONDS)
        } finally {
            if (changed) runCatching { am.setStreamVolume(streamType, savedVol, 0) }
        }
    }

    private fun requestFocus(am: AudioManager, behavior: MediaBehavior, usage: Int): AudioFocusRequest? {
        if (behavior == MediaBehavior.IGNORE) return null
        val gainType = if (behavior == MediaBehavior.PAUSE) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        val req = AudioFocusRequest.Builder(gainType)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        runCatching { am.requestAudioFocus(req) }
        return req
    }
}
