package com.auralis.app.data

import android.content.Context
import android.content.SharedPreferences
import com.auralis.app.engine.AudioOutputChannel
import com.auralis.app.engine.ChimeStyle
import com.auralis.app.engine.EqPreset
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.UUID

enum class SmartProfile { NORMAL, OFFICE, RIDING, NIGHT, DRIVING, STUDY }
enum class ReadMode { TITLE_ONLY, FULL_MESSAGE, SMART_SUMMARY }
enum class MediaBehavior { DUCK, PAUSE, IGNORE }
enum class LuxuryTheme { SAPPHIRE_AURORA, EMERALD_PULSE, ROYAL_AMETHYST, ROSE_GOLD, OBSIDIAN_GOLD, ARCTIC_FROST }

data class VoiceSchedule(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val days: Set<Int> = emptySet(), // Calendar.SUNDAY (1)..Calendar.SATURDAY (7), empty = every day
    val enabled: Boolean = true,
    val allowVipBreakthrough: Boolean = false
)

class AuralisPrefs(context: Context) {
    companion object {
        const val APP_NAME = "Auralis"
        const val CREATOR_NAME = "NAHIM"
        private val logLock = Any()

        fun formatTime12h(hour24: Int, minute: Int): String {
            val h = when {
                hour24 == 0 -> 12
                hour24 > 12 -> hour24 - 12
                else -> hour24
            }
            val amPm = if (hour24 < 12) "AM" else "PM"
            return String.format(Locale.ENGLISH, "%d:%02d %s", h, minute, amPm)
        }
    }

    val sp: SharedPreferences = context.applicationContext
        .getSharedPreferences("auralis_nahim_prefs", Context.MODE_PRIVATE)

    var lastDiagnosticMsg: String
        get() = sp.getString("last_diag_msg", "Ready • Enable Notification Access") ?: "Ready"
        set(v) = sp.edit().putString("last_diag_msg", v).apply()

    var masterSwitch: Boolean
        get() = sp.getBoolean("master_switch", true)
        set(v) = sp.edit().putBoolean("master_switch", v).apply()

    var immortalAnchorEnabled: Boolean
        get() = sp.getBoolean("immortal_anchor", true)
        set(v) = sp.edit().putBoolean("immortal_anchor", v).apply()

    var appLanguage: String
        get() = sp.getString("app_lang", "bn") ?: "bn"
        set(v) = sp.edit().putString("app_lang", v).apply()

    var luxuryTheme: LuxuryTheme
        get() = runCatching {
            LuxuryTheme.valueOf(
                sp.getString("luxury_theme", LuxuryTheme.SAPPHIRE_AURORA.name) ?: LuxuryTheme.SAPPHIRE_AURORA.name
            )
        }.getOrDefault(LuxuryTheme.SAPPHIRE_AURORA)
        set(v) = sp.edit().putString("luxury_theme", v.name).apply()

    var biometricLockEnabled: Boolean
        get() = sp.getBoolean("biometric_lock", false)
        set(v) = sp.edit().putBoolean("biometric_lock", v).apply()

    var hapticFeedbackEnabled: Boolean
        get() = sp.getBoolean("haptic_feedback", true)
        set(v) = sp.edit().putBoolean("haptic_feedback", v).apply()

    var activeProfile: SmartProfile
        get() = runCatching {
            SmartProfile.valueOf(
                sp.getString("active_profile", SmartProfile.NORMAL.name) ?: SmartProfile.NORMAL.name
            )
        }.getOrDefault(SmartProfile.NORMAL)
        set(v) = sp.edit().putString("active_profile", v.name).apply()

    // Volume defaults to exact phone volume (100% + 0 dB + FLAT_PURE + NO hardware override)
    // User can manually raise up to 300% + 18 dB when desired; zero automatic loudness inflation.
    var independentVolumePct: Int
        get() = sp.getInt("ind_volume_pct", 100).coerceIn(10, 300)
        set(v) = sp.edit().putInt("ind_volume_pct", v.coerceIn(10, 300)).apply()

    var preAmpBoostDb: Int
        get() = sp.getInt("preamp_boost_db", 0).coerceIn(0, 18)
        set(v) = sp.edit().putInt("preamp_boost_db", v.coerceIn(0, 18)).apply()

    var vocalClarityPct: Int
        get() = sp.getInt("vocal_clarity_pct", 0).coerceIn(0, 100)
        set(v) = sp.edit().putInt("vocal_clarity_pct", v.coerceIn(0, 100)).apply()

