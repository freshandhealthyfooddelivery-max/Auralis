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
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.MediaBehavior
import com.auralis.app.data.ReadMode
import com.auralis.app.data.SmartProfile
import com.auralis.app.engine.AdvancedTextProcessor
import com.auralis.app.service.AuralisListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val BgDark = Color(0xFF070B14)
val CardDark = Color(0xFF101726)
val CardBorder = Color(0xFF1E293B)
val AccentCyan = Color(0xFF38BDF8)
val AccentEmerald = Color(0xFF10B981)
val AccentPurple = Color(0xFFA855F7)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

fun tr(isBn: Boolean, bn: String, en: String) = if (isBn) bn else en

@Composable
fun NahimWatermarkBanner(sectionName: String, isBn: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0F172A), Color(0xFF16243D))))
            .border(1.dp, AccentCyan.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(sectionName, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.VerifiedUser, null, tint = AccentEmerald, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                tr(isBn, "নির্মাতা: NAHIM", "Engine by NAHIM"),
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CardDark)
            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content
    )
}

@Composable
fun NahimToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BgDark,
                checkedTrackColor = AccentCyan,
                uncheckedTrackColor = CardBorder
            )
        )
    }
}

@Composable
fun HomeDashboardScreen(prefs: AuralisPrefs, isBn: Boolean, onToggleLang: () -> Unit, tts: TextToSpeech?) {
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

    val ringColor by animateColorAsState(if (masterOn) AccentCyan else Color(0xFF475569), label = "ring")

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Auralis", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr(isBn, "নির্মাতা ও ডিজাইনার: NAHIM", "Created & Designed by NAHIM"), color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = onToggleLang,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CardDark, contentColor = AccentCyan)
                ) {
                    Icon(Icons.Rounded.Language, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBn) "English" else "বাংলা", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            GlassCard {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .size(126.dp)
                            .clip(CircleShape)
                            .background(Brush.radialGradient(listOf(ringColor.copy(alpha = 0.25f), BgDark)))
                            .border(3.dp, ringColor, CircleShape)
                            .clickable {
                                masterOn = !masterOn
                                prefs.masterSwitch = masterOn
                                prefs.pausedUntilMs = 0L
                                pauseStatus = false
                                if (masterOn && Build.VERSION.SDK_INT >= 37) {
                                    runCatching { context.startForegroundService(Intent(context, AuralisListenerService::class.java)) }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.PowerSettingsNew, null, tint = ringColor, modifier = Modifier.size(44.dp))
                            Text(if (masterOn) "ACTIVE" else "OFF", color = ringColor, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (masterOn) tr(isBn, "অদৃশ্য ২৪/৭ ভয়েস ইঞ্জিন চালু আছে", "Stealth 24/7 Voice Engine Running")
                        else tr(isBn, "সিস্টেম বন্ধ আছে (চালু করতে চাপুন)", "Engine Paused (Tap to Activate)"),
                        color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp
                    )
                    Text(
                        tr(isBn, "মোট পঠিত নোটিফিকেশন: ${prefs.getTotalSpokenCount()} • Auralis by NAHIM",
                            "Total Spoken: ${prefs.getTotalSpokenCount()} • Auralis by NAHIM"),
                        color = TextSecondary, fontSize = 11.sp
                    )
                }
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "স্মার্ট প্রোফাইল মোড", "Smart Profiles"), isBn)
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
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) AccentCyan.copy(alpha = 0.2f) else CardDark)
                            .border(1.dp, if (selected) AccentCyan else CardBorder, RoundedCornerShape(14.dp))
                            .clickable {
                                activeProfile = prof
                                prefs.applyProfilePreset(prof)
                            }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, null, tint = if (selected) AccentCyan else TextSecondary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(label, color = if (selected) TextPrimary else TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            GlassCard {
                Text(tr(isBn, "দ্রুত বিরতি ও টেস্ট (NAHIM Control)", "Quick Pause & Test (NAHIM Control)"), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(15 to "15m", 60 to "1h", 240 to "4h").forEach { (mins, txt) ->
                        OutlinedButton(
                            onClick = {
                                prefs.pausedUntilMs = System.currentTimeMillis() + mins * 60_000L
                                pauseStatus = true
                                Toast.makeText(context, tr(isBn, "$txt বিরতি চালু", "Paused for $txt"), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(txt, color = TextPrimary, fontSize = 12.sp) }
                    }
                    Button(
                        onClick = {
                            prefs.pausedUntilMs = 0L
                            pauseStatus = false
                            tts?.setSpeechRate(prefs.speechRate)
                            tts?.setPitch(prefs.speechPitch)
                            tts?.speak("Auralis by NAHIM is active and crystal clear.", TextToSpeech.QUEUE_FLUSH, null, "test_home")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = BgDark),
                        modifier = Modifier.weight(1.2f)
                    ) { Text(tr(isBn, "টেস্ট", "Test"), fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
                if (pauseStatus) {
                    Text(tr(isBn, "বর্তমানে বিরতিতে আছে — রিসেট করতে Test চাপুন", "Currently Paused"), color = Color(0xFFFBBF24), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "২৪/৭ স্থায়িত্ব ও হেলথ চেক", "24/7 Stability & Health Check"), isBn)
            GlassCard {
                HealthItemRow(
                    title = tr(isBn, "১. নোটিফিকেশন অ্যাক্সেস (বাধ্যতামূলক)", "1. Notification Access (Required)"),
                    ok = isNotifGranted,
                    btnText = if (isNotifGranted) tr(isBn, "চালু", "Active") else tr(isBn, "অন করুন", "Enable"),
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                )
                HorizontalDivider(color = CardBorder, modifier = Modifier.padding(vertical = 8.dp))
                HealthItemRow(
                    title = tr(isBn, "২. ব্যাটারি অপ্টিমাইজেশন বন্ধ (রিস্টার্ট ও স্ক্রিন অফ সুরক্ষা)", "2. Unrestricted Battery (Never Stop)"),
                    ok = isBatteryExempt,
                    btnText = if (isBatteryExempt) tr(isBn, "নিরাপদ", "Protected") else tr(isBn, "সেট করুন", "Allow"),
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
                        }
                    }
                )
                HorizontalDivider(color = CardBorder, modifier = Modifier.padding(vertical = 8.dp))
                HealthItemRow(
                    title = tr(isBn, "৩. কলার নাম ও কল গার্ড পারমিশন", "3. Caller Name & Call Guard"),
                    ok = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
                    btnText = tr(isBn, "দিন", "Grant"),
                    onClick = {
                        val perms = mutableListOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CONTACTS)
                        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        permLauncher.launch(perms.toTypedArray())
                    }
                )
                HorizontalDivider(color = CardBorder, modifier = Modifier.padding(vertical = 8.dp))
                HealthItemRow(
                    title = tr(isBn, "৪. ফোনের মেইন ভয়েস (System TTS) সেটিংস", "4. Phone Main Voice (System TTS)"),
                    ok = true,
                    btnText = tr(isBn, "খুলুন", "Open"),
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
fun HealthItemRow(title: String, ok: Boolean, btnText: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null, tint = if (ok) AccentEmerald else Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(btnText, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
    }
}

@Composable
fun TemplateAndVoiceStudioScreen(prefs: AuralisPrefs, isBn: Boolean, tts: TextToSpeech?) {
    var part1 by remember { mutableStateOf(prefs.globalPart1) }
    var part2 by remember { mutableStateOf(prefs.globalPart2) }
    var readMode by remember { mutableStateOf(prefs.readMode) }
    var sampleSender by remember { mutableStateOf("GP") }
    var sampleBody by remember { mutableStateOf("Your 5GB internet pack is active now") }

    var speechRate by remember { mutableFloatStateOf(prefs.speechRate) }
    var speechPitch by remember { mutableFloatStateOf(prefs.speechPitch) }
    var loudness by remember { mutableIntStateOf(prefs.loudnessBoostDb) }
    var mediaBehavior by remember { mutableStateOf(prefs.mediaBehavior) }
    var sysVoice by remember { mutableStateOf(prefs.useSystemDefaultVoice) }
    var autoBilingual by remember { mutableStateOf(prefs.autoBilingualVoice) }
    var preChime by remember { mutableStateOf(prefs.preSpeechChime) }
    var alarmChannel by remember { mutableStateOf(prefs.useAlarmChannelInSilent) }

    var dictMap by remember { mutableStateOf(prefs.getPronunciationMap().toMap()) }
    var newKey by remember { mutableStateOf("") }
    var newVal by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimWatermarkBanner(tr(isBn, "২-পার্ট লেখা ও স্যান্ডবক্স স্টুডিও", "2-Part Template & Voice Studio"), isBn)
            GlassCard {
                Text(tr(isBn, "রিডিং মোড (শুধু নাম নাকি পুরো মেসেজ)", "Reading Mode"), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = readMode == ReadMode.TITLE_ONLY,
                        onClick = { readMode = ReadMode.TITLE_ONLY; prefs.readMode = readMode },
                        label = { Text(tr(isBn, "শুধু নাম (যেমন GP)", "Name Only (GP)")) }
                    )
                    FilterChip(
                        selected = readMode == ReadMode.FULL_MESSAGE,
                        onClick = { readMode = ReadMode.FULL_MESSAGE; prefs.readMode = readMode },
                        label = { Text(tr(isBn, "সম্পূর্ণ মেসেজ পড়বে", "Read Full Message")) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = part1, onValueChange = { part1 = it; prefs.globalPart1 = it },
                    label = { Text(tr(isBn, "১ম অংশ (আগের লেখা)", "Part 1 (Before Sender Name)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(isBn, "মাঝখানের অংশ: অটোমেটিক কোম্পানি বা প্রেরকের নাম (যেমন: GP)", "Middle: Auto Sender/Company (e.g., GP)"),
                    color = AccentEmerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = part2, onValueChange = { part2 = it; prefs.globalPart2 = it },
                    label = { Text(tr(isBn, "২য় অংশ (পরের লেখা)", "Part 2 (After Sender Name)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = CardBorder)
                Spacer(Modifier.height(10.dp))
                Text(tr(isBn, "লাইভ স্যান্ডবক্স টেস্টার (নিজের লেখা পরীক্ষা করুন)", "Live Sandbox Tester"), color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sampleSender, onValueChange = { sampleSender = it }, label = { Text("Sender") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = sampleBody, onValueChange = { sampleBody = it }, label = { Text("Message") }, modifier = Modifier.weight(2f), singleLine = true)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val res = AdvancedTextProcessor.process(prefs, "com.test", "TestApp", sampleSender, sampleBody, null, false)
                        if (res != null) {
                            tts?.setSpeechRate(prefs.speechRate)
                            tts?.setPitch(prefs.speechPitch)
                            tts?.speak(res.text, TextToSpeech.QUEUE_FLUSH, null, "sandbox")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = BgDark),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr(isBn, "এখনই টেস্ট ভয়েস শুনুন (NAHIM Engine)", "Play Sandbox Preview (NAHIM Engine)"), fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "ভয়েস ও ক্লিয়ারিটি ইঞ্জিন", "Voice & Clarity Studio"), isBn)
            GlassCard {
                NahimToggleRow(tr(isBn, "ফোনের মেইন সিস্টেম ভয়েস ব্যবহার", "Use Phone Main System Voice"), tr(isBn, "মোবাইল সেটিংসে সেট করা মেইন ভয়েসই বাজবে", "Matches your exact System TTS voice"), sysVoice) {
                    sysVoice = it; prefs.useSystemDefaultVoice = it
                }
                NahimToggleRow(tr(isBn, "অটো বাংলা/ইংলিশ ভয়েস সুইচ", "Auto Bangla/English Voice"), tr(isBn, "সিস্টেম ভয়েস অফ থাকলে ভাষার ধরন বুঝে বদলাবে", "Switch locale dynamically by text script"), autoBilingual) {
                    autoBilingual = it; prefs.autoBilingualVoice = it
                }
                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "কথার গতি (Speed): ${"%.1f".format(speechRate)}x", "Speech Rate: ${"%.1f".format(speechRate)}x"), color = TextPrimary, fontSize = 12.sp)
                Slider(value = speechRate, onValueChange = { speechRate = it; prefs.speechRate = it }, valueRange = 0.5f..2.0f)

                Text(tr(isBn, "ভয়েস পিচ (Pitch): ${"%.1f".format(speechPitch)}", "Pitch: ${"%.1f".format(speechPitch)}"), color = TextPrimary, fontSize = 12.sp)
                Slider(value = speechPitch, onValueChange = { speechPitch = it; prefs.speechPitch = it }, valueRange = 0.6f..1.6f)

                Text(tr(isBn, "ক্ল্যারিটি ও লাউডনেস বুস্ট: ${loudness / 10}%", "Clarity & Loudness Boost: ${loudness / 10}%"), color = TextPrimary, fontSize = 12.sp)
                Slider(value = loudness.toFloat(), onValueChange = { loudness = it.toInt(); prefs.loudnessBoostDb = loudness }, valueRange = 0f..1000f)

                Text(tr(isBn, "গান/ভিডিও চললে আচরণ", "Media Behavior"), color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaBehavior.entries.forEach { mb ->
                        FilterChip(selected = mediaBehavior == mb, onClick = { mediaBehavior = mb; prefs.mediaBehavior = mb }, label = { Text(mb.name, fontSize = 11.sp) })
                    }
                }
                NahimToggleRow(tr(isBn, "কথার আগে সফট টোন (Chime)", "Pre-Speech Soft Chime"), tr(isBn, "হালকা সিগন্যাল টোন বাজবে", "Plays subtle chime before speaking"), preChime) {
                    preChime = it; prefs.preSpeechChime = it
                }
                NahimToggleRow(tr(isBn, "সাইলেন্ট মোডেও অ্যালার্ম চ্যানেলে শোনাও", "Bypass Silent via Alarm Channel"), tr(isBn, "জরুরি সময়ে ব্যবহারের জন্য", "Speaks on Alarm stream"), alarmChannel) {
                    alarmChannel = it; prefs.useAlarmChannelInSilent = it
                }
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "কাস্টম উচ্চারণ ডিকশনারি", "Custom Pronunciation Dictionary"), isBn)
            GlassCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = newKey, onValueChange = { newKey = it }, label = { Text("Short (GP)") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = newVal, onValueChange = { newVal = it }, label = { Text("Speak (Grameenphone)") }, modifier = Modifier.weight(1.3f), singleLine = true)
                    IconButton(onClick = {
                        if (newKey.isNotBlank() && newVal.isNotBlank()) {
                            val updated = dictMap.toMutableMap().apply { put(newKey.trim(), newVal.trim()) }
                            prefs.savePronunciationMap(updated)
                            dictMap = updated
                            newKey = ""; newVal = ""
                        }
                    }) { Icon(Icons.Rounded.Add, null, tint = AccentCyan) }
                }
                Spacer(Modifier.height(8.dp))
                dictMap.forEach { (k, v) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$k  →  $v", color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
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
fun AppsAndFiltersScreen(prefs: AuralisPrefs, isBn: Boolean) {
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
        NahimWatermarkBanner(tr(isBn, "অ্যাপ ফিল্টার ও আলাদা টেমপ্লেট", "App Filter & Per-App Rules"), isBn)
        OutlinedTextField(
            value = search, onValueChange = { search = it },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = AccentCyan) },
            placeholder = { Text(tr(isBn, "অ্যাপ খুঁজুন...", "Search apps...")) },
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(filtered, key = { it.first }) { (pkg, label) ->
                val isAllowed = !blockedApps.contains(pkg)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                        .clickable { editAppPkg = pkg to label }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr(isBn, "কাস্টম লেখা সেট করতে ট্যাপ করুন", "Tap for custom template"), color = TextSecondary, fontSize = 10.sp)
                    }
                    Switch(
                        checked = isAllowed,
                        onCheckedChange = { allow ->
                            val next = blockedApps.toMutableSet()
                            if (allow) next.remove(pkg) else next.add(pkg)
                            prefs.setBlockedApps(next)
                            blockedApps = next
                        }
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
            title = { Text("$name (${AuralisPrefs.CREATOR_NAME})") },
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
fun AllSettingsAndLogsScreen(prefs: AuralisPrefs, isBn: Boolean) {
    val context = LocalContext.current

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
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimWatermarkBanner(tr(isBn, "স্মার্ট টেক্সট ও ফাইন্যান্সিয়াল পার্সার", "Smart Text & Financial Parser"), isBn)
            GlassCard {
                NahimToggleRow(tr(isBn, "বিকাশ/নগদ/রকেট স্মার্ট রিডার", "bKash/Nagad Smart Reader"), tr(isBn, "লম্বা SMS সংক্ষেপে শুধু টাকা ও ধরন বলবে", "Summarizes transactions cleanly"), finParser) { finParser = it; prefs.smartFinancialParser = it }
                NahimToggleRow(tr(isBn, "গ্রুপ চ্যাট আলাদা করে পড়া", "Group Chat Parser"), tr(isBn, "গ্রুপের নাম ও প্রেরক আলাদা বলবে", "Separates sender & group name"), grpSep) { grpSep = it; prefs.groupChatSeparate = it }
                NahimToggleRow(tr(isBn, "লিংক (URL) পরিষ্কার করা", "Clean Web Links"), tr(isBn, "http লিংক না পড়ে 'একটি লিংক' বলবে", "Replaces URLs cleanly"), cleanUrls) { cleanUrls = it; prefs.cleanUrls = it }
                NahimToggleRow(tr(isBn, "ইমোজি ও সিম্বল বাদ দেওয়া", "Strip Emojis & Markdown"), tr(isBn, "শুধু পরিষ্কার কথা পড়বে", "Clean speech without symbols"), cleanEmoji) { cleanEmoji = it; prefs.cleanEmojis = it }
                NahimToggleRow(tr(isBn, "OTP ও পিন কোড লুকানো", "Hide OTP / Security Codes"), tr(isBn, "OTP মেসেজ উচ্চস্বরে পড়বে না", "Protects sensitive OTP codes"), hideOtp) { hideOtp = it; prefs.hideOtpMessages = it }
                NahimToggleRow(tr(isBn, "ডিজিট-বাই-ডিজিট নম্বর পড়া", "Digit-by-Digit Numbers"), tr(isBn, "ফোন নম্বর একটি একটি সংখ্যা করে বলবে", "Reads long numbers digit by digit"), digitMode) { digitMode = it; prefs.digitByDigitNumbers = it }
                NahimToggleRow(tr(isBn, "সংক্ষিপ্ত শব্দ পূর্ণ করা", "Expand Abbreviations"), tr(isBn, "MSG, ASAP, OTW পূর্ণ রূপে পড়া", "MSG -> Message, ASAP -> As soon as possible"), abbr) { abbr = it; prefs.expandAbbreviations = it }
                NahimToggleRow(tr(isBn, "সময় বলে দেওয়া (Timestamp)", "Include Time Tag"), tr(isBn, "মেসেজের সাথে সময় যোগ করা", "Prepends current time"), timestamp) { timestamp = it; prefs.includeTimestamp = it }
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "প্রাইভেসি, সেন্সর ও কুলডাউন", "Privacy, Sensors & Cooldown"), isBn)
            GlassCard {
                NahimToggleRow(tr(isBn, "লক স্ক্রিন প্রাইভেসি শিল্ড", "Lock-Screen Privacy Shield"), tr(isBn, "ফোন লক থাকলে শুধু নাম বলবে", "Hides message body when locked"), lockPrivacy) { lockPrivacy = it; prefs.privacyOnLockScreen = it }
                NahimToggleRow(tr(isBn, "স্ক্রিন অন থাকলে চুপ থাকবে", "Mute When Screen On"), tr(isBn, "ফোন ব্যবহারের সময় ডিস্টার্ব করবে না", "Silent while looking at screen"), muteScreenOn) { muteScreenOn = it; prefs.muteWhenScreenOn = it }
                NahimToggleRow(tr(isBn, "শুধু হেডফোন / ব্লুটুথে পড়বে", "Headphone / Bluetooth Only"), tr(isBn, "স্পিকারে না পড়ে শুধু ইয়ারফোনে বলবে", "Speaks only on headset/BT"), headphoneOnly) { headphoneOnly = it; prefs.headphoneOnlyMode = it }
                NahimToggleRow(tr(isBn, "ঝাঁকালে থেমে যাবে (Shake-to-Stop)", "Shake-to-Stop Sensor"), tr(isBn, "কথা বলার সময় ফোন ঝাঁকালে থামবে", "Shake phone to stop speaking"), shakeStop) { shakeStop = it; prefs.shakeToStop = it }
                NahimToggleRow(tr(isBn, "সিস্টেম DND মেনে চলা", "Respect System DND"), tr(isBn, "ফোন ডু নট ডিস্টার্ব থাকলে চুপ", "Silent during Android DND"), respectDnd) { respectDnd = it; prefs.respectSystemDnd = it }
                NahimToggleRow(tr(isBn, "রাতের নীরব সময় (১১টা–৬টা)", "Quiet Hours (11 PM - 6 AM)"), tr(isBn, "রাতে মিসড মেসেজ সকালে শোনাবে", "Delivers morning summary on unlock"), quietHours) { quietHours = it; prefs.quietHoursEnabled = it }

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "একই অ্যাপের বিরতি (Cooldown): ${cooldown}s", "Per-App Cooldown: ${cooldown}s"), color = TextPrimary, fontSize = 12.sp)
                Slider(value = cooldown.toFloat(), onValueChange = { cooldown = it.toInt(); prefs.perAppCooldownSec = cooldown }, valueRange = 0f..30f)

                OutlinedTextField(
                    value = vipWords, onValueChange = { vipWords = it; prefs.vipKeywordsRaw = it },
                    label = { Text(tr(isBn, "VIP শব্দ (কমা দিয়ে, যেমন: Urgent, Ammu)", "VIP Keywords (comma-separated)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = blackWords, onValueChange = { blackWords = it; prefs.blacklistWordsRaw = it },
                    label = { Text(tr(isBn, "ব্ল্যাকলিস্ট শব্দ (থাকলে পড়বে না)", "Blacklist Words (Skip if matched)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "ব্যাটারি, কল, নেটওয়ার্ক ও ঘড়ি", "Battery, Call, Network & Clock"), isBn)
            GlassCard {
                NahimToggleRow(tr(isBn, "ব্যাটারি লো / ফুল / অতিরিক্ত তাপ সতর্কতা", "Battery Low/Full/Overheat Voice"), tr(isBn, "১৫% লো, ১০০% ফুল ও ৪৩°C+ গরম হলে বলবে", "Alerts at 15% low, 100% full & 43°C+"), battAlerts) { battAlerts = it; prefs.announceBatteryAlerts = it }
                NahimToggleRow(tr(isBn, "চার্জার কানেক্ট/ডিসকানেক্ট ভয়েস", "Charger Connect/Disconnect"), tr(isBn, "চার্জার লাগালে ও খুললে বলবে", "Announces power plug state"), chargerAlerts) { chargerAlerts = it; prefs.announceChargerState = it }
                NahimToggleRow(tr(isBn, "ইনকামিং কলার নাম ঘোষণা", "Incoming Caller Announcer"), tr(isBn, "কল এলে কলারের নাম বলে দেবে", "Speaks caller name while ringing"), callerName) { callerName = it; prefs.announceCallerName = it }
                NahimToggleRow(tr(isBn, "ইন্টারনেট/নেটওয়ার্ক পরিবর্তন অ্যালার্ট", "Network State Voice Alert"), tr(isBn, "নেট এলে বা চলে গেলে বলবে", "Announces online/offline state"), netAlerts) { netAlerts = it; prefs.announceNetworkChange = it }
                NahimToggleRow(tr(isBn, "প্রতি ঘণ্টায় সময় বলা (Speaking Clock)", "Hourly Time Chime"), tr(isBn, "প্রতি ১ ঘণ্টা পরপর সময় বলে দেবে", "Speaks time every hour"), hourlyClock) { hourlyClock = it; prefs.hourlyTimeChime = it }
            }
        }

        item {
            NahimWatermarkBanner(tr(isBn, "ব্যাকআপ, প্রাইভেসি ও অফলাইন লগ", "Backup & Offline History"), isBn)
            GlassCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { exportLauncher.launch("Auralis_NAHIM_Backup.json") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export JSON", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import JSON", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(isBn, "অফলাইন হিস্ট্রি লগ (${logs.size})", "Offline Logs (${logs.size})"), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = { prefs.clearAllLogs(); logs = emptyList() }) {
                        Text(tr(isBn, "সব মুছুন (Wipe)", "Wipe All"), color = Color(0xFFEF4444), fontSize = 12.sp)
                    }
                }
                logs.take(12).forEach { entry ->
                    val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(entry.time))
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("${entry.app} • $t", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(entry.spoken, color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    HorizontalDivider(color = CardBorder)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Auralis v1.0.0 • 100% Offline & Private • Crafted with precision by NAHIM",
                    color = TextSecondary, fontSize = 11.sp
                )
            }
        }
    }
}

fun isNotificationAccessGranted(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val cn = ComponentName(context, AuralisListenerService::class.java).flattenToString()
    return flat.split(":").any { TextUtils.equals(it, cn) }
}
