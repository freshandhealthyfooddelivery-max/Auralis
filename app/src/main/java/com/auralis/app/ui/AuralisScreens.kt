package com.auralis.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.auralis.app.data.*
import com.auralis.app.engine.AdvancedTextProcessor
import com.auralis.app.engine.ChimeStyle
import com.auralis.app.engine.StudioChimeEngine
import com.auralis.app.service.AuralisListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    prefs: AuralisPrefs,
    palette: AuralisPalette,
    isBn: Boolean,
    onToggleLang: () -> Unit,
    tts: TextToSpeech?
) {
    val context = LocalContext.current
    var masterOn by remember { mutableStateOf(prefs.masterSwitch) }
    var activeProfile by remember { mutableStateOf(prefs.activeProfile) }
    var pauseStatus by remember { mutableStateOf(prefs.pausedUntilMs > System.currentTimeMillis()) }

    val isNotifGranted = isNotificationAccessGranted(context)
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val isBatteryExempt = pm.isIgnoringBatteryOptimizations(context.packageName)

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Toast.makeText(context, tr(isBn, "পারমিশন আপডেট হয়েছে", "Permissions updated"), Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AuralisJewelLogo(palette = palette, sizeDp = 46.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Auralis", color = palette.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Text(tr(isBn, "ফ্ল্যাগশিপ সংস্করণ • নির্মাতা: NAHIM", "Flagship Edition • by NAHIM"), color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                FilledTonalButton(
                    onClick = onToggleLang,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = palette.glassSurface, contentColor = palette.primary),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Rounded.Language, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (isBn) "EN" else "বাং", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        item {
            LuxuryGlassCard(palette = palette) {
                AuralisPowerOrb(
                    isActive = masterOn,
                    palette = palette,
                    onClick = {
                        masterOn = !masterOn
                        prefs.masterSwitch = masterOn
                        prefs.pausedUntilMs = 0L
                        pauseStatus = false
                        if (masterOn && Build.VERSION.SDK_INT >= 37) {
                            runCatching { context.startForegroundService(Intent(context, AuralisListenerService::class.java)) }
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (masterOn) tr(isBn, "অদৃশ্য ২৪/৭ ভয়েস ইঞ্জিন সচল আছে", "Stealth 24/7 Engine Active")
                        else tr(isBn, "ইঞ্জিন স্থগিত (চালু করতে অরবে ট্যাপ করুন)", "Engine Standby (Tap Orb to Start)"),
                        color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr(isBn, "মোট পঠিত: ${prefs.getTotalSpokenCount()} • ১০০% অফলাইন • NAHIM",
                            "Spoken: ${prefs.getTotalSpokenCount()} • 100% Offline • NAHIM"),
                        color = palette.textSecondary, fontSize = 11.sp
                    )
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "স্মার্ট প্রোফাইল মোড", "Smart Profiles"), palette, isBn)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val profiles = listOf(
                    Triple(SmartProfile.NORMAL, tr(isBn, "নরমাল", "Normal"), Icons.Rounded.NotificationsActive),
                    Triple(SmartProfile.OFFICE, tr(isBn, "অফিস", "Office"), Icons.Rounded.Work),
                    Triple(SmartProfile.RIDING, tr(isBn, "রাইডিং", "Riding"), Icons.Rounded.DirectionsCar),
                    Triple(SmartProfile.NIGHT, tr(isBn, "রাত", "Night"), Icons.Rounded.Bedtime)
                )
                profiles.forEach { (prof, label, icon) ->
                    val selected = activeProfile == prof
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (selected) Brush.verticalGradient(listOf(palette.primary.copy(alpha = 0.28f), palette.secondary.copy(alpha = 0.14f)))
                                else Brush.verticalGradient(listOf(palette.glassSurface, palette.glassSurface))
                            )
                            .border(1.dp, if (selected) palette.primary else palette.glassBorder, RoundedCornerShape(18.dp))
                            .clickable {
                                activeProfile = prof
                                prefs.applyProfilePreset(prof)
                            }
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, null, tint = if (selected) palette.primary else palette.textSecondary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(label, color = if (selected) palette.textPrimary else palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            LuxuryGlassCard(palette = palette) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(isBn, "কুইক পজ ও স্টুডিও টেস্ট", "Quick Pause & Studio Test"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("NAHIM", color = palette.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(15 to "15m", 60 to "1h", 240 to "4h").forEach { (mins, txt) ->
                        OutlinedButton(
                            onClick = {
                                prefs.pausedUntilMs = System.currentTimeMillis() + mins * 60_000L
                                pauseStatus = true
                                Toast.makeText(context, tr(isBn, "$txt বিরতি চালু", "Paused $txt"), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(txt, color = palette.textPrimary, fontSize = 12.sp) }
                    }
                    Button(
                        onClick = {
                            prefs.pausedUntilMs = 0L
                            pauseStatus = false
                            StudioChimeEngine.playChime(prefs.chimeStyle, prefs.useAlarmChannelInSilent)
                            tts?.setSpeechRate(prefs.speechRate)
                            tts?.setPitch(prefs.speechPitch)
                            tts?.speak("Auralis by NAHIM is active and crystal clear.", TextToSpeech.QUEUE_FLUSH, null, "test_home")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.bgDeep),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.25f)
                    ) { Text(tr(isBn, "টেস্ট", "Test"), fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
                if (pauseStatus) {
                    Text(tr(isBn, "বিরতিতে আছে — চালু করতে Test চাপুন", "Paused — Tap Test to resume"), color = Color(0xFFFBBF24), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "২৪/৭ স্থায়িত্ব ও হেলথ চেক", "24/7 Stability Check"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                HealthItemRow(
                    title = tr(isBn, "১. নোটিফিকেশন অ্যাক্সেস (বাধ্যতামূলক)", "1. Notification Access (Required)"),
                    ok = isNotifGranted,
                    palette = palette,
                    btnText = if (isNotifGranted) tr(isBn, "সচল", "Active") else tr(isBn, "অন করুন", "Enable"),
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                )
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 8.dp))
                HealthItemRow(
                    title = tr(isBn, "২. ব্যাটারি অপ্টিমাইজেশন বন্ধ (অফ হবে না)", "2. Unrestricted Battery (Never Stop)"),
                    ok = isBatteryExempt,
                    palette = palette,
                    btnText = if (isBatteryExempt) tr(isBn, "সুরক্ষিত", "Safe") else tr(isBn, "অনুমতি", "Allow"),
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
                        }
                    }
                )
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 8.dp))
                HealthItemRow(
                    title = tr(isBn, "৩. কলার নাম ও কল গার্ড পারমিশন", "3. Caller Name & Call Guard"),
                    ok = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
                    palette = palette,
                    btnText = tr(isBn, "দিন", "Grant"),
                    onClick = {
                        val perms = mutableListOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CONTACTS)
                        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        permLauncher.launch(perms.toTypedArray())
                    }
                )
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 8.dp))
                HealthItemRow(
                    title = tr(isBn, "৪. ফোনের মেইন ভয়েস (System TTS)", "4. Phone Main Voice (System TTS)"),
                    ok = true,
                    palette = palette,
                    btnText = tr(isBn, "সেটিংস", "Open"),
                    onClick = {
                        runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                            .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    }
                )
            }
        }
    }
}

