package com.auralis.app.data

import android.content.Context
import android.content.SharedPreferences
import com.auralis.app.engine.ChimeStyle
import org.json.JSONArray
import org.json.JSONObject

enum class SmartProfile { NORMAL, OFFICE, RIDING, NIGHT }
enum class ReadMode { TITLE_ONLY, FULL_MESSAGE }
enum class MediaBehavior { DUCK, PAUSE, IGNORE }
enum class LuxuryTheme { SAPPHIRE_AURORA, EMERALD_PULSE, ROYAL_AMETHYST, ROSE_GOLD }

class AuralisPrefs(context: Context) {
    companion object {
        const val APP_NAME = "Auralis"
        const val CREATOR_NAME = "NAHIM"
    }

    val sp: SharedPreferences = context.getSharedPreferences("auralis_nahim_prefs", Context.MODE_PRIVATE)

    var masterSwitch: Boolean
        get() = sp.getBoolean("master_switch", true)
        set(v) = sp.edit().putBoolean("master_switch", v).apply()

    var appLanguage: String
        get() = sp.getString("app_lang", "bn") ?: "bn"
        set(v) = sp.edit().putString("app_lang", v).apply()

    var luxuryTheme: LuxuryTheme
        get() = runCatching {
            LuxuryTheme.valueOf(sp.getString("luxury_theme", LuxuryTheme.SAPPHIRE_AURORA.name) ?: LuxuryTheme.SAPPHIRE_AURORA.name)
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
            SmartProfile.valueOf(sp.getString("active_profile", SmartProfile.NORMAL.name) ?: SmartProfile.NORMAL.name)
        }.getOrDefault(SmartProfile.NORMAL)
        set(v) = sp.edit().putString("active_profile", v.name).apply()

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

    var useSystemDefaultVoice: Boolean
        get() = sp.getBoolean("use_system_default_voice", true)
        set(v) = sp.edit().putBoolean("use_system_default_voice", v).apply()

    var autoBilingualVoice: Boolean
        get() = sp.getBoolean("auto_bilingual_voice", false)
        set(v) = sp.edit().putBoolean("auto_bilingual_voice", v).apply()

    var speechRate: Float
        get() = sp.getFloat("speech_rate", 1.0f)
        set(v) = sp.edit().putFloat("speech_rate", v).apply()

    var speechPitch: Float
        get() = sp.getFloat("speech_pitch", 1.0f)
        set(v) = sp.edit().putFloat("speech_pitch", v).apply()

    var mediaBehavior: MediaBehavior
        get() = runCatching {
            MediaBehavior.valueOf(sp.getString("media_behavior", MediaBehavior.DUCK.name) ?: MediaBehavior.DUCK.name)
        }.getOrDefault(MediaBehavior.DUCK)
        set(v) = sp.edit().putString("media_behavior", v.name).apply()

    var loudnessBoostDb: Int
        get() = sp.getInt("loudness_boost", 350)
        set(v) = sp.edit().putInt("loudness_boost", v).apply()

    var chimeStyle: ChimeStyle
        get() = runCatching {
            ChimeStyle.valueOf(sp.getString("chime_style", ChimeStyle.CRYSTAL_AURORA.name) ?: ChimeStyle.CRYSTAL_AURORA.name)
        }.getOrDefault(ChimeStyle.CRYSTAL_AURORA)
        set(v) = sp.edit().putString("chime_style", v.name).apply()

    var delayBeforeSpeakMs: Long
        get() = sp.getLong("delay_speak_ms", 260L)
        set(v) = sp.edit().putLong("delay_speak_ms", v).apply()

    var useAlarmChannelInSilent: Boolean
        get() = sp.getBoolean("use_alarm_channel", false)
        set(v) = sp.edit().putBoolean("use_alarm_channel", v).apply()

    var smartFinancialParser: Boolean
        get() = sp.getBoolean("smart_financial_parser", true)
        set(v) = sp.edit().putBoolean("smart_financial_parser", v).apply()

    var groupChatSeparate: Boolean
        get() = sp.getBoolean("group_chat_separate", true)
        set(v) = sp.edit().putBoolean("group_chat_separate", v).apply()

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

    var headphoneOnlyMode: Boolean
        get() = sp.getBoolean("headphone_only", false)
        set(v) = sp.edit().putBoolean("headphone_only", v).apply()

