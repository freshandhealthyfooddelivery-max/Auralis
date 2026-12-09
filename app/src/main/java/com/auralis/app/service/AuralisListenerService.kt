package com.auralis.app.service

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.*
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.auralis.app.R
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.MediaBehavior
import com.auralis.app.data.SmartProfile
import com.auralis.app.engine.AdvancedTextProcessor
import com.auralis.app.engine.ChimeStyle
import com.auralis.app.engine.StudioChimeEngine
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt

class AuralisListenerService : NotificationListenerService(), TextToSpeech.OnInitListener, SensorEventListener {

    private lateinit var prefs: AuralisPrefs
    private lateinit var audioManager: AudioManager
    private lateinit var powerManager: PowerManager
    private lateinit var sensorManager: SensorManager
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var telephonyManager: TelephonyManager

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var ttsSessionId: Int = 0
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val lastAppSpokenTime = ConcurrentHashMap<String, Long>()
    private val lastAppHash = ConcurrentHashMap<String, Int>()
    private val missedNightBuffer = mutableListOf<String>()

    private var announcedLowPct = false
    private var announcedFullPct = false
    private var announcedOverheat = false
    private var isSpeakingNow = false
    private var isCallActive = false
    private var lastShakeTime = 0L

    private val systemEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryChanged(intent)
                Intent.ACTION_POWER_CONNECTED -> if (prefs.announceChargerState) speakSystemAlert("Charger connected")
                Intent.ACTION_POWER_DISCONNECTED -> if (prefs.announceChargerState) speakSystemAlert("Charger disconnected")
                Intent.ACTION_USER_PRESENT -> deliverMorningCatchUpIfReady()
                Intent.ACTION_TIME_TICK -> checkHourlyTimeChime()
                AudioManager.RINGER_MODE_CHANGED_ACTION -> handleRingerModeChange()
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (prefs.announceNetworkChange && prefs.masterSwitch) speakSystemAlert("Internet connected")
        }
        override fun onLost(network: Network) {
            if (prefs.announceNetworkChange && prefs.masterSwitch) speakSystemAlert("Internet disconnected")
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = AuralisPrefs(applicationContext)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

        ttsSessionId = audioManager.generateAudioSessionId()
        tts = TextToSpeech(applicationContext, this)
        HealthWatchdogWorker.schedule(applicationContext)

        if (Build.VERSION.SDK_INT >= 37) {
            startSilentMediaChannelForApi37()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 37) {
            startSilentMediaChannelForApi37()
        }
        return START_STICKY
    }

    private fun startSilentMediaChannelForApi37() {
        runCatching {
            val channelId = "auralis_audio_37"
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "Auralis Engine", NotificationManager.IMPORTANCE_MIN).apply {
                        setShowBadge(false)
                    }
                )
            }
            val n = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_auralis_tile)
                .setContentTitle("Auralis • NAHIM")
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setSilent(true)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(701, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(701, n)
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        HealthWatchdogWorker.schedule(applicationContext)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemEventsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemEventsReceiver, filter)
        }
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }
        registerCallMonitor()
    }

    override fun onListenerDisconnected() {
        runCatching { unregisterReceiver(systemEventsReceiver) }
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        super.onListenerDisconnected()
        if (prefs.masterSwitch) {
            requestRebind(ComponentName(this, AuralisListenerService::class.java))
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (prefs.masterSwitch) {
            requestRebind(ComponentName(this, AuralisListenerService::class.java))
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            runCatching {
                loudnessEnhancer = LoudnessEnhancer(ttsSessionId).apply {
                    setTargetGain(prefs.loudnessBoostDb)
                    enabled = prefs.loudnessBoostDb > 0
                }
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeakingNow = true
                    requestAudioFocusIfNeeded()
                    if (prefs.shakeToStop) startShakeListening()
                }
                override fun onDone(utteranceId: String?) { finishSpeechCleanup() }
                override fun onError(utteranceId: String?) { finishSpeechCleanup() }
            })
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || !prefs.masterSwitch) return
        if (System.currentTimeMillis() < prefs.pausedUntilMs) return
        if (sbn.packageName == packageName || isCallActive) return

        val notification = sbn.notification
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if (prefs.getBlockedApps().contains(sbn.packageName)) return

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val body = bigText?.takeIf { it.isNotEmpty() } ?: normalText ?: ""
        val convoTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
        if (title.isEmpty() && body.isEmpty()) return

        val contentHash = "$title|$body".hashCode()
        val now = System.currentTimeMillis()
        val lastTime = lastAppSpokenTime[sbn.packageName] ?: 0L
        if (lastAppHash[sbn.packageName] == contentHash && (now - lastTime) < 10_000L) return
        if ((now - lastTime) < (prefs.perAppCooldownSec * 1000L)) return

        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val appName = getAppLabel(sbn.packageName)

        val processed = AdvancedTextProcessor.process(
            prefs = prefs,
            packageName = sbn.packageName,
            appName = appName,
            rawTitle = title,
            rawBody = body,
            conversationTitle = convoTitle,
            isScreenLocked = keyguard.isKeyguardLocked
        ) ?: return

        if (!processed.isUrgentVip) {
            if (isQuietHoursActive() || prefs.activeProfile == SmartProfile.NIGHT) {
                missedNightBuffer.add("$appName: $title")
                return
            }
            if (prefs.respectSystemDnd && isSystemDndActive()) return
            if (prefs.muteWhenScreenOn && powerManager.isInteractive) return
            if (prefs.headphoneOnlyMode && !isHeadsetOrBluetoothConnected()) return
        }

        lastAppSpokenTime[sbn.packageName] = now
        lastAppHash[sbn.packageName] = contentHash
        prefs.appendOfflineLog(appName, title, processed.text)
        enqueueSpeech(processed.text, processed.isBanglaDominant)
    }

    private fun enqueueSpeech(text: String, isBangla: Boolean) {
        if (!isTtsReady) return
        acquireWakeLock()

        val chime = prefs.chimeStyle
        if (chime != ChimeStyle.OFF) {
            StudioChimeEngine.playChime(chime, prefs.useAlarmChannelInSilent)
        }

        val effectiveDelay = if (chime != ChimeStyle.OFF) maxOf(prefs.delayBeforeSpeakMs, 380L) else prefs.delayBeforeSpeakMs
        mainHandler.postDelayed({
            if (!prefs.masterSwitch) {
                releaseWakeLock()
                return@postDelayed
            }
            if (!prefs.useSystemDefaultVoice && prefs.autoBilingualVoice) {
                tts?.language = if (isBangla) Locale("bn", "BD") else Locale.ENGLISH
            }
            tts?.setSpeechRate(prefs.speechRate)
            tts?.setPitch(prefs.speechPitch)
            runCatching {
                loudnessEnhancer?.setTargetGain(prefs.loudnessBoostDb)
                loudnessEnhancer?.enabled = prefs.loudnessBoostDb > 0
            }

            val usage = if (prefs.useAlarmChannelInSilent) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_ASSISTANT
            tts?.setAudioAttributes(
                AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, ttsSessionId)
            }
            tts?.speak(text, TextToSpeech.QUEUE_ADD, params, System.currentTimeMillis().toString())
        }, effectiveDelay)
    }

    fun speakSystemAlert(message: String) {
        if (!prefs.masterSwitch || !isTtsReady || isQuietHoursActive() || isCallActive) return
        enqueueSpeech(message, isBangla = false)
    }

    private fun handleBatteryChanged(intent: Intent) {
        if (!prefs.masterSwitch || !prefs.announceBatteryAlerts) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = (level * 100) / scale.coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10

        if (!isCharging && pct <= prefs.batteryLowAlertPct && !announcedLowPct) {
            announcedLowPct = true
            speakSystemAlert("Battery low, $pct percent remaining")
        } else if (pct > prefs.batteryLowAlertPct + 3) announcedLowPct = false

        if (isCharging && pct >= prefs.batteryFullAlertPct && !announcedFullPct) {
            announcedFullPct = true
            speakSystemAlert("Battery charged to $pct percent")
        } else if (pct < prefs.batteryFullAlertPct - 5) announcedFullPct = false

        if (tempC >= prefs.batteryOverheatTempC && !announcedOverheat) {
            announcedOverheat = true
            speakSystemAlert("Warning, phone temperature is high, $tempC degrees")
        } else if (tempC < prefs.batteryOverheatTempC - 3) announcedOverheat = false
    }

    private fun registerCallMonitor() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                telephonyManager.registerTelephonyCallback(
                    mainExecutor,
                    object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                        override fun onCallStateChanged(state: Int) = handleCallState(state, null)
                    }
                )
            } else {
                @Suppress("DEPRECATION")
                telephonyManager.listen(object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) = handleCallState(state, phoneNumber)
                }, PhoneStateListener.LISTEN_CALL_STATE)
            }
        }
    }

    private fun handleCallState(state: Int, incomingNumber: String?) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                isCallActive = false
                if (prefs.announceCallerName && prefs.masterSwitch) {
                    val caller = resolveContactName(incomingNumber) ?: "Unknown caller"
                    speakSystemAlert("Incoming call from $caller")
                }
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                isCallActive = true
                tts?.stop()
                finishSpeechCleanup()
            }
            TelephonyManager.CALL_STATE_IDLE -> isCallActive = false
        }
    }

    private fun resolveContactName(number: String?): String? {
        if (number.isNullOrBlank()) return null
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return number
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return runCatching {
            contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else number
            }
        }.getOrDefault(number)
    }

    private fun startShakeListening() {
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    private fun stopShakeListening() { sensorManager.unregisterListener(this) }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!isSpeakingNow || event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val gForce = sqrt(event.values[0] * event.values[0] + event.values[1] * event.values[1] + event.values[2] * event.values[2]) - SensorManager.GRAVITY_EARTH
        val now = System.currentTimeMillis()
        if (gForce > 13.5f && (now - lastShakeTime) > 800L) {
            lastShakeTime = now
            tts?.stop()
            finishSpeechCleanup()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun requestAudioFocusIfNeeded() {
        val behavior = prefs.mediaBehavior
        if (behavior == MediaBehavior.IGNORE) return
        val gainType = if (behavior == MediaBehavior.PAUSE) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        val req = AudioFocusRequest.Builder(gainType)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        focusRequest = req
        runCatching { audioManager.requestAudioFocus(req) }
    }

    private fun finishSpeechCleanup() {
        isSpeakingNow = false
        stopShakeListening()
        focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        releaseWakeLock()
    }

    private fun isHeadsetOrBluetoothConnected(): Boolean {
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            val isBle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) it.type == AudioDeviceInfo.TYPE_BLE_HEADSET else false
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET || isBle
        }
    }

    private fun isQuietHoursActive(): Boolean {
        if (!prefs.quietHoursEnabled) return false
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val s = prefs.quietStartHour
        val e = prefs.quietEndHour
        return if (s <= e) hr in s until e else (hr >= s || hr < e)
    }

    private fun isSystemDndActive(): Boolean {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }

    private fun checkHourlyTimeChime() {
        if (!prefs.hourlyTimeChime || !prefs.masterSwitch) return
        val cal = Calendar.getInstance()
        if (cal.get(Calendar.MINUTE) == 0) {
            val hr = cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
            val amPm = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
            speakSystemAlert("It is $hr o'clock $amPm")
        }
    }

    private fun deliverMorningCatchUpIfReady() {
        if (missedNightBuffer.isNotEmpty() && !isQuietHoursActive()) {
            val count = missedNightBuffer.size
            missedNightBuffer.clear()
            speakSystemAlert("You had $count missed notifications during quiet hours")
        }
    }

    private fun handleRingerModeChange() {
        if (prefs.masterSwitch && audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT && prefs.activeProfile != SmartProfile.NIGHT) {
            tts?.stop()
        }
    }

    private fun getAppLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("App")

    private fun acquireWakeLock() {
        if (wakeLock == null) wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Auralis::VoiceWake")
        if (wakeLock?.isHeld == false) wakeLock?.acquire(40_000L)
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) wakeLock?.release()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        runCatching { loudnessEnhancer?.release() }
        finishSpeechCleanup()
        super.onDestroy()
    }
}