@Composable
fun HealthItemRow(title: String, ok: Boolean, palette: AuralisPalette, btnText: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null, tint = if (ok) palette.emerald else Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(btnText, color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
    }
}

@Composable
fun TemplateAndVoiceStudioScreen(prefs: AuralisPrefs, palette: AuralisPalette, isBn: Boolean, tts: TextToSpeech?) {
    var part1 by remember { mutableStateOf(prefs.globalPart1) }
    var part2 by remember { mutableStateOf(prefs.globalPart2) }
    var readMode by remember { mutableStateOf(prefs.readMode) }
    var sampleSender by remember { mutableStateOf("") }
    var sampleBody by remember { mutableStateOf("") }

    var speechRate by remember { mutableFloatStateOf(prefs.speechRate) }
    var speechPitch by remember { mutableFloatStateOf(prefs.speechPitch) }
    var loudness by remember { mutableIntStateOf(prefs.loudnessBoostDb) }
    var mediaBehavior by remember { mutableStateOf(prefs.mediaBehavior) }
    var chimeStyle by remember { mutableStateOf(prefs.chimeStyle) }
    var sysVoice by remember { mutableStateOf(prefs.useSystemDefaultVoice) }
    var autoBilingual by remember { mutableStateOf(prefs.autoBilingualVoice) }
    var alarmChannel by remember { mutableStateOf(prefs.useAlarmChannelInSilent) }

    var dictMap by remember { mutableStateOf(prefs.getPronunciationMap().toMap()) }
    var newKey by remember { mutableStateOf("") }
    var newVal by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimSignatureHeader(tr(isBn, "২-পার্ট লেখা ও টেস্ট স্টুডিও", "2-Part Template Studio"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                Text(tr(isBn, "রিডিং মোড", "Reading Mode"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = readMode == ReadMode.TITLE_ONLY,
                        onClick = { readMode = ReadMode.TITLE_ONLY; prefs.readMode = readMode },
                        label = { Text(tr(isBn, "শুধু প্রেরকের নাম", "Sender Name Only")) }
                    )
                    FilterChip(
                        selected = readMode == ReadMode.FULL_MESSAGE,
                        onClick = { readMode = ReadMode.FULL_MESSAGE; prefs.readMode = readMode },
                        label = { Text(tr(isBn, "সম্পূর্ণ মেসেজ", "Full Message")) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = part1, onValueChange = { part1 = it; prefs.globalPart1 = it },
                    label = { Text(tr(isBn, "১ম অংশ (নামের আগের লেখা)", "Part 1 (Before Sender)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(isBn, "মাঝখানের অংশ: যেখান থেকে মেসেজ আসবে তার নাম অটো বসবে", "Middle: Automatic Sender or Company Name"),
                    color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = part2, onValueChange = { part2 = it; prefs.globalPart2 = it },
                    label = { Text(tr(isBn, "২য় অংশ (নামের পরের লেখা)", "Part 2 (After Sender)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = palette.glassBorder)
                Spacer(Modifier.height(10.dp))
                Text(tr(isBn, "স্যান্ডবক্স প্রিভিউ (নিজের লেখা টেস্ট করুন)", "Live Sandbox Preview"), color = palette.secondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sampleSender, onValueChange = { sampleSender = it },
                        label = { Text(tr(isBn, "প্রেরক", "Sender")) },
                        placeholder = { Text("Auralis") },
                        modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedTextField(
                        value = sampleBody, onValueChange = { sampleBody = it },
                        label = { Text(tr(isBn, "মেসেজ", "Message")) },
                        placeholder = { Text(tr(isBn, "নমুনা লেখা...", "Sample text...")) },
                        modifier = Modifier.weight(1.6f), singleLine = true, shape = RoundedCornerShape(14.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val sTitle = sampleSender.ifBlank { "Auralis" }
                        val sBody = sampleBody.ifBlank { "This is a crystal clear voice notification preview." }
                        val res = AdvancedTextProcessor.process(prefs, "com.test", "Preview", sTitle, sBody, null, false)
                        if (res != null) {
                            StudioChimeEngine.playChime(prefs.chimeStyle, prefs.useAlarmChannelInSilent)
                            tts?.setSpeechRate(prefs.speechRate)
                            tts?.setPitch(prefs.speechPitch)
                            tts?.speak(res.text, TextToSpeech.QUEUE_FLUSH, null, "sandbox")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.bgDeep),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr(isBn, "টেস্ট ভয়েস শুনুন (NAHIM Engine)", "Play Preview (NAHIM Engine)"), fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "স্টুডিও অডিও ও ভয়েস ইঞ্জিন", "Studio Audio & Voice"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                LuxuryToggleRow(tr(isBn, "ফোনের মেইন সিস্টেম ভয়েস ব্যবহার", "Use Phone Main System Voice"), tr(isBn, "মোবাইলে সেট করা মেইন ভয়েসই বাজবে", "Matches your System TTS voice"), sysVoice, palette) {
                    sysVoice = it; prefs.useSystemDefaultVoice = it
                }
                LuxuryToggleRow(tr(isBn, "অটো বাংলা/ইংলিশ ভয়েস সুইচ", "Auto Bangla/English Switch"), tr(isBn, "সিস্টেম ভয়েস অফ থাকলে স্ক্রিপ্ট বুঝে বদলাবে", "Auto locale switch by text"), autoBilingual, palette) {
                    autoBilingual = it; prefs.autoBilingualVoice = it
                }
                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "গতি (Speed): ${"%.1f".format(speechRate)}x", "Speed: ${"%.1f".format(speechRate)}x"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = speechRate, onValueChange = { speechRate = it; prefs.speechRate = it }, valueRange = 0.5f..2.0f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                Text(tr(isBn, "পিচ (Pitch): ${"%.1f".format(speechPitch)}", "Pitch: ${"%.1f".format(speechPitch)}"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = speechPitch, onValueChange = { speechPitch = it; prefs.speechPitch = it }, valueRange = 0.6f..1.6f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                Text(tr(isBn, "ক্ল্যারিটি ও লাউডনেস বুস্ট: ${loudness / 10}%", "Clarity Boost: ${loudness / 10}%"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = loudness.toFloat(), onValueChange = { loudness = it.toInt(); prefs.loudnessBoostDb = loudness }, valueRange = 0f..1000f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "48kHz স্টুডিও টোন (Chime) — ট্যাপ করে শুনুন", "48kHz Studio Chime (Tap to Preview)"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChimeStyle.entries.forEach { style ->
                        FilterChip(
                            selected = chimeStyle == style,
                            onClick = {
                                chimeStyle = style
                                prefs.chimeStyle = style
                                StudioChimeEngine.playChime(style, prefs.useAlarmChannelInSilent)
                            },
                            label = { Text(style.name.replace("_", " "), fontSize = 11.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "গান/ভিডিও চললে আচরণ", "Media Focus Mode"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaBehavior.entries.forEach { mb ->
                        FilterChip(selected = mediaBehavior == mb, onClick = { mediaBehavior = mb; prefs.mediaBehavior = mb }, label = { Text(mb.name, fontSize = 11.sp) })
                    }
                }
                LuxuryToggleRow(tr(isBn, "সাইলেন্ট মোডেও অ্যালার্ম চ্যানেলে শোনাও", "Bypass Silent via Alarm Stream"), tr(isBn, "জরুরি অ্যালার্টের জন্য", "Speaks over silent mode"), alarmChannel, palette) {
                    alarmChannel = it; prefs.useAlarmChannelInSilent = it
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "কাস্টম উচ্চারণ ডিকশনারি", "Pronunciation Dictionary"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = newKey, onValueChange = { newKey = it }, label = { Text(tr(isBn, "সংক্ষিপ্ত", "Short")) }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(12.dp))
                    OutlinedTextField(value = newVal, onValueChange = { newVal = it }, label = { Text(tr(isBn, "উচ্চারণ", "Spoken as")) }, modifier = Modifier.weight(1.3f), singleLine = true, shape = RoundedCornerShape(12.dp))
                    IconButton(onClick = {
                        if (newKey.isNotBlank() && newVal.isNotBlank()) {
                            val updated = dictMap.toMutableMap().apply { put(newKey.trim(), newVal.trim()) }
                            prefs.savePronunciationMap(updated)
                            dictMap = updated
                            newKey = ""; newVal = ""
                        }
                    }) { Icon(Icons.Rounded.Add, null, tint = palette.primary) }
                }
                Spacer(Modifier.height(8.dp))
                dictMap.forEach { (k, v) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$k  →  $v", color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val updated = dictMap.toMutableMap().apply { remove(k) }
                            prefs.savePronunciationMap(updated)
                            dictMap = updated
                        }) { Icon(Icons.Rounded.Delete, null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
fun AppsAndFiltersScreen(prefs: AuralisPrefs, palette: AuralisPalette, isBn: Boolean) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var blockedApps by remember { mutableStateOf(prefs.getBlockedApps()) }
    var editAppPkg by remember { mutableStateOf<Pair<String, String>?>(null) }

    val installedApps = remember {
        val pm = context.packageManager
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName.contains("messaging") || it.packageName.contains("dialer") }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }
    val filtered = installedApps.filter { it.second.contains(search, ignoreCase = true) || it.first.contains(search, ignoreCase = true) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        NahimSignatureHeader(tr(isBn, "অ্যাপ ফিল্টার ও আলাদা টেমপ্লেট", "App Filter & Rules"), palette, isBn)
        OutlinedTextField(
            value = search, onValueChange = { search = it },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = palette.primary) },
            placeholder = { Text(tr(isBn, "অ্যাপ খুঁজুন...", "Search apps...")) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 104.dp)) {
            items(filtered, key = { it.first }) { (pkg, label) ->
                val isAllowed = !blockedApps.contains(pkg)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.glassSurface)
                        .border(1.dp, palette.glassBorder, RoundedCornerShape(18.dp))
                        .clickable { editAppPkg = pkg to label }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(palette.primary.copy(alpha = 0.35f), palette.secondary.copy(alpha = 0.25f))))
                            .border(1.dp, palette.primary.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr(isBn, "কাস্টম লেখা সেট করতে ট্যাপ করুন", "Tap for custom template"), color = palette.textSecondary, fontSize = 10.sp)
                    }
                    Switch(
                        checked = isAllowed,
                        onCheckedChange = { allow ->
                            val next = blockedApps.toMutableSet()
                            if (allow) next.remove(pkg) else next.add(pkg)
                            prefs.setBlockedApps(next)
                            blockedApps = next
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.primary)
                    )
                }
            }
        }
    }

    editAppPkg?.let { (pkg, name) ->
        var p1 by remember { mutableStateOf(prefs.getPart1ForApp(pkg)) }
        var p2 by remember { mutableStateOf(prefs.getPart2ForApp(pkg)) }
        AlertDialog(
            onDismissRequest = { editAppPkg = null },
            containerColor = palette.bgDeep,
            title = { Text("$name • ${AuralisPrefs.CREATOR_NAME}", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = p1, onValueChange = { p1 = it }, label = { Text("Part 1") })
                    OutlinedTextField(value = p2, onValueChange = { p2 = it }, label = { Text("Part 2") })
                }
            },
            confirmButton = { Button(onClick = { prefs.setAppTemplate(pkg, p1, p2); editAppPkg = null }) { Text(tr(isBn, "সেভ", "Save")) } },
            dismissButton = { TextButton(onClick = { editAppPkg = null }) { Text(tr(isBn, "বাতিল", "Cancel")) } }
        )
    }
}

@Composable
fun AllSettingsAndLogsScreen(
    prefs: AuralisPrefs,
    palette: AuralisPalette,
    currentTheme: LuxuryTheme,
    onThemeChange: (LuxuryTheme) -> Unit,
    isBn: Boolean
) {
    val context = LocalContext.current

    var bioLock by remember { mutableStateOf(prefs.biometricLockEnabled) }
    var finParser by remember { mutableStateOf(prefs.smartFinancialParser) }
    var grpSep by remember { mutableStateOf(prefs.groupChatSeparate) }
    var cleanUrls by remember { mutableStateOf(prefs.cleanUrls) }
    var cleanEmoji by remember { mutableStateOf(prefs.cleanEmojis) }
    var hideOtp by remember { mutableStateOf(prefs.hideOtpMessages) }
    var digitMode by remember { mutableStateOf(prefs.digitByDigitNumbers) }
    var abbr by remember { mutableStateOf(prefs.expandAbbreviations) }
    var timestamp by remember { mutableStateOf(prefs.includeTimestamp) }

    var lockPrivacy by remember { mutableStateOf(prefs.privacyOnLockScreen) }
    var muteScreenOn by remember { mutableStateOf(prefs.muteWhenScreenOn) }
    var headphoneOnly by remember { mutableStateOf(prefs.headphoneOnlyMode) }
    var shakeStop by remember { mutableStateOf(prefs.shakeToStop) }
    var respectDnd by remember { mutableStateOf(prefs.respectSystemDnd) }
    var quietHours by remember { mutableStateOf(prefs.quietHoursEnabled) }
    var cooldown by remember { mutableIntStateOf(prefs.perAppCooldownSec) }

    var battAlerts by remember { mutableStateOf(prefs.announceBatteryAlerts) }
    var chargerAlerts by remember { mutableStateOf(prefs.announceChargerState) }
    var callerName by remember { mutableStateOf(prefs.announceCallerName) }
    var netAlerts by remember { mutableStateOf(prefs.announceNetworkChange) }
    var hourlyClock by remember { mutableStateOf(prefs.hourlyTimeChime) }
    var vipWords by remember { mutableStateOf(prefs.vipKeywordsRaw) }
    var blackWords by remember { mutableStateOf(prefs.blacklistWordsRaw) }
    var logs by remember { mutableStateOf(prefs.getOfflineLogs()) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { os -> os.write(prefs.exportConfigJson().toByteArray()) }
            Toast.makeText(context, tr(isBn, "ব্যাকআপ সেভ হয়েছে", "Backup saved"), Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val txt = context.contentResolver.openInputStream(it)?.bufferedReader()?.readText() ?: ""
            val ok = prefs.importConfigJson(txt)
            Toast.makeText(context, if (ok) tr(isBn, "রিস্টোর সম্পন্ন!", "Restored!") else "Error", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimSignatureHeader(tr(isBn, "এলিট সেটিংস কন্ট্রোল", "Elite Control Center"), palette, isBn)
            ExpandableSettingGroup(
                title = tr(isBn, "লাক্সারি থিম ও বায়োমেট্রিক লক", "Luxury Themes & Biometric Lock"),
                subtitle = tr(isBn, "৪টি প্রিমিয়াম থিম ও ফিঙ্গারপ্রিন্ট সুরক্ষা", "4 Aurora Themes & Fingerprint Lock"),
                icon = Icons.Rounded.Palette,
                palette = palette,
                isBn = isBn,
                initiallyExpanded = true
            ) {
                Text(tr(isBn, "অ্যাপ থিম সিলেক্ট করুন", "Select App Theme"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuxuryTheme.entries.forEach { th ->
                        FilterChip(
                            selected = currentTheme == th,
                            onClick = { onThemeChange(th) },
                            label = { Text(th.name.replace("_", " "), fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                LuxuryToggleRow(
                    tr(isBn, "ফিঙ্গারপ্রিন্ট / ফেস লক (Biometric 1.4)", "Fingerprint / Face Lock"),
                    tr(isBn, "অ্যাপ ওপেন করার সময় বায়োমেট্রিক চাইবে", "Secures Auralis settings & logs"),
                    bioLock, palette
                ) { bioLock = it; prefs.biometricLockEnabled = it }
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "স্মার্ট টেক্সট ও ফাইন্যান্সিয়াল পার্সার", "Smart Text & Financial Parser"),
                subtitle = tr(isBn, "বিকাশ/নগদ রিডার, গ্রুপ চ্যাট, OTP লুকানো", "Transaction Reader, Group Chat, OTP Shield"),
                icon = Icons.Rounded.AutoAwesome,
                palette = palette,
                isBn = isBn
            ) {
                LuxuryToggleRow(tr(isBn, "বিকাশ/নগদ/রকেট স্মার্ট রিডার", "bKash/Nagad Smart Reader"), tr(isBn, "সংক্ষেপে টাকা ও ধরন বলবে", "Clean transaction summary"), finParser, palette) { finParser = it; prefs.smartFinancialParser = it }
                LuxuryToggleRow(tr(isBn, "গ্রুপ চ্যাট আলাদা করে পড়া", "Group Chat Parser"), tr(isBn, "গ্রুপ ও প্রেরক আলাদা বলবে", "Separates sender & group"), grpSep, palette) { grpSep = it; prefs.groupChatSeparate = it }
                LuxuryToggleRow(tr(isBn, "লিংক (URL) পরিষ্কার করা", "Clean Web Links"), tr(isBn, "লিংক না পড়ে 'a web link' বলবে", "Replaces URLs cleanly"), cleanUrls, palette) { cleanUrls = it; prefs.cleanUrls = it }
                LuxuryToggleRow(tr(isBn, "ইমোজি ও সিম্বল বাদ দেওয়া", "Strip Emojis & Markdown"), tr(isBn, "শুধু পরিষ্কার কথা পড়বে", "Clean speech only"), cleanEmoji, palette) { cleanEmoji = it; prefs.cleanEmojis = it }
                LuxuryToggleRow(tr(isBn, "OTP ও পিন কোড লুকানো", "Hide OTP / Security Codes"), tr(isBn, "OTP উচ্চস্বরে পড়বে না", "Protects OTP codes"), hideOtp, palette) { hideOtp = it; prefs.hideOtpMessages = it }
                LuxuryToggleRow(tr(isBn, "ডিজিট-বাই-ডিজিট নম্বর", "Digit-by-Digit Numbers"), tr(isBn, "ফোন নম্বর একটি একটি সংখ্যা করে বলবে", "Reads long numbers digit-by-digit"), digitMode, palette) { digitMode = it; prefs.digitByDigitNumbers = it }
                LuxuryToggleRow(tr(isBn, "সংক্ষিপ্ত শব্দ পূর্ণ করা", "Expand Abbreviations"), tr(isBn, "MSG, ASAP পূর্ণ রূপে পড়া", "Expands common abbreviations"), abbr, palette) { abbr = it; prefs.expandAbbreviations = it }
                LuxuryToggleRow(tr(isBn, "সময় বলে দেওয়া (Timestamp)", "Include Time Tag"), tr(isBn, "মেসেজের সাথে সময় যোগ করা", "Prepends current time"), timestamp, palette) { timestamp = it; prefs.includeTimestamp = it }
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "প্রাইভেসি, সেন্সর ও কুলডাউন", "Privacy, Sensors & Cooldown"),
                subtitle = tr(isBn, "Shake-to-Stop, হেডফোন মোড, Quiet Hours", "Shake-to-Stop, Headset, Quiet Hours"),
                icon = Icons.Rounded.Shield,
                palette = palette,
                isBn = isBn
            ) {
                LuxuryToggleRow(tr(isBn, "লক স্ক্রিন প্রাইভেসি শিল্ড", "Lock-Screen Privacy Shield"), tr(isBn, "ফোন লক থাকলে শুধু নাম বলবে", "Hides body when locked"), lockPrivacy, palette) { lockPrivacy = it; prefs.privacyOnLockScreen = it }
                LuxuryToggleRow(tr(isBn, "স্ক্রিন অন থাকলে চুপ থাকবে", "Mute When Screen On"), tr(isBn, "স্ক্রিন চালানো অবস্থায় ডিস্টার্ব করবে না", "Silent while using phone"), muteScreenOn, palette) { muteScreenOn = it; prefs.muteWhenScreenOn = it }
                LuxuryToggleRow(tr(isBn, "শুধু হেডফোন / ব্লুটুথে পড়বে", "Headphone / Bluetooth Only"), tr(isBn, "স্পিকারে না পড়ে শুধু ইয়ারফোনে", "Speaks only on headset/BT"), headphoneOnly, palette) { headphoneOnly = it; prefs.headphoneOnlyMode = it }
                LuxuryToggleRow(tr(isBn, "ঝাঁকালে থেমে যাবে (Shake-to-Stop)", "Shake-to-Stop Sensor"), tr(isBn, "ফোন ঝাঁকালেই কথা থামবে", "Shake to stop speaking"), shakeStop, palette) { shakeStop = it; prefs.shakeToStop = it }
                LuxuryToggleRow(tr(isBn, "সিস্টেম DND মেনে চলা", "Respect System DND"), tr(isBn, "ফোন DND থাকলে চুপ", "Silent during DND"), respectDnd, palette) { respectDnd = it; prefs.respectSystemDnd = it }
                LuxuryToggleRow(tr(isBn, "রাতের নীরব সময় (১১টা–৬টা)", "Quiet Hours (11 PM - 6 AM)"), tr(isBn, "সকালে আনলক করলে সামারি শোনাবে", "Morning summary on unlock"), quietHours, palette) { quietHours = it; prefs.quietHoursEnabled = it }

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "অ্যাপ কুলডাউন: ${cooldown}s", "Per-App Cooldown: ${cooldown}s"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = cooldown.toFloat(), onValueChange = { cooldown = it.toInt(); prefs.perAppCooldownSec = cooldown }, valueRange = 0f..30f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                OutlinedTextField(value = vipWords, onValueChange = { vipWords = it; prefs.vipKeywordsRaw = it }, label = { Text(tr(isBn, "VIP শব্দ (কমা দিয়ে)", "VIP Keywords")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = blackWords, onValueChange = { blackWords = it; prefs.blacklistWordsRaw = it }, label = { Text(tr(isBn, "ব্ল্যাকলিস্ট শব্দ", "Blacklist Words")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "ব্যাটারি, কল, নেটওয়ার্ক ও ঘড়ি", "Battery, Call, Network & Clock"),
                subtitle = tr(isBn, "তাপমাত্রা ও চার্জ সতর্কতা, কলার নাম", "Overheat/Charge Alerts, Caller ID"),
                icon = Icons.Rounded.BatteryChargingFull,
                palette = palette,
                isBn = isBn
            ) {
                LuxuryToggleRow(tr(isBn, "ব্যাটারি লো / ফুল / তাপ সতর্কতা", "Battery Low/Full/Overheat"), tr(isBn, "১৫% লো, ১০০% ফুল ও ৪৩°C+ গরম হলে বলবে", "15% low, 100% full, 43°C+ alert"), battAlerts, palette) { battAlerts = it; prefs.announceBatteryAlerts = it }
                LuxuryToggleRow(tr(isBn, "চার্জার কানেক্ট/ডিসকানেক্ট", "Charger Connect/Disconnect"), tr(isBn, "চার্জার লাগালে ও খুললে বলবে", "Announces power plug state"), chargerAlerts, palette) { chargerAlerts = it; prefs.announceChargerState = it }
                LuxuryToggleRow(tr(isBn, "ইনকামিং কলার নাম ঘোষণা", "Incoming Caller Name"), tr(isBn, "কল এলে কলারের নাম বলে দেবে", "Speaks caller name"), callerName, palette) { callerName = it; prefs.announceCallerName = it }
                LuxuryToggleRow(tr(isBn, "নেটওয়ার্ক পরিবর্তন অ্যালার্ট", "Network Voice Alert"), tr(isBn, "নেট এলে বা গেলে বলবে", "Online/Offline alert"), netAlerts, palette) { netAlerts = it; prefs.announceNetworkChange = it }
                LuxuryToggleRow(tr(isBn, "প্রতি ঘণ্টায় সময় বলা", "Hourly Speaking Clock"), tr(isBn, "প্রতি ১ ঘণ্টা পরপর সময় বলবে", "Speaks time every hour"), hourlyClock, palette) { hourlyClock = it; prefs.hourlyTimeChime = it }
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "ব্যাকআপ ও অফলাইন হিস্ট্রি লগ", "Backup & Offline History"),
                subtitle = tr(isBn, "JSON ব্যাকআপ ও সর্বশেষ ১০০টি রেকর্ড", "JSON Backup & Local Logs"),
                icon = Icons.Rounded.History,
                palette = palette,
                isBn = isBn
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { exportLauncher.launch("Auralis_NAHIM_Backup.json") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(isBn, "রেকর্ড (${logs.size})", "Logs (${logs.size})"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = { prefs.clearAllLogs(); logs = emptyList() }) {
                        Text(tr(isBn, "সব মুছুন", "Wipe All"), color = Color(0xFFEF4444), fontSize = 12.sp)
                    }
                }
                logs.take(10).forEach { entry ->
                    val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(entry.time))
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("${entry.app} • $t", color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(entry.spoken, color = palette.textSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    HorizontalDivider(color = palette.glassBorder)
                }
                Spacer(Modifier.height(10.dp))
                Text("Auralis v2.0.0 • Material 3 Expressive • Crafted by NAHIM", color = palette.textSecondary, fontSize = 11.sp)
            }
        }
    }
}

fun isNotificationAccessGranted(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val cn = ComponentName(context, AuralisListenerService::class.java).flattenToString()
    return flat.split(":").any { TextUtils.equals(it, cn) }
}