    var shakeToStop: Boolean
        get() = sp.getBoolean("shake_to_stop", true)
        set(v) = sp.edit().putBoolean("shake_to_stop", v).apply()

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

    var announceBatteryAlerts: Boolean
        get() = sp.getBoolean("announce_battery", true)
        set(v) = sp.edit().putBoolean("announce_battery", v).apply()

    var announceChargerState: Boolean
        get() = sp.getBoolean("announce_charger", true)
        set(v) = sp.edit().putBoolean("announce_charger", v).apply()

    var announceCallerName: Boolean
        get() = sp.getBoolean("announce_caller", true)
        set(v) = sp.edit().putBoolean("announce_caller", v).apply()

    var announceNetworkChange: Boolean
        get() = sp.getBoolean("announce_network", false)
        set(v) = sp.edit().putBoolean("announce_network", v).apply()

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

    fun getBlockedApps(): Set<String> = sp.getStringSet("blocked_apps", emptySet()) ?: emptySet()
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

    fun getOfflineLogs(): List<LogEntry> {
        val arr = runCatching { JSONArray(sp.getString("offline_logs", "[]")) }.getOrDefault(JSONArray())
        val list = mutableListOf<LogEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(LogEntry(o.optLong("time"), o.optString("app"), o.optString("title"), o.optString("spoken")))
        }
        return list
    }

    fun appendOfflineLog(appName: String, title: String, spokenText: String) {
        val arr = runCatching { JSONArray(sp.getString("offline_logs", "[]")) }.getOrDefault(JSONArray())
        val item = JSONObject().apply {
            put("time", System.currentTimeMillis())
            put("app", appName)
            put("title", title)
            put("spoken", spokenText)
        }
        val newArr = JSONArray().apply {
            put(item)
            for (i in 0 until minOf(arr.length(), 99)) put(arr.get(i))
        }
        val count = sp.getInt("total_spoken_count", 0) + 1
        sp.edit().putString("offline_logs", newArr.toString()).putInt("total_spoken_count", count).apply()
    }

    fun getTotalSpokenCount(): Int = sp.getInt("total_spoken_count", 0)
    fun clearAllLogs() = sp.edit().putString("offline_logs", "[]").apply()

    fun applyProfilePreset(profile: SmartProfile) {
        activeProfile = profile
        when (profile) {
            SmartProfile.NORMAL -> {
                readMode = ReadMode.FULL_MESSAGE; headphoneOnlyMode = false; privacyOnLockScreen = false; quietHoursEnabled = false
            }
            SmartProfile.OFFICE -> {
                readMode = ReadMode.TITLE_ONLY; privacyOnLockScreen = true; headphoneOnlyMode = false
            }
            SmartProfile.RIDING -> {
                readMode = ReadMode.TITLE_ONLY; headphoneOnlyMode = true; shakeToStop = true
            }
            SmartProfile.NIGHT -> {
                quietHoursEnabled = true; privacyOnLockScreen = true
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
        obj.put("speechRate", speechRate.toDouble())
        obj.put("speechPitch", speechPitch.toDouble())
        obj.put("pronunciation", sp.getString("pronunciation_dict", "{}"))
        obj.put("vip", vipKeywordsRaw)
        obj.put("blacklist", blacklistWordsRaw)
        return obj.toString(2)
    }

    fun importConfigJson(raw: String): Boolean = runCatching {
        val obj = JSONObject(raw)
        if (obj.has("globalPart1")) globalPart1 = obj.getString("globalPart1")
        if (obj.has("globalPart2")) globalPart2 = obj.getString("globalPart2")
        if (obj.has("readMode")) readMode = ReadMode.valueOf(obj.getString("readMode"))
        if (obj.has("luxuryTheme")) luxuryTheme = LuxuryTheme.valueOf(obj.getString("luxuryTheme"))
        if (obj.has("chimeStyle")) chimeStyle = ChimeStyle.valueOf(obj.getString("chimeStyle"))
        if (obj.has("speechRate")) speechRate = obj.getDouble("speechRate").toFloat()
        if (obj.has("speechPitch")) speechPitch = obj.getDouble("speechPitch").toFloat()
        if (obj.has("pronunciation")) sp.edit().putString("pronunciation_dict", obj.getString("pronunciation")).apply()
        if (obj.has("vip")) vipKeywordsRaw = obj.getString("vip")
        if (obj.has("blacklist")) blacklistWordsRaw = obj.getString("blacklist")
        true
    }.getOrDefault(false)
}