    var eqPreset: EqPreset
        get() = runCatching {
            EqPreset.valueOf(sp.getString("eq_preset", EqPreset.FLAT_PURE.name) ?: EqPreset.FLAT_PURE.name)
        }.getOrDefault(EqPreset.FLAT_PURE)
        set(v) = sp.edit().putString("eq_preset", v.name).apply()

    var audioOutputChannel: AudioOutputChannel
        get() = runCatching {
            AudioOutputChannel.valueOf(
                sp.getString("audio_out_channel", AudioOutputChannel.MEDIA.name) ?: AudioOutputChannel.MEDIA.name
            )
        }.getOrDefault(AudioOutputChannel.MEDIA)
        set(v) = sp.edit().putString("audio_out_channel", v.name).apply()

    var overrideHardwareVolume: Boolean
        get() = sp.getBoolean("override_hw_vol", false)
        set(v) = sp.edit().putBoolean("override_hw_vol", v).apply()

    var naturalPunctuationPauses: Boolean
        get() = sp.getBoolean("natural_pauses", true)
        set(v) = sp.edit().putBoolean("natural_pauses", v).apply()

    // Custom Voice Schedules (App keeps running 24/7, only voice mutes on schedule)
    var voiceSchedulesEnabled: Boolean
        get() = sp.getBoolean("voice_schedules_enabled", true)
        set(v) = sp.edit().putBoolean("voice_schedules_enabled", v).apply()

    var announceMissedAfterSchedule: Boolean
        get() = sp.getBoolean("announce_missed_after_schedule", true)
        set(v) = sp.edit().putBoolean("announce_missed_after_schedule", v).apply()

    var wasInScheduleMute: Boolean
        get() = sp.getBoolean("was_in_schedule_mute", false)
        set(v) = sp.edit().putBoolean("was_in_schedule_mute", v).apply()

    var lastActiveScheduleLabel: String
        get() = sp.getString("last_active_sched_label", "") ?: ""
        set(v) = sp.edit().putString("last_active_sched_label", v).apply()

