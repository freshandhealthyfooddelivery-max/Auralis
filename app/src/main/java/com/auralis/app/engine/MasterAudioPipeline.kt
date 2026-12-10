package com.auralis.app.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.MediaBehavior
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class EqPreset { STUDIO_VOICE, STREET_LOUD, BASS_WARMTH, SOFT_NIGHT, FLAT_PURE }
enum class AudioOutputChannel { MEDIA, NOTIFICATION, ALARM }

object MasterAudioPipeline {

    private val executor = Executors.newSingleThreadExecutor()
    private val stopRequested = AtomicBoolean(false)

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
        stopRequested.set(false)

        executor.execute {
            if (stopRequested.get()) {
                onComplete()
                return@execute
            }

            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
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

            val focusReq = requestFocus(am, prefs.mediaBehavior, usage)
            val latch = CountDownLatch(1)
            val utteranceId = "auralis_${System.nanoTime()}"
            var hasError = false

            try {
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )

                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {
                        if (id == utteranceId) onStart()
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
                })

                val relVol = (prefs.independentVolumePct.coerceIn(10, 100) / 100f)
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, relVol)
                    putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, streamType)
                }

                val res = tts.speak(text, TextToSpeech.QUEUE_ADD, params, utteranceId)
                if (res == TextToSpeech.ERROR) {
                    hasError = true
                } else {
                    latch.await(25, TimeUnit.SECONDS)
                }

                if (hasError) {
                    onEngineError()
                }
            } catch (_: Throwable) {
                onEngineError()
            } finally {
                focusReq?.let { runCatching { am.abandonAudioFocusRequest(it) } }
                onComplete()
            }
        }
    }

    fun stopAll(tts: TextToSpeech? = null) {
        stopRequested.set(true)
        runCatching { tts?.stop() }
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
