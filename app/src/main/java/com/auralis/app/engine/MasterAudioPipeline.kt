package com.auralis.app.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

enum class EqPreset { FLAT_PURE, STUDIO_VOICE, STREET_LOUD, BASS_WARMTH, SOFT_NIGHT }
enum class AudioOutputChannel { MEDIA, NOTIFICATION, ALARM }

object MasterAudioPipeline {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "AuralisAudioPipeline").apply { priority = Thread.MAX_PRIORITY }
    }
    private val stopRequested = AtomicBoolean(false)
    private val activeJobs = AtomicInteger(0)
    @Volatile private var activeTrack: AudioTrack? = null

    fun isBusy(): Boolean = activeJobs.get() > 0

    fun speak(
        context: Context,
        tts: TextToSpeech?,
        text: String,
        prefs: AuralisPrefs,
        onStart: () -> Unit = {},
        onComplete: () -> Unit = {},
        onEngineError: () -> Unit = {}
    ) {
        if (text.isBlank()) {
            onComplete()
            return
        }
        if (tts == null) {
            onEngineError()
            onComplete()
            return
        }
        if (activeJobs.get() >= 10) {
            onComplete()
            return
        }

        stopRequested.set(false)
        activeJobs.incrementAndGet()

        executor.execute {
            var completedCallbackSent = false
            try {
                if (stopRequested.get()) {
                    onComplete()
                    completedCallbackSent = true
                    return@execute
                }

                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val (usage, streamType) = resolveAudioRouting(prefs)

                // Exact phone volume mode: if user hasn't added manual Pre-Amp / >100% / custom EQ,
                // stream directly through native TTS so it matches phone volume 1:1 with zero latency.
                val needsDspStage = prefs.independentVolumePct != 100 ||
                    prefs.preAmpBoostDb > 0 ||
                    prefs.eqPreset != EqPreset.FLAT_PURE ||
                    prefs.vocalClarityPct > 0

                val focusReq = requestFocus(am, prefs.mediaBehavior, usage)
                try {
                    var played = false
                    var engineFailed = false

                    if (needsDspStage) {
                        val dspOutcome = playViaDspPreAmp(context, tts, text, prefs, am, usage, streamType, onStart)
                        played = dspOutcome.played
                        engineFailed = dspOutcome.engineError
                    }

                    if (!played && !stopRequested.get()) {
                        val directOutcome = playDirectPhoneVolume(tts, text, prefs, am, usage, streamType, onStart)
                        played = directOutcome.played
                        engineFailed = directOutcome.engineError
                    }

                    if (engineFailed && !stopRequested.get()) {
                        onEngineError()
                    }
                } finally {
                    focusReq?.let { runCatching { am.abandonAudioFocusRequest(it) } }
                }
            } catch (_: Throwable) {
                if (!stopRequested.get()) onEngineError()
            } finally {
                activeJobs.decrementAndGet().coerceAtLeast(0)
                if (!completedCallbackSent) {
                    onComplete()
                }
            }
        }
    }

    fun stopAll(tts: TextToSpeech? = null) {
        stopRequested.set(true)
        runCatching { tts?.stop() }
        runCatching {
            activeTrack?.let { trk ->
                if (trk.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    trk.pause()
                }
                trk.flush()
                trk.stop()
                trk.release()
            }
        }
        activeTrack = null
    }

    private fun resolveAudioRouting(prefs: AuralisPrefs): Pair<Int, Int> {
        val channel = prefs.audioOutputChannel
        val usage = when {
            prefs.useAlarmChannelInSilent || channel == AudioOutputChannel.ALARM -> AudioAttributes.USAGE_ALARM
            channel == AudioOutputChannel.NOTIFICATION -> AudioAttributes.USAGE_NOTIFICATION
            else -> AudioAttributes.USAGE_MEDIA
        }
        val streamType = when (usage) {
            AudioAttributes.USAGE_ALARM -> AudioManager.STREAM_ALARM
            AudioAttributes.USAGE_NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        return usage to streamType
    }

    private data class PlaybackOutcome(val played: Boolean, val engineError: Boolean)

    private fun playViaDspPreAmp(
        context: Context,
        tts: TextToSpeech,
        text: String,
        prefs: AuralisPrefs,
        am: AudioManager,
        usage: Int,
        streamType: Int,
        onStart: () -> Unit
    ): PlaybackOutcome {
        val wavFile = File(context.cacheDir, "auralis_${UUID.randomUUID()}.wav")
        return try {
            val utteranceId = "dsp_${System.nanoTime()}"
            val latch = CountDownLatch(1)
            var synthSuccess = false
            var synthError = false

            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId) {
                        synthSuccess = true
                        latch.countDown()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId) {
                        synthError = true
                        latch.countDown()
                    }
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId) {
                        synthError = true
                        latch.countDown()
                    }
                }
                override fun onStop(id: String?, interrupted: Boolean) {
                    if (id == utteranceId) latch.countDown()
                }
            })

            val synthParams = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            val res = tts.synthesizeToFile(text, synthParams, wavFile, utteranceId)
            if (res == TextToSpeech.SUCCESS) {
                val finishedInTime = latch.await(8, TimeUnit.SECONDS)
                if (!finishedInTime) synthError = true
            } else {
                synthError = true
            }

            if (synthSuccess && wavFile.exists() && wavFile.length() > 64 && !stopRequested.get()) {
                val wavData = parseAndProcessWav(wavFile.readBytes(), prefs)
                if (wavData != null && wavData.pcm.isNotEmpty()) {
                    onStart()
                    playProcessedPcm(wavData.pcm, wavData.sampleRate, prefs, am, usage, streamType)
                    return PlaybackOutcome(played = true, engineError = false)
                }
            }
            PlaybackOutcome(played = false, engineError = synthError)
        } catch (_: Throwable) {
            PlaybackOutcome(played = false, engineError = true)
        } finally {
            runCatching { wavFile.delete() }
        }
    }

    private fun playDirectPhoneVolume(
        tts: TextToSpeech,
        text: String,
        prefs: AuralisPrefs,
        am: AudioManager,
        usage: Int,
        streamType: Int,
        onStart: () -> Unit
    ): PlaybackOutcome {
        val savedVol = am.getStreamVolume(streamType)
        val maxVol = am.getStreamMaxVolume(streamType)
        var volOverridden = false

        val latch = CountDownLatch(1)
        val utteranceId = "direct_${System.nanoTime()}"
        var hasError = false
        var started = false

        return try {
            // Only touches hardware volume if user explicitly enabled overrideHardwareVolume (OFF by default)
            if (prefs.overrideHardwareVolume) {
                val ratio = (prefs.independentVolumePct.coerceIn(10, 100)) / 100f
                val targetVol = (maxVol * ratio).toInt().coerceIn(1, maxVol)
                if (savedVol < targetVol) {
                    runCatching {
                        am.setStreamVolume(streamType, targetVol, 0)
                        volOverridden = true
                    }
                }
            }

            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )

            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {
                    if (id == utteranceId) {
                        started = true
                        onStart()
                    }
                }
                override fun onDone(id: String?) {
                    if (id == utteranceId) latch.countDown()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId) {
                        hasError = true
                        latch.countDown()
                    }
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId) {
                        hasError = true
                        latch.countDown()
                    }
                }
                override fun onStop(id: String?, interrupted: Boolean) {
                    if (id == utteranceId) latch.countDown()
                }
            })

            val relVol = (prefs.independentVolumePct.coerceIn(10, 100) / 100f)
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, relVol)
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, streamType)
            }

            val res = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (res == TextToSpeech.ERROR) {
                hasError = true
            } else {
                val done = latch.await(25, TimeUnit.SECONDS)
                if (!done) hasError = true
            }

            PlaybackOutcome(played = started && !hasError, engineError = hasError)
        } catch (_: Throwable) {
            PlaybackOutcome(played = false, engineError = true)
        } finally {
            if (volOverridden) {
                runCatching { am.setStreamVolume(streamType, savedVol, 0) }
            }
        }
    }

    private data class WavResult(val sampleRate: Int, val pcm: ShortArray)

    private fun parseAndProcessWav(bytes: ByteArray, prefs: AuralisPrefs): WavResult? {
        if (bytes.size < 44) return null
        var pos = 12
        var audioFormat = 1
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
                audioFormat = ByteBuffer.wrap(bytes, pos + 8, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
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

        if (dataOffset < 0 || dataLength <= 4) return null

        val bb = ByteBuffer.wrap(bytes, dataOffset, dataLength).order(ByteOrder.LITTLE_ENDIAN)
        val floats: FloatArray = when {
            audioFormat == 1 && bitsPerSample == 16 -> {
                val totalShorts = dataLength / 2
                val monoCount = totalShorts / channels
                FloatArray(monoCount).also { arr ->
                    for (i in 0 until monoCount) {
                        var sum = 0f
                        for (c in 0 until channels) sum += bb.short.toFloat() / 32768f
                        arr[i] = sum / channels
                    }
                }
            }
            audioFormat == 3 && bitsPerSample == 32 -> {
                val totalFloats = dataLength / 4
                val monoCount = totalFloats / channels
                FloatArray(monoCount).also { arr ->
                    for (i in 0 until monoCount) {
                        var sum = 0f
                        for (c in 0 until channels) sum += bb.float
                        arr[i] = sum / channels
                    }
                }
            }
            else -> return null
        }

        if (floats.isEmpty()) return null
        applyManualDsp(floats, prefs)

        val out = ShortArray(floats.size)
        for (i in floats.indices) {
            out[i] = (floats[i] * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return WavResult(sampleRate, out)
    }

    private fun applyManualDsp(samples: FloatArray, prefs: AuralisPrefs) {
        // Strictly honors user-selected volume % (100% = 1.0x, up to 300% = 3.0x) and Pre-Amp dB (0..18 dB).
        // Zero automatic normalization or unsolicited loudness boost.
        val clarity = (prefs.vocalClarityPct / 100f).coerceIn(0f, 1f)
        val eq = prefs.eqPreset
        val volScale = (prefs.independentVolumePct.coerceIn(10, 300) / 100f)
        val preAmpGain = if (prefs.preAmpBoostDb > 0) {
            10.0.pow(prefs.preAmpBoostDb.coerceIn(0, 18) / 20.0).toFloat()
        } else {
            1.0f
        }
        val masterDrive = volScale * preAmpGain

        var prev = 0f
        var lpState = 0f

        for (i in samples.indices) {
            val x = samples[i]
            val hp = x - prev
            prev = x
            lpState = lpState * 0.85f + x * 0.15f

            val eqSample = when (eq) {
                EqPreset.FLAT_PURE -> if (clarity > 0f) x + hp * (0.35f * clarity) else x
                EqPreset.STUDIO_VOICE -> x + hp * (0.28f + 0.40f * clarity)
                EqPreset.STREET_LOUD -> (x + hp * (0.45f + 0.45f * clarity)) * 1.12f
                EqPreset.BASS_WARMTH -> x + lpState * 0.30f + hp * (0.18f * clarity)
                EqPreset.SOFT_NIGHT -> lpState * 0.42f + x * 0.58f
            }

            val driven = eqSample * masterDrive
            val absDriven = abs(driven)
            // Soft-knee broadcast limiter above 0.85f prevents speaker clipping when boosted up to 300%
            samples[i] = if (absDriven > 0.85f) {
                val excess = (absDriven - 0.85f) / 0.14f
                sign(driven) * (0.85f + 0.14f * tanh(excess.toDouble()).toFloat())
            } else {
                driven
            }
        }
    }

    private fun playProcessedPcm(
        pcm: ShortArray,
        sampleRate: Int,
        prefs: AuralisPrefs,
        am: AudioManager,
        usage: Int,
        streamType: Int
    ) {
        val savedVol = am.getStreamVolume(streamType)
        val maxVol = am.getStreamMaxVolume(streamType)
        var volOverridden = false

        try {
            // Only touches hardware volume if user explicitly enabled overrideHardwareVolume (OFF by default)
            if (prefs.overrideHardwareVolume) {
                val ratio = (prefs.independentVolumePct.coerceIn(10, 100)) / 100f
                val targetVol = (maxVol * ratio).toInt().coerceIn(1, maxVol)
                if (savedVol < targetVol) {
                    runCatching {
                        am.setStreamVolume(streamType, targetVol, 0)
                        volOverridden = true
                    }
                }
            }

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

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
                val written = track.write(pcm, offset, len)
                if (written < 0) break
                offset += written
            }

            while (!stopRequested.get()) {
                val headPos = runCatching { track.playbackHeadPosition }.getOrDefault(pcm.size)
                val elapsed = SystemClock.elapsedRealtime() - playStartMs
                if (headPos >= pcm.size || elapsed >= totalDurationMs + 900L) break
                Thread.sleep(30L)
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
        }
    }

    private fun requestFocus(am: AudioManager, behavior: MediaBehavior, usage: Int): AudioFocusRequest? {
        if (behavior == MediaBehavior.IGNORE) return null
        val gainType = if (behavior == MediaBehavior.PAUSE) {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        } else {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        }
        val req = AudioFocusRequest.Builder(gainType)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .build()
        runCatching { am.requestAudioFocus(req) }
        return req
    }
}