    fun getVoiceSchedules(): List<VoiceSchedule> {
        val raw = sp.getString("voice_schedules_json", "[]") ?: "[]"
        val list = mutableListOf<VoiceSchedule>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val daysArr = o.optJSONArray("days")
                val days = mutableSetOf<Int>()
                if (daysArr != null) {
                    for (d in 0 until daysArr.length()) {
                        days.add(daysArr.getInt(d))
                    }
                }
                list.add(
                    VoiceSchedule(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        label = o.optString("label", "Voice Mute"),
                        startHour = o.optInt("startHour", 23).coerceIn(0, 23),
                        startMinute = o.optInt("startMinute", 0).coerceIn(0, 59),
                        endHour = o.optInt("endHour", 6).coerceIn(0, 23),
                        endMinute = o.optInt("endMinute", 0).coerceIn(0, 59),
                        days = days,
                        enabled = o.optBoolean("enabled", true),
                        allowVipBreakthrough = o.optBoolean("allowVip", false)
                    )
                )
            }
        }
        return list
    }

    fun saveVoiceSchedules(list: List<VoiceSchedule>) {
        val arr = JSONArray()
        list.forEach { s ->
            val o = JSONObject().apply {
                put("id", s.id)
                put("label", s.label)
                put("startHour", s.startHour)
                put("startMinute", s.startMinute)
                put("endHour", s.endHour)
                put("endMinute", s.endMinute)
                put("days", JSONArray(s.days.toList()))
                put("enabled", s.enabled)
                put("allowVip", s.allowVipBreakthrough)
            }
            arr.put(o)
        }
        sp.edit().putString("voice_schedules_json", arr.toString()).apply()
    }

    fun getActiveScheduleNow(cal: Calendar = Calendar.getInstance()): VoiceSchedule? {
        if (!voiceSchedulesEnabled) return null
        return getVoiceSchedules().firstOrNull { it.enabled && isTimeInSchedule(it, cal) }
    }

    fun isTimeInSchedule(schedule: VoiceSchedule, cal: Calendar = Calendar.getInstance()): Boolean {
        val startMins = schedule.startHour * 60 + schedule.startMinute
        val endMins = schedule.endHour * 60 + schedule.endMinute
        if (startMins == endMins) return false

        val nowMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val today = cal.get(Calendar.DAY_OF_WEEK)

        return if (startMins < endMins) {
            val dayMatch = schedule.days.isEmpty() || schedule.days.contains(today)
            dayMatch && (nowMins in startMins until endMins)
        } else {
            // Cross-midnight window (e.g. 23:00 -> 06:30)
            if (nowMins >= startMins) {
                schedule.days.isEmpty() || schedule.days.contains(today)
            } else if (nowMins < endMins) {
                val yesterdayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                val yesterday = yesterdayCal.get(Calendar.DAY_OF_WEEK)
                schedule.days.isEmpty() || schedule.days.contains(yesterday)
            } else {
                false
            }
        }
    }

    var dailyBriefingEnabled: Boolean
        get() = sp.getBoolean("daily_briefing_on", true)
        set(v) = sp.edit().putBoolean("daily_briefing_on", v).apply()

    var lastBriefingDay: Int
        get() = sp.getInt("last_briefing_day", -1)
        set(v) = sp.edit().putInt("last_briefing_day", v).apply()

    var trustedPhoneNumber: String
        get() = sp.getString("trusted_phone", "") ?: ""
        set(v) = sp.edit().putString("trusted_phone", v).apply()

    var antiTheftSecretCode: String
        get() = sp.getString("theft_secret_code", "#AURALIS99") ?: "#AURALIS99"
        set(v) = sp.edit().putString("theft_secret_code", v).apply()

    var antiTheftSmsEnabled: Boolean
        get() = sp.getBoolean("theft_sms_on", false)
        set(v) = sp.edit().putBoolean("theft_sms_on", v).apply()

    var antiTheftWrongPinEnabled: Boolean
        get() = sp.getBoolean("theft_wrong_pin_on", false)
        set(v) = sp.edit().putBoolean("theft_wrong_pin_on", v).apply()

    var maxWrongPinAttempts: Int
        get() = sp.getInt("max_wrong_pin", 3)
        set(v) = sp.edit().putInt("max_wrong_pin", v).apply()

    var antiTheftChargerGuardArmed: Boolean
        get() = sp.getBoolean("theft_charger_armed", false)
        set(v) = sp.edit().putBoolean("theft_charger_armed", v).apply()

    var antiTheftMotionGuardArmed: Boolean
        get() = sp.getBoolean("theft_motion_armed", false)
        set(v) = sp.edit().putBoolean("theft_motion_armed", v).apply()

    var antiTheftFlashStrobe: Boolean
        get() = sp.getBoolean("theft_flash_strobe", true)
        set(v) = sp.edit().putBoolean("theft_flash_strobe", v).apply()

    var antiTheftSendSms: Boolean
        get() = sp.getBoolean("theft_send_sms", true)
        set(v) = sp.edit().putBoolean("theft_send_sms", v).apply()

    var antiTheftAutoCall: Boolean
        get() = sp.getBoolean("theft_auto_call", true)
        set(v) = sp.edit().putBoolean("theft_auto_call", v).apply()

    var wrongPinCount: Int
        get() = sp.getInt("wrong_pin_count", 0)
        set(v) = sp.edit().putInt("wrong_pin_count", v).apply()

    var lastWrongPinMs: Long
        get() = sp.getLong("last_wrong_pin_ms", 0L)
        set(v) = sp.edit().putLong("last_wrong_pin_ms", v).apply()

    var readMode: ReadMode
        get() = runCatching {
            ReadMode.valueOf(sp.getString("read_mode", ReadMode.FULL_MESSAGE.name) ?: ReadMode.FULL_MESSAGE.name)
        }.getOrDefault(ReadMode.FULL_MESSAGE)
        set(v) = sp.edit().putString("read_mode", v.name).apply()

    var globalPart1: String
        get() = sp.getString("tpl_part1_global", "Notification from") ?: "Notification from"
        set(v) = sp.edit().putString("tpl_part1_global", v).apply()

    var globalPart2: String
        get() = sp.getString("tpl_part2_global", "") ?: ""
        set(v) = sp.edit().putString("tpl_part2_global", v).apply()

    fun getPart1ForApp(pkg: String): String = sp.getString("tpl_part1_$pkg", null) ?: globalPart1
    fun getPart2ForApp(pkg: String): String = sp.getString("tpl_part2_$pkg", null) ?: globalPart2
    fun setAppTemplate(pkg: String, p1: String, p2: String) {
        sp.edit().putString("tpl_part1_$pkg", p1).putString("tpl_part2_$pkg", p2).apply()
    }

    var customRegexSkip: String
        get() = sp.getString("custom_regex_skip", "") ?: ""
        set(v) = sp.edit().putString("custom_regex_skip", v).apply()

    var useSystemDefaultVoice: Boolean
        get() = sp.getBoolean("use_system_default_voice", true)
        set(v) = sp.edit().putBoolean("use_system_default_voice", v).apply()

    var autoBilingualVoice: Boolean
        get() = sp.getBoolean("auto_bilingual_voice", true)
        set(v) = sp.edit().putBoolean("auto_bilingual_voice", v).apply()

    var speechRate: Float
        get() = sp.getFloat("speech_rate", 1.0f)
        set(v) = sp.edit().putFloat("speech_rate", v).apply()

    var speechPitch: Float
        get() = sp.getFloat("speech_pitch", 1.0f)
        set(v) = sp.edit().putFloat("speech_pitch", v).apply()

    var adaptiveSpeedLongText: Boolean
        get() = sp.getBoolean("adaptive_speed", true)
        set(v) = sp.edit().putBoolean("adaptive_speed", v).apply()

    var mediaBehavior: MediaBehavior
        get() = runCatching {
            MediaBehavior.valueOf(
                sp.getString("media_behavior", MediaBehavior.DUCK.name) ?: MediaBehavior.DUCK.name
            )
        }.getOrDefault(MediaBehavior.DUCK)
        set(v) = sp.edit().putString("media_behavior", v.name).apply()

    var chimeStyle: ChimeStyle
        get() = runCatching {
            ChimeStyle.valueOf(
                sp.getString("chime_style", ChimeStyle.CRYSTAL_AURORA.name) ?: ChimeStyle.CRYSTAL_AURORA.name
            )
        }.getOrDefault(ChimeStyle.CRYSTAL_AURORA)
        set(v) = sp.edit().putString("chime_style", v.name).apply()

    var delayBeforeSpeakMs: Long
        get() = sp.getLong("delay_speak_ms", 260L)
        set(v) = sp.edit().putLong("delay_speak_ms", v).apply()

    var useAlarmChannelInSilent: Boolean
        get() = sp.getBoolean("use_alarm_channel", false)
        set(v) = sp.edit().putBoolean("use_alarm_channel", v).apply()

    var repeatUrgentCount: Int
        get() = sp.getInt("repeat_urgent_count", 1)
        set(v) = sp.edit().putInt("repeat_urgent_count", v).apply()

    var smartFinancialParser: Boolean
        get() = sp.getBoolean("smart_financial_parser", true)
        set(v) = sp.edit().putBoolean("smart_financial_parser", v).apply()

    var groupChatSeparate: Boolean
        get() = sp.getBoolean("group_chat_separate", true)
        set(v) = sp.edit().putBoolean("group_chat_separate", v).apply()

    var burstSummarizerEnabled: Boolean
        get() = sp.getBoolean("burst_summarizer", true)
        set(v) = sp.edit().putBoolean("burst_summarizer", v).apply()

    var cleanUrls: Boolean
        get() = sp.getBoolean("clean_urls", true)
        set(v) = sp.edit().putBoolean("clean_urls", v).apply()

    var cleanEmojis: Boolean
        get() = sp.getBoolean("clean_emojis", true)
        set(v) = sp.edit().putBoolean("clean_emojis", v).apply()

    var hideOtpMessages: Boolean
        get() = sp.getBoolean("hide_otp", false)
        set(v) = sp.edit().putBoolean("hide_otp", v).apply()

    var digitByDigitNumbers: Boolean
        get() = sp.getBoolean("digit_by_digit", false)
        set(v) = sp.edit().putBoolean("digit_by_digit", v).apply()

    var expandAbbreviations: Boolean
        get() = sp.getBoolean("expand_abbr", true)
        set(v) = sp.edit().putBoolean("expand_abbr", v).apply()

    var includeTimestamp: Boolean
        get() = sp.getBoolean("include_timestamp", false)
        set(v) = sp.edit().putBoolean("include_timestamp", v).apply()

    var maxSpeechChars: Int
        get() = sp.getInt("max_speech_chars", 320)
        set(v) = sp.edit().putInt("max_speech_chars", v).apply()

    var perAppCooldownSec: Int
        get() = sp.getInt("app_cooldown_sec", 4)
        set(v) = sp.edit().putInt("app_cooldown_sec", v).apply()

    var privacyOnLockScreen: Boolean
        get() = sp.getBoolean("privacy_on_lock", false)
        set(v) = sp.edit().putBoolean("privacy_on_lock", v).apply()

    var muteWhenScreenOn: Boolean
        get() = sp.getBoolean("mute_screen_on", false)
        set(v) = sp.edit().putBoolean("mute_screen_on", v).apply()

    var screenOnGraceDelayMs: Long
        get() = sp.getLong("screen_grace_ms", 0L)
        set(v) = sp.edit().putLong("screen_grace_ms", v).apply()

    var headphoneOnlyMode: Boolean
        get() = sp.getBoolean("headphone_only", false)
        set(v) = sp.edit().putBoolean("headphone_only", v).apply()

    var speakingOnlyWhenCharging: Boolean
        get() = sp.getBoolean("only_when_charging", false)
        set(v) = sp.edit().putBoolean("only_when_charging", v).apply()

    var shakeToStop: Boolean
        get() = sp.getBoolean("shake_to_stop", true)
        set(v) = sp.edit().putBoolean("shake_to_stop", v).apply()

    var shakeSensitivity: Float
        get() = sp.getFloat("shake_sensitivity", 13.5f)
        set(v) = sp.edit().putFloat("shake_sensitivity", v).apply()

    var faceDownMute: Boolean
        get() = sp.getBoolean("face_down_mute", false)
        set(v) = sp.edit().putBoolean("face_down_mute", v).apply()

    var respectSystemDnd: Boolean
        get() = sp.getBoolean("respect_dnd", true)
        set(v) = sp.edit().putBoolean("respect_dnd", v).apply()

    var quietHoursEnabled: Boolean
        get() = sp.getBoolean("quiet_hours_on", false)
        set(v) = sp.edit().putBoolean("quiet_hours_on", v).apply()

    var quietStartHour: Int
        get() = sp.getInt("quiet_start_hr", 23)
        set(v) = sp.edit().putInt("quiet_start_hr", v).apply()

    var quietEndHour: Int
        get() = sp.getInt("quiet_end_hr", 6)
        set(v) = sp.edit().putInt("quiet_end_hr", v).apply()

    var batteryLowAlertPct: Int
        get() = sp.getInt("battery_low_pct", 15)
        set(v) = sp.edit().putInt("battery_low_pct", v).apply()

    var batteryFullAlertPct: Int
        get() = sp.getInt("battery_full_pct", 100)
        set(v) = sp.edit().putInt("battery_full_pct", v).apply()

    var batteryOverheatTempC: Int
        get() = sp.getInt("battery_overheat_c", 43)
        set(v) = sp.edit().putInt("battery_overheat_c", v).apply()

    var batteryColdAlertC: Int
        get() = sp.getInt("battery_cold_c", 5)
        set(v) = sp.edit().putInt("battery_cold_c", v).apply()

    var announceBatteryAlerts: Boolean
        get() = sp.getBoolean("announce_battery", true)
        set(v) = sp.edit().putBoolean("announce_battery", v).apply()

    var announceChargerState: Boolean
        get() = sp.getBoolean("announce_charger", true)
        set(v) = sp.edit().putBoolean("announce_charger", v).apply()

    var announceCallerName: Boolean
        get() = sp.getBoolean("announce_caller", true)
        set(v) = sp.edit().putBoolean("announce_caller", v).apply()

    var announceMissedCall: Boolean
        get() = sp.getBoolean("announce_missed_call", true)
        set(v) = sp.edit().putBoolean("announce_missed_call", v).apply()

    var announceNetworkChange: Boolean
        get() = sp.getBoolean("announce_network", false)
        set(v) = sp.edit().putBoolean("announce_network", v).apply()

    var announceRingerChange: Boolean
        get() = sp.getBoolean("announce_ringer", false)
        set(v) = sp.edit().putBoolean("announce_ringer", v).apply()

    var hourlyTimeChime: Boolean
        get() = sp.getBoolean("hourly_chime", false)
        set(v) = sp.edit().putBoolean("hourly_chime", v).apply()

    var pausedUntilMs: Long
        get() = sp.getLong("paused_until_ms", 0L)
        set(v) = sp.edit().putLong("paused_until_ms", v).apply()

    var vipKeywordsRaw: String
        get() = sp.getString("vip_keywords", "") ?: ""
        set(v) = sp.edit().putString("vip_keywords", v).apply()

    var blacklistWordsRaw: String
        get() = sp.getString("blacklist_words", "") ?: ""
        set(v) = sp.edit().putString("blacklist_words", v).apply()

    var logRetentionDays: Int
        get() = sp.getInt("log_retention_days", 30)
        set(v) = sp.edit().putInt("log_retention_days", v).apply()

    fun getBlockedApps(): Set<String> = sp.getStringSet("blocked_apps", emptySet())?.toSet() ?: emptySet()
    fun setBlockedApps(set: Set<String>) = sp.edit().putStringSet("blocked_apps", set).apply()

    fun getVipKeywords(): List<String> = vipKeywordsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    fun getBlacklistWords(): List<String> = blacklistWordsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun getPronunciationMap(): MutableMap<String, String> {
        val raw = sp.getString("pronunciation_dict", """{"৳":"Taka","Tk":"Taka"}""") ?: "{}"
        val map = mutableMapOf<String, String>()
        runCatching {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.getString(k) }
        }
        return map
    }

    fun savePronunciationMap(map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        sp.edit().putString("pronunciation_dict", obj.toString()).apply()
    }

    data class LogEntry(val time: Long, val app: String, val title: String, val spoken: String)

    fun getOfflineLogs(): List<LogEntry> = synchronized(logLock) {
        val arr = runCatching { JSONArray(sp.getString("offline_logs", "[]")) }.getOrDefault(JSONArray())
        val list = mutableListOf<LogEntry>()
        val cutoff = System.currentTimeMillis() - (logRetentionDays * 86_400_000L)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val t = o.optLong("time")
            if (t >= cutoff) {
                list.add(LogEntry(t, o.optString("app"), o.optString("title"), o.optString("spoken")))
            }
        }
        list
    }

    fun appendOfflineLog(appName: String, title: String, spokenText: String, incrementSpokenCount: Boolean = true) {
        synchronized(logLock) {
            val arr = runCatching { JSONArray(sp.getString("offline_logs", "[]")) }.getOrDefault(JSONArray())
            val item = JSONObject().apply {
                put("time", System.currentTimeMillis())
                put("app", appName)
                put("title", title)
                put("spoken", spokenText)
            }
            val newArr = JSONArray().apply {
                put(item)
                for (i in 0 until minOf(arr.length(), 199)) put(arr.get(i))
            }
            val edit = sp.edit().putString("offline_logs", newArr.toString())
            if (incrementSpokenCount) {
                val count = sp.getInt("total_spoken_count", 0) + 1
                val statsObj = runCatching { JSONObject(sp.getString("app_stats_json", "{}")) }.getOrDefault(JSONObject())
                statsObj.put(appName, statsObj.optInt(appName, 0) + 1)
                edit.putInt("total_spoken_count", count)
                edit.putString("app_stats_json", statsObj.toString())
            }
            edit.apply()
        }
    }

    fun getTopAppStats(): List<Pair<String, Int>> = synchronized(logLock) {
        val obj = runCatching { JSONObject(sp.getString("app_stats_json", "{}")) }.getOrDefault(JSONObject())
        val list = mutableListOf<Pair<String, Int>>()
        obj.keys().forEach { k -> list.add(k to obj.optInt(k, 0)) }
        list.sortedByDescending { it.second }.take(6)
    }

    fun getTotalSpokenCount(): Int = sp.getInt("total_spoken_count", 0)
    fun clearAllLogs() = synchronized(logLock) {
        sp.edit().putString("offline_logs", "[]").putString("app_stats_json", "{}").apply()
    }

    fun applyProfilePreset(profile: SmartProfile) {
        activeProfile = profile
        when (profile) {
            SmartProfile.NORMAL -> {
                readMode = ReadMode.FULL_MESSAGE
                headphoneOnlyMode = false
                privacyOnLockScreen = false
                quietHoursEnabled = false
                muteWhenScreenOn = false
            }
            SmartProfile.OFFICE -> {
                readMode = ReadMode.TITLE_ONLY
                privacyOnLockScreen = true
                headphoneOnlyMode = false
                muteWhenScreenOn = true
            }
            SmartProfile.RIDING -> {
                readMode = ReadMode.TITLE_ONLY
                headphoneOnlyMode = true
                shakeToStop = true
                muteWhenScreenOn = false
            }
            SmartProfile.NIGHT -> {
                quietHoursEnabled = true
                privacyOnLockScreen = true
            }
            SmartProfile.DRIVING -> {
                readMode = ReadMode.FULL_MESSAGE
                headphoneOnlyMode = true
                adaptiveSpeedLongText = true
                shakeToStop = true
            }
            SmartProfile.STUDY -> {
                readMode = ReadMode.SMART_SUMMARY
                muteWhenScreenOn = true
                privacyOnLockScreen = true
            }
        }
    }

    fun exportConfigJson(): String {
        val obj = JSONObject()
        obj.put("creator", CREATOR_NAME)
        obj.put("app", APP_NAME)
        obj.put("globalPart1", globalPart1)
        obj.put("globalPart2", globalPart2)
        obj.put("readMode", readMode.name)
        obj.put("luxuryTheme", luxuryTheme.name)
        obj.put("chimeStyle", chimeStyle.name)
        obj.put("independentVolumePct", independentVolumePct)
        obj.put("preAmpBoostDb", preAmpBoostDb)
        obj.put("vocalClarityPct", vocalClarityPct)
        obj.put("eqPreset", eqPreset.name)
        obj.put("audioOutputChannel", audioOutputChannel.name)
        obj.put("overrideHardwareVolume", overrideHardwareVolume)
        obj.put("speechRate", speechRate.toDouble())
        obj.put("speechPitch", speechPitch.toDouble())
        obj.put("pronunciation", sp.getString("pronunciation_dict", "{}"))
        obj.put("voiceSchedules", sp.getString("voice_schedules_json", "[]"))
        obj.put("voiceSchedulesEnabled", voiceSchedulesEnabled)
        obj.put("announceMissedAfterSchedule", announceMissedAfterSchedule)
        obj.put("vip", vipKeywordsRaw)
        obj.put("blacklist", blacklistWordsRaw)
        obj.put("trustedPhone", trustedPhoneNumber)
        return obj.toString(2)
    }

    fun importConfigJson(raw: String): Boolean = runCatching {
        val obj = JSONObject(raw)
        if (obj.has("globalPart1")) globalPart1 = obj.getString("globalPart1")
        if (obj.has("globalPart2")) globalPart2 = obj.getString("globalPart2")
        if (obj.has("readMode")) readMode = ReadMode.valueOf(obj.getString("readMode"))
        if (obj.has("luxuryTheme")) luxuryTheme = LuxuryTheme.valueOf(obj.getString("luxuryTheme"))
        if (obj.has("chimeStyle")) chimeStyle = ChimeStyle.valueOf(obj.getString("chimeStyle"))
        if (obj.has("independentVolumePct")) independentVolumePct = obj.getInt("independentVolumePct")
        if (obj.has("preAmpBoostDb")) preAmpBoostDb = obj.getInt("preAmpBoostDb")
        if (obj.has("vocalClarityPct")) vocalClarityPct = obj.getInt("vocalClarityPct")
        if (obj.has("eqPreset")) eqPreset = EqPreset.valueOf(obj.getString("eqPreset"))
        if (obj.has("audioOutputChannel")) audioOutputChannel = AudioOutputChannel.valueOf(obj.getString("audioOutputChannel"))
        if (obj.has("overrideHardwareVolume")) overrideHardwareVolume = obj.getBoolean("overrideHardwareVolume")
        if (obj.has("speechRate")) speechRate = obj.getDouble("speechRate").toFloat()
        if (obj.has("speechPitch")) speechPitch = obj.getDouble("speechPitch").toFloat()
        if (obj.has("pronunciation")) sp.edit().putString("pronunciation_dict", obj.getString("pronunciation")).apply()
        if (obj.has("voiceSchedules")) sp.edit().putString("voice_schedules_json", obj.getString("voiceSchedules")).apply()
        if (obj.has("voiceSchedulesEnabled")) voiceSchedulesEnabled = obj.getBoolean("voiceSchedulesEnabled")
        if (obj.has("announceMissedAfterSchedule")) announceMissedAfterSchedule = obj.getBoolean("announceMissedAfterSchedule")
        if (obj.has("vip")) vipKeywordsRaw = obj.getString("vip")
        if (obj.has("blacklist")) blacklistWordsRaw = obj.getString("blacklist")
        if (obj.has("trustedPhone")) trustedPhoneNumber = obj.getString("trustedPhone")
        true
    }.getOrDefault(false)
}
