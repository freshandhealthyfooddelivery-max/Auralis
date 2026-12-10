package com.auralis.app.engine

import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.ReadMode
import com.auralis.app.data.SmartProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProcessedSpeech(
    val text: String,
    val isUrgentVip: Boolean,
    val isBanglaDominant: Boolean
)

object AdvancedTextProcessor {

    private val otpRegex = Regex(
        "\\b\\d{4,8}\\b.*(otp|code|pin|passcode|verification|ভেরিফিকেশন|কোড|পিন)|(otp|code|pin|passcode|verification|কোড|পিন).*\\b\\d{4,8}\\b",
        RegexOption.IGNORE_CASE
    )
    private val urlRegex = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val markdownRegex = Regex("[*_~`<>|]+")
    private val emojiRegex = Regex("[\\p{So}\\p{Cn}]")
    private val banglaCharRegex = Regex("[\\u0980-\\u09FF]")
    private val letterRegex = Regex("[A-Za-z\\u0980-\\u09FF]")
    private val amountRegex = Regex("(?:Tk\\.?|BDT|৳)\\s*([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
    private val banglaAmountRegex = Regex("([\\u09E6-\\u09EF,]+(?:\\.[\\u09E6-\\u09EF]{1,2})?)\\s*টাকা")

    fun process(
        prefs: AuralisPrefs,
        packageName: String,
        appName: String,
        rawTitle: String,
        rawBody: String,
        conversationTitle: String?,
        isScreenLocked: Boolean
    ): ProcessedSpeech? {
        val combined = "$rawTitle $rawBody".trim()
        if (combined.isEmpty()) return null

        val isVip = prefs.getVipKeywords().any { combined.contains(it, ignoreCase = true) }

        if (prefs.getBlacklistWords().any { combined.contains(it, ignoreCase = true) }) return null
        if (prefs.hideOtpMessages && otpRegex.containsMatchIn(combined)) return null

        val regexSkip = prefs.customRegexSkip.trim()
        if (regexSkip.isNotEmpty()) {
            val matched = runCatching { Regex(regexSkip, RegexOption.IGNORE_CASE).containsMatchIn(combined) }
                .getOrDefault(false)
            if (matched) return null
        }

        val effectiveMode = when {
            prefs.privacyOnLockScreen && isScreenLocked -> ReadMode.TITLE_ONLY
            prefs.activeProfile == SmartProfile.RIDING -> ReadMode.TITLE_ONLY
            prefs.activeProfile == SmartProfile.STUDY -> ReadMode.SMART_SUMMARY
            else -> prefs.readMode
        }

        var body = rawBody
        if (prefs.smartFinancialParser && isFinancialSender(rawTitle, body)) {
            parseFinancialSummary(rawTitle, body)?.let { body = it }
        }

        if (prefs.cleanUrls) body = body.replace(urlRegex, " a web link ")
        body = body.replace(markdownRegex, " ")
        if (prefs.cleanEmojis) body = body.replace(emojiRegex, "")
        if (prefs.expandAbbreviations) body = expandCommonAbbreviations(body)

        var middleName = rawTitle.ifBlank { appName }
        if (prefs.groupChatSeparate && !conversationTitle.isNullOrBlank() &&
            !conversationTitle.equals(rawTitle, ignoreCase = true)
        ) {
            middleName = "$rawTitle in $conversationTitle"
        }

        // Custom Pronunciation Dictionary (supports ASCII, symbols like ৳, and Bangla Unicode words)
        prefs.getPronunciationMap().forEach { (key, replacement) ->
            val trimmedKey = key.trim()
            if (trimmedKey.isNotEmpty()) {
                val pattern = if (trimmedKey.all { it.isLetterOrDigit() && it.code < 128 }) {
                    Regex("(?<![A-Za-z0-9_])${Regex.escape(trimmedKey)}(?![A-Za-z0-9_])", RegexOption.IGNORE_CASE)
                } else if (trimmedKey.any { !it.isLetterOrDigit() }) {
                    Regex("(?<!\\p{L})${Regex.escape(trimmedKey)}", RegexOption.IGNORE_CASE)
                } else {
                    Regex("(?<![\\p{L}\\p{N}])${Regex.escape(trimmedKey)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                }
                middleName = middleName.replace(pattern, " $replacement ")
                body = body.replace(pattern, " $replacement ")
            }
        }

        if (prefs.digitByDigitNumbers) {
            body = body.replace(Regex("\\b\\d{6,14}\\b")) { it.value.toCharArray().joinToString(" ") }
        }

        middleName = middleName.trim().replace(Regex("\\s+"), " ")
        body = body.trim().replace(Regex("\\s+"), " ")
        if (body.length > prefs.maxSpeechChars) {
            body = body.take(prefs.maxSpeechChars).trimEnd()
        }

        val part1 = prefs.getPart1ForApp(packageName).trim()
        val part2 = prefs.getPart2ForApp(packageName).trim()

        val header = listOf(part1, middleName, part2)
            .filter { it.isNotEmpty() }
            .joinToString(", ")

        var finalSpeech = when (effectiveMode) {
            ReadMode.TITLE_ONLY -> header
            ReadMode.SMART_SUMMARY -> {
                val shortBody = body.substringBefore(".").substringBefore("।").take(100).trim()
                if (shortBody.isNotBlank() && !shortBody.equals(middleName, ignoreCase = true)) {
                    "$header. $shortBody"
                } else {
                    header
                }
            }
            ReadMode.FULL_MESSAGE -> {
                if (body.isNotBlank() && !body.equals(middleName, ignoreCase = true)) {
                    "$header. $body"
                } else {
                    header
                }
            }
        }

        if (prefs.includeTimestamp) {
            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            finalSpeech = "$timeStr. $finalSpeech"
        }

        finalSpeech = finalSpeech.trim().replace(Regex("\\s+"), " ")
        val totalLetters = letterRegex.findAll(finalSpeech).count().coerceAtLeast(1)
        val banglaCount = banglaCharRegex.findAll(finalSpeech).count()

        return ProcessedSpeech(
            text = finalSpeech,
            isUrgentVip = isVip,
            isBanglaDominant = (banglaCount.toFloat() / totalLetters) >= 0.20f
        )
    }

    private fun isFinancialSender(title: String, body: String): Boolean {
        val text = "$title $body".lowercase()
        return listOf(
            "bkash", "nagad", "rocket", "upay", "cellfin",
            "বিকাশ", "নগদ", "রকেট", "উপায়",
            "received tk", "cash in", "cash out", "debited", "credited", "টাকা"
        ).any { text.contains(it) }
    }

    private fun parseFinancialSummary(title: String, body: String): String? {
        val amount = amountRegex.find(body)?.groupValues?.get(1)
            ?: banglaAmountRegex.find(body)?.groupValues?.get(1)
            ?: return null
        val lower = body.lowercase()
        val provider = when {
            title.contains("bkash", true) || lower.contains("bkash") || lower.contains("বিকাশ") -> "bKash"
            title.contains("nagad", true) || lower.contains("nagad") || lower.contains("নগদ") -> "Nagad"
            title.contains("rocket", true) || lower.contains("rocket") || lower.contains("রকেট") -> "Rocket"
            title.contains("upay", true) || lower.contains("upay") || lower.contains("উপায়") -> "Upay"
            else -> title.ifBlank { "Account" }
        }
        return when {
            lower.contains("received") || lower.contains("cash in") || lower.contains("credited") || lower.contains("পেয়েছেন") ->
                "$provider received $amount Taka"
            lower.contains("payment") || lower.contains("paid") || lower.contains("পেমেন্ট") ->
                "$provider payment $amount Taka"
            lower.contains("send money") || lower.contains("cash out") || lower.contains("debited") || lower.contains("পাঠানো") ->
                "$provider sent $amount Taka"
            else -> null
        }
    }

    private fun expandCommonAbbreviations(input: String): String = input
        .replace(Regex("\\bMSG\\b", RegexOption.IGNORE_CASE), "Message")
        .replace(Regex("\\bASAP\\b", RegexOption.IGNORE_CASE), "As soon as possible")
        .replace(Regex("\\bOTW\\b", RegexOption.IGNORE_CASE), "On the way")
        .replace(Regex("\\bPLS\\b", RegexOption.IGNORE_CASE), "Please")
        .replace(Regex("\\bTHX\\b", RegexOption.IGNORE_CASE), "Thanks")
}
