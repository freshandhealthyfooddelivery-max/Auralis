package com.auralis.app.security

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.engine.MasterAudioPipeline
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

object AntiTheftManager {

    private val isSirenRunning = AtomicBoolean(false)
    @Volatile private var lastTriggerMs = 0L
    @Volatile private var savedAlarmVolume: Int? = null

    fun isSirenActive(): Boolean = isSirenRunning.get()

    fun triggerFullTheftProtocol(context: Context, reason: String) {
        val prefs = AuralisPrefs(context)
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 15_000L) return
        lastTriggerMs = now

        prefs.appendOfflineLog("SECURITY", "Anti-Theft Triggered", reason, incrementSpokenCount = false)
        MasterAudioPipeline.stopAll(null)
        startSiren(context, prefs.antiTheftFlashStrobe)
        sendLocationSmsAndCall(context, prefs, reason)
    }

    fun startSiren(context: Context, withFlashStrobe: Boolean = true) {
        if (!isSirenRunning.compareAndSet(false, true)) return

        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            savedAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
        }

        Thread({
            var track: AudioTrack? = null
            try {
                val sampleRate = 48000
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4800)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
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

                val chunk = ShortArray(2400)
                var phase = 0.0
                var tick = 0L
                val maxTicks = (sampleRate * 180L) / chunk.size // 3-minute safety timeout

                track.play()
                while (isSirenRunning.get() && tick < maxTicks) {
                    val cyclePos = (tick % 20) / 20.0
                    val freq = if (cyclePos < 0.5) {
                        780.0 + (cyclePos * 2.0 * 700.0)
                    } else {
                        1480.0 - ((cyclePos - 0.5) * 2.0 * 700.0)
                    }
                    for (i in chunk.indices) {
                        phase += 2.0 * PI * freq / sampleRate
                        chunk[i] = (sin(phase) * 0.95 * Short.MAX_VALUE).toInt().toShort()
                    }
                    val written = track.write(chunk, 0, chunk.size)
                    if (written < 0) break
                    tick++
                }
            } catch (_: Throwable) {
            } finally {
                runCatching {
                    track?.stop()
                    track?.release()
                }
                isSirenRunning.set(false)
                setTorch(context, false)
            }
        }, "AuralisTheftSiren").start()

        if (withFlashStrobe) {
            startFlashStrobe(context)
        }
    }

    fun stopSiren(context: Context) {
        isSirenRunning.set(false)
        setTorch(context, false)
        savedAlarmVolume?.let { prevVol ->
            runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_ALARM, prevVol, 0)
            }
            savedAlarmVolume = null
        }
    }

    private fun startFlashStrobe(context: Context) {
        Thread({
            var state = false
            while (isSirenRunning.get()) {
                state = !state
                setTorch(context, state)
                runCatching { Thread.sleep(220L) }
            }
            setTorch(context, false)
        }, "AuralisStrobe").start()
    }

    private fun setTorch(context: Context, on: Boolean) {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            for (id in cm.cameraIdList) {
                val hasFlash = cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (hasFlash) {
                    cm.setTorchMode(id, on)
                    break
                }
            }
        }
    }

    private fun sendLocationSmsAndCall(context: Context, prefs: AuralisPrefs, reason: String) {
        val trustedNumber = prefs.trustedPhoneNumber.trim()
        if (trustedNumber.isEmpty()) return

        fetchBestLocation(context) { loc ->
            val msg = if (loc != null) {
                val lat = "%.6f".format(loc.latitude)
                val lon = "%.6f".format(loc.longitude)
                val acc = loc.accuracy.toInt()
                "ALERT Auralis (NAHIM)! $reason. Location: https://maps.google.com/?q=$lat,$lon (Acc: ${acc}m)"
            } else {
                "ALERT Auralis (NAHIM)! $reason. GPS is disabled or unavailable on phone."
            }

            if (prefs.antiTheftSendSms) {
                sendSmsSafely(context, trustedNumber, msg)
            }
            if (prefs.antiTheftAutoCall) {
                Handler(Looper.getMainLooper()).postDelayed({
                    placeCallSafely(context, trustedNumber)
                }, 1500L)
            }
        }
    }

    private fun fetchBestLocation(context: Context, onResult: (Location?) -> Unit) {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            onResult(null)
            return
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val fallbackLoc = runCatching {
            listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
        }.getOrNull()

        val provider = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) ->
                LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                LocationManager.GPS_PROVIDER
            else ->
                LocationManager.NETWORK_PROVIDER
        }

        val delivered = AtomicBoolean(false)
        val signal = CancellationSignal()
        Handler(Looper.getMainLooper()).postDelayed({
            if (delivered.compareAndSet(false, true)) {
                signal.cancel()
                onResult(fallbackLoc)
            }
        }, 5000L)

        runCatching {
            lm.getCurrentLocation(provider, signal, context.mainExecutor) { freshLoc ->
                if (delivered.compareAndSet(false, true)) {
                    onResult(freshLoc ?: fallbackLoc)
                }
            }
        }.onFailure {
            if (delivered.compareAndSet(false, true)) onResult(fallbackLoc)
        }
    }

    private fun sendSmsSafely(context: Context, number: String, message: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(message)
            smsManager.sendMultipartTextMessage(number, null, parts, null, null)
        }
    }

    private fun placeCallSafely(context: Context, number: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            tm.placeCall(Uri.fromParts("tel", number, null), Bundle())
        }.onFailure {
            runCatching {
                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }
}
