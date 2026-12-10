package com.auralis.app.service

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.Person
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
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

    companion object {
        @Volatile
        var isListenerBound: Boolean = false
            private set

        private const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val EXTRA_WIFI_AP_STATE = "wifi_state"
        private const val WIFI_AP_STATE_DISABLED = 11
        private const val WIFI_AP_STATE_ENABLED = 13
    }

    private lateinit var prefs: AuralisPrefs
    private lateinit var audioManager: AudioManager
    private lateinit var powerManager: PowerManager
    private lateinit var sensorManager: SensorManager
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var telephonyManager: TelephonyManager
    private lateinit var locationManager: LocationManager

    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var isTtsReady = false
    @Volatile private var isTtsInitializing = false
    private var ttsInitStartedAtMs = 0L
    private var defaultSystemLocale: Locale = Locale.getDefault()

    private val pendingSpeech = mutableListOf<Triple<String, Boolean, Boolean>>()
    private val pendingLock = Any()

    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var monitorsRegistered = false
    private var monitorsArmedAtMs = 0L

    private val lastAppSpokenTime = ConcurrentHashMap<String, Long>()
    private val lastAppHash = ConcurrentHashMap<String, Int>()
    private val burstCounterMap = ConcurrentHashMap<String, MutableList<Long>>()
    private val burstCooldownMap = ConcurrentHashMap<String, Long>()
    private val missedNightBuffer = mutableListOf<String>()
    private val missedScheduleBuffer = mutableListOf<String>()

    private var announcedLowPct = false
    private var announcedFullPct = false
    private var announcedOverheat = false
    private var announcedCold = false
    @Volatile private var isSpeakingNow = false
    @Volatile private var isCallActive = false
    private var wasRinging = false
    private var lastCallerName: String? = null
    private var lastShakeTime = 0L

    // Tracked Notification-Bar & Transport states
    @Volatile private var wifiConnected = false
    @Volatile private var mobileDataConnected = false
    @Volatile private var vpnConnected = false
    @Volatile private var btAudioConnected = false
    @Volatile private var wiredHeadsetConnected = false
    @Volatile private var airplaneModeOn = false
    @Volatile private var locationEnabled = false
    @Volatile private var batterySaverOn = false
    @Volatile private var hotspotOn = false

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
                Intent.ACTION_TIME_TICK -> {
                    syncScheduleTransition()
                    checkHourlyTimeChime()
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> handleRingerModeChange()
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val nowOn = Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
                    if (nowOn != airplaneModeOn) {
                        airplaneModeOn = nowOn
                        if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                            speakSystemAlert(if (nowOn) "Airplane mode on" else "Airplane mode off")
                        }
                    }
                }
                LocationManager.MODE_CHANGED_ACTION -> {
                    val nowOn = locationManager.isLocationEnabled
                    if (nowOn != locationEnabled) {
                        locationEnabled = nowOn
                        if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                            speakSystemAlert(if (nowOn) "Location turned on" else "Location turned off")
                        }
                    }
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val nowOn = powerManager.isPowerSaveMode
                    if (nowOn != batterySaverOn) {
                        batterySaverOn = nowOn
                        if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                            speakSystemAlert(if (nowOn) "Battery saver on" else "Battery saver off")
                        }
                    }
                }
                ACTION_WIFI_AP_STATE_CHANGED -> {
                    val state = intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1)
                    val nowOn = when (state) {
                        WIFI_AP_STATE_ENABLED -> true
                        WIFI_AP_STATE_DISABLED -> false
                        else -> hotspotOn
                    }
                    if (nowOn != hotspotOn) {
                        hotspotOn = nowOn
                        if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                            speakSystemAlert(if (nowOn) "Hotspot turned on" else "Hotspot turned off")
                        }
                    }
                }
            }
        }
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!wifiConnected) {
                wifiConnected = true
                if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                    speakSystemAlert("Wi-Fi connected")
                }
            }
        }

        override fun onLost(network: Network) {
            mainHandler.postDelayed({
                val stillHasWifi = hasActiveTransport(NetworkCapabilities.TRANSPORT_WIFI)
                if (!stillHasWifi && wifiConnected) {
                    wifiConnected = false
                    if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                        speakSystemAlert("Wi-Fi disconnected")
                        // If Mobile Data was already kept active silently in background and now takes over
                        if (hasActiveTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && mobileDataConnected) {
                            speakSystemAlert("Mobile data connected")
                        }
                    }
                }
            }, 250L)
        }
    }

    private val mobileDataCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!mobileDataConnected) {
                mobileDataConnected = true
                if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                    speakSystemAlert("Mobile data connected")
                }
            }
        }

        override fun onLost(network: Network) {
            mainHandler.postDelayed({
                val stillHasData = hasActiveTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                if (!stillHasData && mobileDataConnected) {
                    mobileDataConnected = false
                    if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                        speakSystemAlert("Mobile data disconnected")
                    }
                }
            }, 250L)
        }
    }

    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!vpnConnected) {
                vpnConnected = true
                if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                    speakSystemAlert("VPN connected")
                }
            }
        }

        override fun onLost(network: Network) {
            mainHandler.postDelayed({
                val stillHasVpn = hasActiveTransport(NetworkCapabilities.TRANSPORT_VPN, requireInternet = false)
                if (!stillHasVpn && vpnConnected) {
                    vpnConnected = false
                    if (isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                        speakSystemAlert("VPN disconnected")
                    }
                }
            }, 250L)
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            syncExternalAudioStates(announce = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            syncExternalAudioStates(announce = true)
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
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        initTtsEngine(force = true)
        ensureSystemMonitorsRegistered()

        HealthWatchdogWorker.schedule(applicationContext)
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(applicationContext)
            ImmortalKeepAliveService.scheduleHeartbeat(applicationContext, 5 * 60 * 1000L)
        }
    }

    @Synchronized
    private fun initTtsEngine(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && isTtsInitializing && (now - ttsInitStartedAtMs) < 7000L) return
        isTtsInitializing = true
        ttsInitStartedAtMs = now
        isTtsReady = false
        runCatching { tts?.shutdown() }
        tts = TextToSpeech(applicationContext, this)
    }

    private fun ensureSystemMonitorsRegistered() {
        if (monitorsRegistered) return
        monitorsRegistered = true
        monitorsArmedAtMs = SystemClock.elapsedRealtime()

        // Snapshot initial states so startup never fires false announcements
        wifiConnected = hasActiveTransport(NetworkCapabilities.TRANSPORT_WIFI)
        mobileDataConnected = hasActiveTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        vpnConnected = hasActiveTransport(NetworkCapabilities.TRANSPORT_VPN, requireInternet = false)
        airplaneModeOn = Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        locationEnabled = runCatching { locationManager.isLocationEnabled }.getOrDefault(false)
        batterySaverOn = powerManager.isPowerSaveMode
        syncExternalAudioStates(announce = false)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(ACTION_WIFI_AP_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemEventsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemEventsReceiver, filter)
        }

        runCatching {
            val wifiReq = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(wifiReq, wifiCallback)
        }
        runCatching {
            val dataReq = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(dataReq, mobileDataCallback)
        }
        runCatching {
            val vpnReq = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            connectivityManager.registerNetworkCallback(vpnReq, vpnCallback)
        }
        runCatching {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        }
        registerCallMonitor()
    }

    private fun isPastStartupGuard(): Boolean =
        (SystemClock.elapsedRealtime() - monitorsArmedAtMs) >= 2500L

    private fun hasActiveTransport(transportType: Int, requireInternet: Boolean = true): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            connectivityManager.allNetworks.any { net ->
                val caps = connectivityManager.getNetworkCapabilities(net) ?: return@any false
                val hasTransport = caps.hasTransport(transportType)
                if (!requireInternet) hasTransport else hasTransport && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }.getOrDefault(false)
    }

    private fun syncExternalAudioStates(announce: Boolean) {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasBtNow = outputs.any { dev ->
            val isBleHeadset = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            val isBleSpeaker = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                isBleHeadset || isBleSpeaker
        }
        val hasWiredNow = outputs.any { dev ->
            dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

        if (hasBtNow != btAudioConnected) {
            btAudioConnected = hasBtNow
            if (announce && isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                speakSystemAlert(if (hasBtNow) "Bluetooth audio connected" else "Bluetooth audio disconnected")
            }
        }
        if (hasWiredNow != wiredHeadsetConnected) {
            wiredHeadsetConnected = hasWiredNow
            if (announce && isPastStartupGuard() && prefs.announceNetworkChange && prefs.masterSwitch) {
                speakSystemAlert(if (hasWiredNow) "Headphones connected" else "Headphones disconnected")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(applicationContext)
        }
        return START_STICKY
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isListenerBound = true
        syncScheduleTransition()
        prefs.lastDiagnosticMsg = buildReadyDiagnostic()
        ensureSystemMonitorsRegistered()
        HealthWatchdogWorker.schedule(applicationContext)
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(applicationContext)
        }
        if (!isTtsReady) {
            initTtsEngine(force = false)
        }
        if (prefs.antiTheftMotionGuardArmed) startMotionGuardSensor()
    }

    override fun onListenerDisconnected() {
        isListenerBound = false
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
            prefs.lastDiagnosticMsg = buildReadyDiagnostic()
            val queued = synchronized(pendingLock) {
                val copy = pendingSpeech.toList()
                pendingSpeech.clear()
                copy
            }
            queued.forEach { (txt, bn, retried) -> enqueueSpeech(txt, bn, retried) }
        } else {
            isTtsReady = false
            prefs.lastDiagnosticMsg = "TTS Init Failed ($status) — Check Phone TTS"
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || !prefs.masterSwitch) return
        if (System.currentTimeMillis() < prefs.pausedUntilMs) return
        if (sbn.packageName == packageName || isCallOngoing() || AntiTheftManager.isSirenActive()) return

        if (!isTtsReady) {
            initTtsEngine(force = false)
        }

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

        val activeSchedule = prefs.getActiveScheduleNow()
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

        if (activeSchedule != null) {
            prefs.wasInScheduleMute = true
            prefs.lastActiveScheduleLabel = activeSchedule.label
            if (!(activeSchedule.allowVipBreakthrough && processed.isUrgentVip)) {
                prefs.appendOfflineLog("$appName [Scheduled Mute]", title, processed.text, incrementSpokenCount = false)
                if (missedScheduleBuffer.size < 50) missedScheduleBuffer.add("$appName: $title")
                prefs.lastDiagnosticMsg =
                    "Running 24/7 • Voice Off (${activeSchedule.label} until ${AuralisPrefs.formatTime12h(activeSchedule.endHour, activeSchedule.endMinute)})"
                ImmortalKeepAliveService.refreshNotification(applicationContext)
                AuralisWidgetProvider.refreshAll(applicationContext)
                return
            }
        } else {
            syncScheduleTransition()
        }

        if (!processed.isUrgentVip) {
            if (isQuietHoursActive() || prefs.activeProfile == SmartProfile.NIGHT) {
                if (missedNightBuffer.size < 50) missedNightBuffer.add("$appName: $title")
                prefs.lastDiagnosticMsg = "Running 24/7 • Quiet Hours"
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

        if (prefs.burstSummarizerEnabled) {
            val times = burstCounterMap.getOrPut(sbn.packageName) { mutableListOf() }
            times.removeAll { now - it > 8_000L }
            times.add(now)
            val lastBurst = burstCooldownMap[sbn.packageName] ?: 0L
            if (times.size >= 4 && (now - lastBurst) > 12_000L) {
                burstCooldownMap[sbn.packageName] = now
                times.clear()
                lastAppSpokenTime[sbn.packageName] = now
                acquireWakeLock()
                enqueueSpeech("Multiple new messages from $appName", isBangla = false, alreadyRetried = false)
                return
            }
        }

        lastAppSpokenTime[sbn.packageName] = now
        lastAppHash[sbn.packageName] = contentHash
        prefs.appendOfflineLog(appName, title, processed.text, incrementSpokenCount = true)
        prefs.lastDiagnosticMsg = "Last Spoken: $appName"
        AuralisWidgetProvider.refreshAll(applicationContext)

        val repeatCount = if (processed.isUrgentVip) prefs.repeatUrgentCount.coerceIn(1, 3) else 1
        val finalDelay = maxOf(prefs.delayBeforeSpeakMs, prefs.screenOnGraceDelayMs)

        acquireWakeLock()
        mainHandler.postDelayed({
            if (!prefs.masterSwitch || isCallOngoing()) {
                finishSpeechCleanup()
                return@postDelayed
            }
            if (!processed.isUrgentVip && prefs.muteWhenScreenOn && powerManager.isInteractive) {
                finishSpeechCleanup()
                return@postDelayed
            }
            repeat(repeatCount) {
                enqueueSpeech(processed.text, processed.isBanglaDominant, alreadyRetried = false)
            }
        }, finalDelay)
    }

    private fun extractNotificationContent(notification: Notification): Triple<String, String, String?> {
        val extras = notification.extras ?: return Triple("", "", null)
        var title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.lastOrNull()?.toString()?.trim()

        var body = bigText?.takeIf { it.isNotEmpty() }
            ?: normalText?.takeIf { it.isNotEmpty() }
            ?: textLines?.takeIf { it.isNotEmpty() }
            ?: subText
            ?: ""
        val convoTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()

        @Suppress("DEPRECATION")
        val msgArray = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>()?.toTypedArray()
        }

        if (!msgArray.isNullOrEmpty()) {
            val lastBundle = msgArray.lastOrNull()
            if (lastBundle != null) {
                val msgText = lastBundle.getCharSequence("text")?.toString()?.trim()
                val legacySender = lastBundle.getCharSequence("sender")?.toString()?.trim()
                val personSender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    lastBundle.getParcelable("sender_person", Person::class.java)?.name?.toString()?.trim()
                } else {
                    @Suppress("DEPRECATION")
                    lastBundle.getParcelable<Person>("sender_person")?.name?.toString()?.trim()
                }
                val resolvedSender = personSender?.takeIf { it.isNotEmpty() } ?: legacySender
                if (!msgText.isNullOrBlank()) body = msgText
                if (!resolvedSender.isNullOrBlank() && title.isBlank()) title = resolvedSender
            }
        }
        return Triple(title, body, convoTitle)
    }

    private fun enqueueSpeech(text: String, isBangla: Boolean, alreadyRetried: Boolean, waitCycles: Int = 0) {
        if (!isTtsReady || tts == null) {
            synchronized(pendingLock) {
                if (pendingSpeech.size < 12) pendingSpeech.add(Triple(text, isBangla, alreadyRetried))
            }
            if (!isTtsInitializing) {
                initTtsEngine(force = false)
            }
            return
        }
        acquireWakeLock()

        // If another utterance is currently speaking, wait briefly so chimes and back-to-back alerts never overlap
        if (MasterAudioPipeline.isBusy() && waitCycles < 20) {
            mainHandler.postDelayed({
                enqueueSpeech(text, isBangla, alreadyRetried, waitCycles + 1)
            }, 350L)
            return
        }

        val chime = prefs.chimeStyle
        if (chime != ChimeStyle.OFF) {
            StudioChimeEngine.playChime(chime, prefs)
        }

        val chimeWait = if (chime != ChimeStyle.OFF) 330L else 20L
        mainHandler.postDelayed({
            if (!prefs.masterSwitch || isCallOngoing()) {
                finishSpeechCleanup()
                return@postDelayed
            }

            val engine = tts
            if (engine != null) {
                val bnLocale = Locale.forLanguageTag("bn-BD")
                if (isBangla && (prefs.autoBilingualVoice || defaultSystemLocale.language != "bn")) {
                    val avail = runCatching { engine.isLanguageAvailable(bnLocale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                    if (avail >= TextToSpeech.LANG_AVAILABLE) {
                        runCatching { engine.language = bnLocale }
                    }
                } else if (!isBangla) {
                    runCatching {
                        engine.language = if (defaultSystemLocale.language == "bn" && prefs.autoBilingualVoice) {
                            Locale.ENGLISH
                        } else {
                            defaultSystemLocale
                        }
                    }
                }

                val rate = if (prefs.adaptiveSpeedLongText && text.length > 140) {
                    (prefs.speechRate + 0.12f).coerceAtMost(2.0f)
                } else {
                    prefs.speechRate
                }
                runCatching {
                    engine.setSpeechRate(rate)
                    engine.setPitch(prefs.speechPitch)
                }
            }

            val naturalText = if (prefs.naturalPunctuationPauses) {
                text.replace("। ", ". ").replace(", ", ", ")
            } else {
                text
            }

            MasterAudioPipeline.speak(
                context = applicationContext,
                tts = engine,
                text = naturalText,
                prefs = prefs,
                onStart = {
                    isSpeakingNow = true
                    if (prefs.shakeToStop || prefs.faceDownMute || prefs.antiTheftMotionGuardArmed) {
                        mainHandler.post { startAccelerometer() }
                    }
                },
                onComplete = { finishSpeechCleanup() },
                onEngineError = {
                    if (!alreadyRetried) {
                        prefs.lastDiagnosticMsg = "Rebinding Voice Engine..."
                        synchronized(pendingLock) {
                            if (pendingSpeech.size < 12) pendingSpeech.add(Triple(text, isBangla, true))
                        }
                        mainHandler.post { initTtsEngine(force = true) }
                    } else {
                        prefs.lastDiagnosticMsg = "Voice Engine Error — Check System TTS"
                    }
                }
            )
        }, chimeWait)
    }

    fun speakSystemAlert(message: String) {
        if (!prefs.masterSwitch || isCallOngoing() || AntiTheftManager.isSirenActive()) return
        if (prefs.getActiveScheduleNow() != null || isQuietHoursActive()) return
        if (prefs.respectSystemDnd && isSystemDndActive()) return
        enqueueSpeech(message, isBangla = false, alreadyRetried = false)
    }

    private fun syncScheduleTransition() {
        val activeSchedule = prefs.getActiveScheduleNow()
        if (activeSchedule != null) {
            if (!prefs.wasInScheduleMute || prefs.lastActiveScheduleLabel != activeSchedule.label) {
                prefs.wasInScheduleMute = true
                prefs.lastActiveScheduleLabel = activeSchedule.label
                prefs.lastDiagnosticMsg =
                    "Running 24/7 • Voice Off (${activeSchedule.label} until ${AuralisPrefs.formatTime12h(activeSchedule.endHour, activeSchedule.endMinute)})"
                ImmortalKeepAliveService.refreshNotification(applicationContext)
                AuralisWidgetProvider.refreshAll(applicationContext)
            }
        } else if (prefs.wasInScheduleMute) {
            val endedLabel = prefs.lastActiveScheduleLabel.ifBlank { "Scheduled mute" }
            prefs.wasInScheduleMute = false
            prefs.lastActiveScheduleLabel = ""
            prefs.lastDiagnosticMsg = buildReadyDiagnostic()
            ImmortalKeepAliveService.refreshNotification(applicationContext)
            AuralisWidgetProvider.refreshAll(applicationContext)

            val missedCount = missedScheduleBuffer.size
            missedScheduleBuffer.clear()
            if (prefs.masterSwitch && prefs.announceMissedAfterSchedule && missedCount > 0 && !isQuietHoursActive()) {
                enqueueSpeech(
                    "$endedLabel ended. You had $missedCount notifications while voice was scheduled off.",
                    isBangla = false,
                    alreadyRetried = false
                )
            }
        }
    }

    private fun buildReadyDiagnostic(): String {
        val activeSchedule = prefs.getActiveScheduleNow()
        return if (activeSchedule != null) {
            "Running 24/7 • Voice Off (${activeSchedule.label} until ${AuralisPrefs.formatTime12h(activeSchedule.endHour, activeSchedule.endMinute)})"
        } else if (isTtsReady) {
            "Listener & Voice Engine Ready"
        } else {
            "Listener Connected • Warming Voice"
        }
    }

    private fun isCallOngoing(): Boolean {
        val mode = audioManager.mode
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return true
        if (isCallActive && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            @Suppress("DEPRECATION")
            val state = runCatching { telephonyManager.callState }.getOrDefault(TelephonyManager.CALL_STATE_IDLE)
            if (state == TelephonyManager.CALL_STATE_IDLE) {
                isCallActive = false
            }
        }
        return isCallActive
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
                isCallActive = false
                if (wasRinging && prefs.announceMissedCall && prefs.masterSwitch) {
                    val missedFrom = lastCallerName ?: "someone"
                    speakSystemAlert("Missed call from $missedFrom")
                }
                wasRinging = false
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
        if (!MasterAudioPipeline.isBusy()) {
            isSpeakingNow = false
            mainHandler.post { stopAllSensors() }
            releaseWakeLock()
        }
    }

    private fun isHeadsetOrBluetoothConnected(): Boolean {
        return btAudioConnected || wiredHeadsetConnected || audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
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
        if (!prefs.masterSwitch || isQuietHoursActive() || prefs.getActiveScheduleNow() != null) return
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
        if (audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT &&
            prefs.activeProfile != SmartProfile.NIGHT &&
            !prefs.useAlarmChannelInSilent
        ) {
            MasterAudioPipeline.stopAll(tts)
        }
    }

    private fun getAppLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("App")

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Auralis::VoiceWake")
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(45_000L)
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            runCatching { wakeLock?.release() }
        }
    }

    override fun onDestroy() {
        isListenerBound = false
        if (monitorsRegistered) {
            runCatching { unregisterReceiver(systemEventsReceiver) }
            runCatching { connectivityManager.unregisterNetworkCallback(wifiCallback) }
            runCatching { connectivityManager.unregisterNetworkCallback(mobileDataCallback) }
            runCatching { connectivityManager.unregisterNetworkCallback(vpnCallback) }
            runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
            monitorsRegistered = false
        }
        MasterAudioPipeline.stopAll(tts)
        runCatching { tts?.shutdown() }
        finishSpeechCleanup()
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.scheduleReviveNow(applicationContext, 600L)
        }
        super.onDestroy()
    }
}
