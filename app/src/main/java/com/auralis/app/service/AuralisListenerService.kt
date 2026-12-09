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
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.auralis.app.R
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.SmartProfile
import com.auralis.app.engine.AdvancedTextProcessor
import com.auralis.app.engine.ChimeStyle
import com.auralis.app.engine.MasterAudioPipeline
import com.auralis.app.engine.StudioChimeEngine
import com.auralis.app.security.AntiTheftManager
import com.auralis.app.widget.AuralisWidgetProvider
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
    @Volatile private var isTtsReady = false
    @Volatile private var isTtsInitializing = false
    private var ttsInitStartedAtMs = 0L
    private var defaultSystemLocale: Locale = Locale.getDefault()

    private val pendingSpeech = mutableListOf<Pair<String, Boolean>>()
    private val pendingLock = Any()

    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var monitorsRegistered = false

    private val lastAppSpokenTime = ConcurrentHashMap<String, Long>()
    private val lastAppHash = ConcurrentHashMap<String, Int>()
    private val burstCounterMap = ConcurrentHashMap<String, MutableList<Long>>()
    private val missedNightBuffer = mutableListOf<String>()

    private var announcedLowPct = false
    private var announcedFullPct = false
    private var announcedOverheat = false
    private var announcedCold = false
    @Volatile private var isSpeakingNow = false
    @Volatile private var isCallActive = false
    private var wasRinging = false
    private var lastCallerName: String? = null
    private var lastShakeTime = 0L

    private val systemEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryChanged(intent)
                Intent.ACTION_POWER_CONNECTED -> if (prefs.announceChargerState) speakSystemAlert("Charger connected")
                Intent.ACTION_POWER_DISCONNECTED -> {
                    if (prefs.antiTheftChargerGuardArmed) {
                        prefs.antiTheftChargerGuardArmed = false
                        AntiTheftManager.triggerFullTheftProtocol(applicationContext, "Charger Unplugged While Armed")
                    } else if (prefs.announceChargerState) {
                        speakSystemAlert("Charger disconnected")
                    }
                }
                Intent.ACTION_USER_PRESENT -> deliverMorningBriefingIfReady()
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

        initTtsEngine(force = true)
        ensureSystemMonitorsRegistered()

        HealthWatchdogWorker.schedule(applicationContext)
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(applicationContext)
            ImmortalKeepAliveService.scheduleHeartbeat(applicationContext, 10 * 60 * 1000L)
        }
        if (Build.VERSION.SDK_INT >= 37) {
            startSilentMediaChannelForApi37()
        }
    }

    private fun initTtsEngine(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && isTtsInitializing && (now - ttsInitStartedAtMs) < 5000L) return
        isTtsInitializing = true
        ttsInitStartedAtMs = now
        isTtsReady = false
        runCatching { tts?.shutdown() }
        tts = TextToSpeech(applicationContext, this)
    }

    private fun ensureSystemMonitorsRegistered() {
        if (monitorsRegistered) return
        monitorsRegistered = true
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(applicationContext)
        }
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
            startForeground(701, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        prefs.lastDiagnosticMsg = "Listener Connected • Ready"
        ensureSystemMonitorsRegistered()
        HealthWatchdogWorker.schedule(applicationContext)
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(applicationContext)
        }
        if (!isTtsReady && !isTtsInitializing) {
            initTtsEngine(force = false)
        }
        if (prefs.antiTheftMotionGuardArmed) startMotionGuardSensor()
    }

    override fun onListenerDisconnected() {
        prefs.lastDiagnosticMsg = "Listener Reconnecting..."
        stopAllSensors()
        super.onListenerDisconnected()
        if (prefs.masterSwitch) {
            requestRebind(ComponentName(this, AuralisListenerService::class.java))
            ImmortalKeepAliveService.scheduleReviveNow(applicationContext, 450L)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (prefs.masterSwitch) {
            requestRebind(ComponentName(this, AuralisListenerService::class.java))
            ImmortalKeepAliveService.scheduleReviveNow(applicationContext, 450L)
        }
    }

    override fun onInit(status: Int) {
        isTtsInitializing = false
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            defaultSystemLocale = tts?.voice?.locale ?: Locale.getDefault()
            if (tts?.language == null) {
                runCatching { tts?.language = defaultSystemLocale }
            }
            prefs.lastDiagnosticMsg = "Listener & Voice Engine Ready"
            val queued = synchronized(pendingLock) {
                val copy = pendingSpeech.toList()
                pendingSpeech.clear()
                copy
            }
            queued.forEach { (txt, bn) -> enqueueSpeech(txt, bn) }
        } else {
            isTtsReady = false
            prefs.lastDiagnosticMsg = "TTS Init Failed ($status) — Check Phone TTS"
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || !prefs.masterSwitch) return
        if (System.currentTimeMillis() < prefs.pausedUntilMs) return
        if (sbn.packageName == packageName || isCallActive || AntiTheftManager.isSirenActive()) return

        val notification = sbn.notification
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (prefs.getBlockedApps().contains(sbn.packageName)) return

        val (title, body, convoTitle) = extractNotificationContent(notification)
        if (title.isEmpty() && body.isEmpty()) return

        val contentHash = "$title|$body".hashCode()
        val now = System.currentTimeMillis()
        val lastTime = lastAppSpokenTime[sbn.packageName] ?: 0L
        if (lastAppHash[sbn.packageName] == contentHash && (now - lastTime) < 10_000L) return
        if ((now - lastTime) < (prefs.perAppCooldownSec * 1000L)) return

        val appName = getAppLabel(sbn.packageName)

        if (prefs.burstSummarizerEnabled) {
            val times = burstCounterMap.getOrPut(sbn.packageName) { mutableListOf() }
            times.removeAll { now - it > 8_000L }
            times.add(now)
            if (times.size == 4) {
                lastAppSpokenTime[sbn.packageName] = now
                enqueueSpeech("Multiple new messages from $appName", false)
                return
            } else if (times.size > 4) {
                return
            }
        }

        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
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
                prefs.lastDiagnosticMsg = "Muted: Quiet Hours"
                return
            }
            if (prefs.respectSystemDnd && isSystemDndActive()) {
                prefs.lastDiagnosticMsg = "Muted: Phone DND Active"
                return
            }
            if (prefs.muteWhenScreenOn && powerManager.isInteractive) {
                prefs.lastDiagnosticMsg = "Muted: Screen On Mode"
                return
            }
            if (prefs.headphoneOnlyMode && !isHeadsetOrBluetoothConnected()) {
                prefs.lastDiagnosticMsg = "Muted: Waiting Headset/BT"
                return
            }
            if (prefs.speakingOnlyWhenCharging && !isPhoneCharging()) {
                prefs.lastDiagnosticMsg = "Muted: Waiting Charger"
                return
            }
        }

        lastAppSpokenTime[sbn.packageName] = now
        lastAppHash[sbn.packageName] = contentHash
        prefs.appendOfflineLog(appName, title, processed.text)
        prefs.lastDiagnosticMsg = "Last Spoken: $appName"
        AuralisWidgetProvider.refreshAll(applicationContext)

        val repeatCount = if (processed.isUrgentVip) prefs.repeatUrgentCount.coerceIn(1, 3) else 1
        val finalDelay = maxOf(prefs.delayBeforeSpeakMs, prefs.screenOnGraceDelayMs)

        mainHandler.postDelayed({
            if (!processed.isUrgentVip && prefs.muteWhenScreenOn && powerManager.isInteractive) return@postDelayed
            repeat(repeatCount) {
                enqueueSpeech(processed.text, processed.isBanglaDominant)
            }
        }, finalDelay)
    }

    private fun extractNotificationContent(notification: Notification): Triple<String, String, String?> {
        val extras = notification.extras
        var title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        var body = bigText?.takeIf { it.isNotEmpty() } ?: normalText ?: subText ?: ""
        val convoTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()

        // WhatsApp / Messenger / Telegram MessagingStyle থেকে আসল মেসেজ বের করা
        @Suppress("DEPRECATION")
        val msgArray = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!msgArray.isNullOrEmpty()) {
            val lastBundle = msgArray.lastOrNull() as? Bundle
            val msgText = lastBundle?.getCharSequence("text")?.toString()?.trim()
            val msgSender = lastBundle?.getCharSequence("sender")?.toString()?.trim()
            if (!msgText.isNullOrBlank()) body = msgText
            if (!msgSender.isNullOrBlank() && title.isBlank()) title = msgSender
        }
        return Triple(title, body, convoTitle)
    }

    private fun enqueueSpeech(text: String, isBangla: Boolean) {
        if (!isTtsReady || tts == null) {
            synchronized(pendingLock) {
                if (pendingSpeech.size < 10) pendingSpeech.add(text to isBangla)
            }
            if (!isTtsInitializing) {
                initTtsEngine(force = false)
            }
            return
        }
        acquireWakeLock()

        val chime = prefs.chimeStyle
        if (chime != ChimeStyle.OFF) {
            StudioChimeEngine.playChime(chime, prefs.useAlarmChannelInSilent)
        }

        val chimeWait = if (chime != ChimeStyle.OFF) 340L else 20L
        mainHandler.postDelayed({
            if (!prefs.masterSwitch) {
                releaseWakeLock()
                return@postDelayed
            }

            val engine = tts
            if (engine != null) {
                val bnLocale = Locale.forLanguageTag("bn-BD")
                if (isBangla && (prefs.autoBilingualVoice || defaultSystemLocale.language != "bn")) {
                    val avail = engine.isLanguageAvailable(bnLocale)
                    if (avail >= TextToSpeech.LANG_AVAILABLE) {
                        engine.language = bnLocale
                    }
                } else if (!isBangla) {
                    engine.language = if (defaultSystemLocale.language == "bn" && prefs.autoBilingualVoice) Locale.ENGLISH else defaultSystemLocale
                }

                val rate = if (prefs.adaptiveSpeedLongText && text.length > 140) {
                    (prefs.speechRate + 0.12f).coerceAtMost(2.0f)
                } else {
                    prefs.speechRate
                }
                engine.setSpeechRate(rate)
                engine.setPitch(prefs.speechPitch)
            }

            val naturalText = if (prefs.naturalPunctuationPauses) {
                text.replace("। ", ". ").replace(", ", ", ")
            } else text

            MasterAudioPipeline.speak(
                context = applicationContext,
                tts = engine,
                text = naturalText,
                prefs = prefs,
                onStart = {
                    isSpeakingNow = true
                    if (prefs.shakeToStop || prefs.faceDownMute || prefs.antiTheftMotionGuardArmed) {
                        startAccelerometer()
                    }
                },
                onComplete = { finishSpeechCleanup() }
            )
        }, chimeWait)
    }

    fun speakSystemAlert(message: String) {
        if (!prefs.masterSwitch || isQuietHoursActive() || isCallActive || AntiTheftManager.isSirenActive()) return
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

        if (tempC <= prefs.batteryColdAlertC && !announcedCold) {
            announcedCold = true
            speakSystemAlert("Battery temperature is very cold, $tempC degrees")
        } else if (tempC > prefs.batteryColdAlertC + 3) announcedCold = false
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
                wasRinging = true
                val caller = resolveContactName(incomingNumber) ?: "Unknown caller"
                lastCallerName = caller
                if (prefs.announceCallerName && prefs.masterSwitch) {
                    speakSystemAlert("Incoming call from $caller")
                }
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                isCallActive = true
                wasRinging = false
                MasterAudioPipeline.stopAll(tts)
                finishSpeechCleanup()
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (wasRinging && prefs.announceMissedCall && prefs.masterSwitch) {
                    val missedFrom = lastCallerName ?: "someone"
                    speakSystemAlert("Missed call from $missedFrom")
                }
                wasRinging = false
                isCallActive = false
            }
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

    private fun startAccelerometer() {
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    private fun startMotionGuardSensor() = startAccelerometer()

    private fun stopAllSensors() {
        if (!prefs.antiTheftMotionGuardArmed) {
            sensorManager.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val gForce = sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH

        if (prefs.antiTheftMotionGuardArmed && gForce > 8.5f) {
            prefs.antiTheftMotionGuardArmed = false
            AntiTheftManager.triggerFullTheftProtocol(applicationContext, "Phone Moved While Motion Guard Armed")
            return
        }

        if (isSpeakingNow && prefs.faceDownMute && z < -8.5f) {
            MasterAudioPipeline.stopAll(tts)
            finishSpeechCleanup()
            return
        }

        val now = System.currentTimeMillis()
        if (isSpeakingNow && prefs.shakeToStop && gForce > prefs.shakeSensitivity && (now - lastShakeTime) > 800L) {
            lastShakeTime = now
            MasterAudioPipeline.stopAll(tts)
            finishSpeechCleanup()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun finishSpeechCleanup() {
        isSpeakingNow = false
        stopAllSensors()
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

    private fun isPhoneCharging(): Boolean {
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.isCharging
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

    private fun deliverMorningBriefingIfReady() {
        if (!prefs.masterSwitch || isQuietHoursActive()) return
        val missedCount = missedNightBuffer.size
        if (missedCount > 0) missedNightBuffer.clear()

        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_YEAR)
        val hr = cal.get(Calendar.HOUR_OF_DAY)

        if (prefs.dailyBriefingEnabled && prefs.lastBriefingDay != today && hr in 5..11) {
            prefs.lastBriefingDay = today
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            val missedText = if (missedCount > 0) "You have $missedCount missed notifications." else "No missed notifications."
            speakSystemAlert("Good morning. Time is $timeStr, battery is $pct percent. $missedText")
        } else if (missedCount > 0) {
            speakSystemAlert("You had $missedCount missed notifications during quiet hours")
        }
    }

    private fun handleRingerModeChange() {
        if (!prefs.masterSwitch) return
        if (prefs.announceRingerChange) {
            val modeText = when (audioManager.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Phone set to silent"
                AudioManager.RINGER_MODE_VIBRATE -> "Phone set to vibrate"
                else -> "Phone ringer normal"
            }
            if (audioManager.ringerMode != AudioManager.RINGER_MODE_SILENT) speakSystemAlert(modeText)
        }
        if (audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT && prefs.activeProfile != SmartProfile.NIGHT) {
            MasterAudioPipeline.stopAll(tts)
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
        if (monitorsRegistered) {
            runCatching { unregisterReceiver(systemEventsReceiver) }
            runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
            monitorsRegistered = false
        }
        MasterAudioPipeline.stopAll(tts)
        tts?.shutdown()
        finishSpeechCleanup()
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.scheduleReviveNow(applicationContext, 600L)
        }
        super.onDestroy()
    }
}
