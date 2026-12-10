package com.auralis.app.ui

import android.Manifest
import android.app.AlarmManager
import android.app.admin.DevicePolicyManager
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.data.LuxuryTheme
import com.auralis.app.data.MediaBehavior
import com.auralis.app.data.ReadMode
import com.auralis.app.data.SmartProfile
import com.auralis.app.data.VoiceSchedule
import com.auralis.app.engine.AdvancedTextProcessor
import com.auralis.app.engine.AudioOutputChannel
import com.auralis.app.engine.ChimeStyle
import com.auralis.app.engine.EqPreset
import com.auralis.app.engine.MasterAudioPipeline
import com.auralis.app.engine.StudioChimeEngine
import com.auralis.app.receiver.AuralisDeviceAdminReceiver
import com.auralis.app.security.AntiTheftManager
import com.auralis.app.service.AuralisListenerService
import com.auralis.app.service.HealthWatchdogWorker
import com.auralis.app.service.ImmortalKeepAliveService
import com.auralis.app.widget.AuralisWidgetProvider
import java.text.SimpleDateFormat
import java.util.Calendar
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
    var immortalOn by remember { mutableStateOf(prefs.immortalAnchorEnabled) }
    var activeProfile by remember { mutableStateOf(prefs.activeProfile) }
    var pauseStatus by remember { mutableStateOf(prefs.pausedUntilMs > System.currentTimeMillis()) }
    var activeSchedule by remember { mutableStateOf(prefs.getActiveScheduleNow()) }

    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    var isNotifGranted by remember { mutableStateOf(isNotificationAccessGranted(context)) }
    var isBatteryExempt by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(context.packageName)) }
    var isExactAlarmOk by remember {
        mutableStateOf(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true)
    }
    var isPhoneGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)
    }
    var diagMsg by remember { mutableStateOf(prefs.lastDiagnosticMsg) }
    var spokenCount by remember { mutableIntStateOf(prefs.getTotalSpokenCount()) }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isNotifGranted = isNotificationAccessGranted(context)
                isBatteryExempt = pm.isIgnoringBatteryOptimizations(context.packageName)
                isExactAlarmOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
                isPhoneGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                diagMsg = prefs.lastDiagnosticMsg
                spokenCount = prefs.getTotalSpokenCount()
                activeSchedule = prefs.getActiveScheduleNow()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        isPhoneGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        Toast.makeText(context, tr(isBn, "পারমিশন আপডেট হয়েছে", "Permissions updated"), Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AuralisJewelLogo(palette = palette, sizeDp = 46.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Auralis", color = palette.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Text(tr(isBn, "এপেক্স ফাইনাল v4.1 • নির্মাতা: NAHIM", "Apex Final v4.1 • by NAHIM"), color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
                    isActive = masterOn && isNotifGranted,
                    palette = palette,
                    isVoiceScheduledOff = masterOn && isNotifGranted && activeSchedule != null,
                    onClick = {
                        masterOn = !masterOn
                        prefs.masterSwitch = masterOn
                        prefs.pausedUntilMs = 0L
                        pauseStatus = false
                        if (masterOn) {
                            ImmortalKeepAliveService.start(context)
                            ImmortalKeepAliveService.ensureListenerBound(context)
                            HealthWatchdogWorker.schedule(context)
                        } else {
                            MasterAudioPipeline.stopAll(tts)
                            context.stopService(Intent(context, ImmortalKeepAliveService::class.java))
                        }
                        AuralisWidgetProvider.refreshAll(context)
                    }
                )
                Spacer(Modifier.height(10.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    if (!isNotifGranted) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x33EF4444))
                                .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(12.dp))
                                .clickable { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.Warning, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr(isBn, "Notification Access বন্ধ! চালু করতে এখানে চাপুন", "Notification Access OFF! Tap here to enable"),
                                color = Color(0xFFFEE2E2), fontWeight = FontWeight.Bold, fontSize = 12.sp
                            )
                        }
                    } else if (masterOn && activeSchedule != null) {
                        val sched = activeSchedule!!
                        val endStr = AuralisPrefs.formatTime12h(sched.endHour, sched.endMinute)
                        Text(
                            tr(
                                isBn,
                                "অ্যাপ ২৪/৭ রানিং • শিডিউল অনুযায়ী ভয়েস বন্ধ (${sched.label})",
                                "Running 24/7 • Voice Scheduled Off (${sched.label})"
                            ),
                            color = Color(0xFFFBBF24),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tr(isBn, "$endStr পর্যন্ত ভয়েস নীরব থাকবে, লগ ও প্রোটেকশন চালু আছে", "Voice muted until $endStr • Logs & Shield active"),
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    } else {
                        Text(
                            if (masterOn) tr(isBn, "অমর ২৪/৭ ভয়েস ইঞ্জিন সচল", "24/7 Immortal Voice Engine Active")
                            else tr(isBn, "ইঞ্জিন বন্ধ (চালু করতে অরবে চাপুন)", "Engine Standby (Tap Orb to Start)"),
                            color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(diagMsg, color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    val boostText = if (prefs.preAmpBoostDb > 0) " +${prefs.preAmpBoostDb}dB" else ""
                    Text(
                        tr(
                            isBn,
                            "ভলিউম: ${prefs.independentVolumePct}%$boostText • পঠিত: $spokenCount • NAHIM",
                            "Vol: ${prefs.independentVolumePct}%$boostText • Spoken: $spokenCount • NAHIM"
                        ),
                        color = palette.textSecondary, fontSize = 11.sp
                    )
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "৬টি স্মার্ট প্রোফাইল", "6 Smart Profiles"), palette, isBn)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val profiles = listOf(
                    Triple(SmartProfile.NORMAL, tr(isBn, "নরমাল", "Normal"), Icons.Rounded.NotificationsActive),
                    Triple(SmartProfile.OFFICE, tr(isBn, "অফিস", "Office"), Icons.Rounded.Work),
                    Triple(SmartProfile.RIDING, tr(isBn, "রাইডিং", "Riding"), Icons.Rounded.TwoWheeler),
                    Triple(SmartProfile.DRIVING, tr(isBn, "ড্রাইভিং", "Driving"), Icons.Rounded.DirectionsCar),
                    Triple(SmartProfile.STUDY, tr(isBn, "পড়া/নামাজ", "Study"), Icons.Rounded.MenuBook),
                    Triple(SmartProfile.NIGHT, tr(isBn, "রাত", "Night"), Icons.Rounded.Bedtime)
                )
                profiles.forEach { (prof, label, icon) ->
                    val selected = activeProfile == prof
                    Column(
                        modifier = Modifier
                            .width(74.dp)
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
                        Text(label, color = if (selected) palette.textPrimary else palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        item {
            LuxuryGlassCard(palette = palette) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(isBn, "কুইক পজ ও ফোন-ভলিউম টেস্ট", "Quick Pause & Audio Test"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                        ) { Text(txt, color = palette.textPrimary, fontSize = 12.sp) }
                    }
                    Button(
                        onClick = {
                            prefs.pausedUntilMs = 0L
                            pauseStatus = false
                            StudioChimeEngine.playChime(prefs.chimeStyle, prefs)
                            tts?.setSpeechRate(prefs.speechRate)
                            tts?.setPitch(prefs.speechPitch)
                            Toast.makeText(context, tr(isBn, "সাউন্ড টেস্ট চালু হচ্ছে...", "Playing Sound Test..."), Toast.LENGTH_SHORT).show()
                            MasterAudioPipeline.speak(
                                context = context,
                                tts = tts,
                                text = "Auralis Final Edition by NAHIM. Voice follows your exact phone volume.",
                                prefs = prefs
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.bgDeep),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1.3f)
                    ) { Text(tr(isBn, "সাউন্ড টেস্ট", "Test"), fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
                if (pauseStatus) {
                    Text(tr(isBn, "বিরতিতে আছে — চালু করতে Test চাপুন", "Paused — Tap Test to resume"), color = Color(0xFFFBBF24), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "রিসেন্ট ও রিস্টার্ট প্রোটেকশন", "24/7 Anti-Kill Stability Setup"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                LuxuryToggleRow(
                    tr(isBn, "Immortal Anchor মোড (রিসেন্ট ক্লিয়ারেও চলবে)", "Immortal Anchor (Survives Recents Clear)"),
                    tr(isBn, "প্রক্রিয়াটি সবসময় উচ্চ অগ্রাধিকার দিয়ে ধরে রাখবে", "Locks process priority 24/7"),
                    immortalOn, palette
                ) {
                    immortalOn = it
                    prefs.immortalAnchorEnabled = it
                    if (it && masterOn) ImmortalKeepAliveService.start(context)
                }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "১. নোটিফিকেশন অ্যাক্সেস (বাধ্যতামূলক)", "1. Notification Access (Required)"),
                    isNotifGranted, palette,
                    if (isNotifGranted) tr(isBn, "সচল", "Active") else tr(isBn, "অন করুন", "Enable")
                ) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "২. ব্যাটারি সেভার: No Restrictions করুন", "2. Unrestricted Battery (Never Stop)"),
                    isBatteryExempt, palette,
                    if (isBatteryExempt) tr(isBn, "সুরক্ষিত", "Safe") else tr(isBn, "অনুমতি", "Allow")
                ) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
                }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "৩. Autostart অন করুন (Xiaomi/Oppo/Vivo)", "3. Enable Autostart (OEM Killer Bypass)"),
                    true, palette, tr(isBn, "সেটিংস", "Open")
                ) { openOemAutostartSettings(context) }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "৪. এক্স্যাক্ট অ্যালার্ম (24/7 হার্টবিট)", "4. Exact Alarm (24/7 Self-Heal)"),
                    isExactAlarmOk, palette,
                    if (isExactAlarmOk) tr(isBn, "সচল", "Active") else tr(isBn, "অন করুন", "Allow")
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "৫. উপরের স্ট্যাটাস আইকন লুকান (সাইলেন্ট)", "5. Hide Guard Icon (Zero Clutter)"),
                    true, palette, tr(isBn, "হাইড", "Hide")
                ) { openImmortalChannelSettings(context) }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "৬. কলার নাম ও কল পারমিশন", "6. Caller ID & Phone State"),
                    isPhoneGranted,
                    palette, tr(isBn, if (isPhoneGranted) "সচল" else "দিন", if (isPhoneGranted) "Active" else "Grant")
                ) {
                    val perms = mutableListOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CONTACTS)
                    if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                    permLauncher.launch(perms.toTypedArray())
                }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                HealthItemRow(
                    tr(isBn, "৭. ফোনের মেইন ভয়েস (System TTS)", "7. Phone Main Voice (System TTS)"),
                    true, palette, tr(isBn, "খুলুন", "Open")
                ) {
                    runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                        .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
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
fun SecurityVaultScreen(prefs: AuralisPrefs, palette: AuralisPalette, isBn: Boolean) {
    val context = LocalContext.current
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val adminCn = ComponentName(context, AuralisDeviceAdminReceiver::class.java)

    var trustedPhone by remember { mutableStateOf(prefs.trustedPhoneNumber) }
    var secretCode by remember { mutableStateOf(prefs.antiTheftSecretCode) }
    var smsTrigger by remember { mutableStateOf(prefs.antiTheftSmsEnabled) }
    var wrongPinTrap by remember { mutableStateOf(prefs.antiTheftWrongPinEnabled) }
    var chargerGuard by remember { mutableStateOf(prefs.antiTheftChargerGuardArmed) }
    var motionGuard by remember { mutableStateOf(prefs.antiTheftMotionGuardArmed) }
    var flashStrobe by remember { mutableStateOf(prefs.antiTheftFlashStrobe) }
    var sendSms by remember { mutableStateOf(prefs.antiTheftSendSms) }
    var autoCall by remember { mutableStateOf(prefs.antiTheftAutoCall) }
    var sirenActive by remember { mutableStateOf(AntiTheftManager.isSirenActive()) }
    var isAdminActive by remember { mutableStateOf(dpm.isAdminActive(adminCn)) }

    val secPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Toast.makeText(context, tr(isBn, "নিরাপত্তা পারমিশন আপডেট হয়েছে", "Security permissions updated"), Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimSignatureHeader(tr(isBn, "অ্যান্টি-থেফট নিরাপত্তা ভল্ট", "Anti-Theft Security Vault"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (sirenActive) {
                                AntiTheftManager.stopSiren(context)
                                sirenActive = false
                            } else {
                                AntiTheftManager.startSiren(context, flashStrobe)
                                sirenActive = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (sirenActive) Color(0xFFEF4444) else palette.primary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (sirenActive) Icons.Rounded.NotificationsOff else Icons.Rounded.Security, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (sirenActive) tr(isBn, "সাইরেন থামান", "Stop Siren") else tr(isBn, "টেস্ট সাইরেন", "Test Siren"), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            secPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.SEND_SMS,
                                    Manifest.permission.RECEIVE_SMS,
                                    Manifest.permission.CALL_PHONE
                                )
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = palette.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(isBn, "পারমিশন দিন", "Permissions"), color = palette.textPrimary, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = trustedPhone,
                    onValueChange = { trustedPhone = it; prefs.trustedPhoneNumber = it },
                    label = { Text(tr(isBn, "বিশ্বস্ত জরুরি নম্বর (যেখানে SMS ও কল যাবে)", "Trusted Emergency Number")) },
                    leadingIcon = { Icon(Icons.Rounded.Phone, null, tint = palette.primary) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = secretCode,
                    onValueChange = { secretCode = it; prefs.antiTheftSecretCode = it },
                    label = { Text(tr(isBn, "গোপন SMS কোড (বন্ধ করতে কোড_STOP)", "Secret SMS Code (Add _STOP to silence)")) },
                    leadingIcon = { Icon(Icons.Rounded.Sms, null, tint = palette.primary) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)
                )
            }
        }

        item {
            LuxuryGlassCard(palette = palette) {
                Text(tr(isBn, "চুরি ধরার অটো-ট্রিগার", "Theft Triggers"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                LuxuryToggleRow(tr(isBn, "গোপন SMS কমান্ড ট্রিগার", "Secret SMS Remote Trigger"), tr(isBn, "যেকোনো ফোন থেকে গোপন কোড পাঠালেই অ্যালার্ম", "Triggers siren, GPS SMS & call via SMS"), smsTrigger, palette) {
                    smsTrigger = it; prefs.antiTheftSmsEnabled = it
                }
                LuxuryToggleRow(tr(isBn, "৩ বার ভুল পিন দিলে অ্যালার্ম (Device Admin)", "3x Wrong PIN Intruder Trap"), tr(isBn, "ভুল পাসওয়ার্ড দিলেই অ্যালার্ম + আনইনস্টল লক", "Triggers on failed unlock + uninstall guard"), wrongPinTrap, palette) {
                    wrongPinTrap = it; prefs.antiTheftWrongPinEnabled = it
                    if (it && !isAdminActive) {
                        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminCn)
                            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Enables Auralis Wrong-PIN Intruder Alert & Uninstall Protection by NAHIM")
                        }
                        context.startActivity(intent)
                    }
                    isAdminActive = dpm.isAdminActive(adminCn)
                }
                LuxuryToggleRow(tr(isBn, "চার্জার খোলা অ্যালার্ম (Public Guard)", "Charger-Snatch Alarm"), tr(isBn, "চার্জ থেকে কেউ ফোন খুললেই সাইরেন + কল", "Triggers if unplugged while armed"), chargerGuard, palette) {
                    chargerGuard = it; prefs.antiTheftChargerGuardArmed = it
                }
                LuxuryToggleRow(tr(isBn, "পকেট / মোশন গার্ড (নড়লেই অ্যালার্ম)", "Pocket / Motion Snatch Guard"), tr(isBn, "অন রেখে পকেটে বা টেবিলে রাখলে নড়লেই সাইরেন", "Triggers on sudden movement"), motionGuard, palette) {
                    motionGuard = it; prefs.antiTheftMotionGuardArmed = it
                }
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                Text(tr(isBn, "অ্যাকশন ও রেসপন্স", "Response Actions"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                LuxuryToggleRow(tr(isBn, "ফ্ল্যাশলাইট স্ট্রব (SOS আলো)", "Flashlight SOS Strobe"), tr(isBn, "সাইরেনের সাথে ক্যামেরা ফ্ল্যাশ জ্বলবে-নিভবে", "Flashes torch rapidly"), flashStrobe, palette) {
                    flashStrobe = it; prefs.antiTheftFlashStrobe = it
                }
                LuxuryToggleRow(tr(isBn, "লোকেশনসহ জরুরি SMS পাঠানো", "Send Google Maps Location SMS"), tr(isBn, "অফলাইন GPS লোকেশন লিংক SMS করবে", "Sends GPS Maps link via SMS"), sendSms, palette) {
                    sendSms = it; prefs.antiTheftSendSms = it
                }
                LuxuryToggleRow(tr(isBn, "বিশ্বস্ত নম্বরে অটো কল দেওয়া", "Auto Emergency Call"), tr(isBn, "অ্যালার্ম বাজার সাথে সাথে কল দেবে", "Calls trusted number automatically"), autoCall, palette) {
                    autoCall = it; prefs.antiTheftAutoCall = it
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(
                        isBn,
                        "নোট: ফোনের Location চালু থাকলে তাৎক্ষণিক সঠিক GPS লিংক যাবে (রুট ছাড়া অ্যান্ড্রয়েড বন্ধ থাকা GPS জোর করে অন করতে পারে না)।",
                        "Note: Sends live GPS Maps link when Location is ON (non-rooted Android cannot force GPS ON remotely)."
                    ),
                    color = palette.textSecondary, fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun TemplateAndVoiceStudioScreen(prefs: AuralisPrefs, palette: AuralisPalette, isBn: Boolean, tts: TextToSpeech?) {
    val context = LocalContext.current
    var part1 by remember { mutableStateOf(prefs.globalPart1) }
    var part2 by remember { mutableStateOf(prefs.globalPart2) }
    var readMode by remember { mutableStateOf(prefs.readMode) }
    var sampleSender by remember { mutableStateOf("") }
    var sampleBody by remember { mutableStateOf("") }

    var indVolume by remember { mutableIntStateOf(prefs.independentVolumePct) }
    var preAmpDb by remember { mutableIntStateOf(prefs.preAmpBoostDb) }
    var clarityPct by remember { mutableIntStateOf(prefs.vocalClarityPct) }
    var eqPreset by remember { mutableStateOf(prefs.eqPreset) }
    var outChannel by remember { mutableStateOf(prefs.audioOutputChannel) }
    var overrideHwVol by remember { mutableStateOf(prefs.overrideHardwareVolume) }
    var natPauses by remember { mutableStateOf(prefs.naturalPunctuationPauses) }

    var speechRate by remember { mutableFloatStateOf(prefs.speechRate) }
    var speechPitch by remember { mutableFloatStateOf(prefs.speechPitch) }
    var adaptiveSpeed by remember { mutableStateOf(prefs.adaptiveSpeedLongText) }
    var mediaBehavior by remember { mutableStateOf(prefs.mediaBehavior) }
    var chimeStyle by remember { mutableStateOf(prefs.chimeStyle) }
    var sysVoice by remember { mutableStateOf(prefs.useSystemDefaultVoice) }
    var autoBilingual by remember { mutableStateOf(prefs.autoBilingualVoice) }
    var alarmChannel by remember { mutableStateOf(prefs.useAlarmChannelInSilent) }
    var repeatCount by remember { mutableIntStateOf(prefs.repeatUrgentCount) }

    var dictMap by remember { mutableStateOf(prefs.getPronunciationMap().toMap()) }
    var newKey by remember { mutableStateOf("") }
    var newVal by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimSignatureHeader(tr(isBn, "ফোন ভলিউম সিঙ্ক ও 300% ম্যানুয়াল প্রি-অ্যাম্প", "Phone Volume & 300% Manual Pre-Amp"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr(isBn, "ভলিউম লেভেল: $indVolume%", "Voice Gain: $indVolume%"),
                        color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = {
                        indVolume = 100; prefs.independentVolumePct = 100
                        preAmpDb = 0; prefs.preAmpBoostDb = 0
                        clarityPct = 0; prefs.vocalClarityPct = 0
                        eqPreset = EqPreset.FLAT_PURE; prefs.eqPreset = EqPreset.FLAT_PURE
                        overrideHwVol = false; prefs.overrideHardwareVolume = false
                        Toast.makeText(context, tr(isBn, "ফোনের স্বাভাবিক ভলিউমে রিসেট হয়েছে", "Reset to exact phone volume"), Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Rounded.RestartAlt, null, tint = palette.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(isBn, "ফোন ডিফল্ট (100%)", "Phone Default"), color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    tr(
                        isBn,
                        "১০০% + ০ dB তে ঠিক আপনার ফোনের ভলিউমের মতো বাজবে। নিজে যতটুকু বাড়াবেন ঠিক ততটুকুই বাড়বে (অটো-লাউড হবে না)।",
                        "At 100% + 0 dB it matches your exact phone volume. Only boosts by the exact amount you set."
                    ),
                    color = palette.textSecondary, fontSize = 11.sp
                )
                Slider(
                    value = indVolume.toFloat(),
                    onValueChange = { indVolume = it.toInt(); prefs.independentVolumePct = indVolume },
                    valueRange = 10f..300f,
                    colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                )

                Text(
                    tr(isBn, "ম্যানুয়াল প্রি-অ্যাম্প বুস্ট (Pre-Amp): +$preAmpDb dB", "Manual Pre-Amp Boost: +$preAmpDb dB"),
                    color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = preAmpDb.toFloat(),
                    onValueChange = { preAmpDb = it.toInt(); prefs.preAmpBoostDb = preAmpDb },
                    valueRange = 0f..18f,
                    colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                )

                Text(
                    tr(isBn, "ভোকাল ক্ল্যারিটি ফিল্টার: $clarityPct%", "Vocal Clarity Filter: $clarityPct%"),
                    color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = clarityPct.toFloat(),
                    onValueChange = { clarityPct = it.toInt(); prefs.vocalClarityPct = clarityPct },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                )

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "সাউন্ড প্রোফাইল (FLAT PURE = ফোন আসল ভয়েস)", "Sound EQ Preset"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EqPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = eqPreset == preset,
                            onClick = { eqPreset = preset; prefs.eqPreset = preset },
                            label = { Text(preset.name.replace("_", " "), fontSize = 11.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(tr(isBn, "ফোনের কোন ভলিউম স্লাইডার ব্যবহার করবে", "Phone Volume Stream"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioOutputChannel.entries.forEach { ch ->
                        FilterChip(
                            selected = outChannel == ch,
                            onClick = { outChannel = ch; prefs.audioOutputChannel = ch },
                            label = { Text(ch.name, fontSize = 11.sp) }
                        )
                    }
                }

                LuxuryToggleRow(
                    tr(isBn, "ফোনের ভলিউম কম থাকলে কথা বলার সময় সাময়িক বাড়ানো (ঐচ্ছিক)", "Temporarily Raise Hardware Stream (Optional)"),
                    tr(isBn, "বন্ধ রাখলে শুধু আপনার ফোনের আসল ভলিউমেই কথা বলবে", "Keep OFF to strictly follow your phone's volume buttons"),
                    overrideHwVol, palette
                ) { overrideHwVol = it; prefs.overrideHardwareVolume = it }

                LuxuryToggleRow(
                    tr(isBn, "স্বাভাবিক বিরতি ও কণ্ঠস্বর (Natural Pauses)", "Natural Punctuation Pauses"),
                    tr(isBn, "দাঁড়ি/কমার পর একটু থেমে স্পষ্টভাবে পড়বে", "Adds clean breathing pauses between sentences"),
                    natPauses, palette
                ) { natPauses = it; prefs.naturalPunctuationPauses = it }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "২-পার্ট লেখা ও টেস্ট স্টুডিও", "2-Part Template Studio"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                Text(tr(isBn, "রিডিং মোড", "Reading Mode"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = readMode == ReadMode.TITLE_ONLY, onClick = { readMode = ReadMode.TITLE_ONLY; prefs.readMode = readMode }, label = { Text(tr(isBn, "শুধু প্রেরকের নাম", "Sender Name Only")) })
                    FilterChip(selected = readMode == ReadMode.SMART_SUMMARY, onClick = { readMode = ReadMode.SMART_SUMMARY; prefs.readMode = readMode }, label = { Text(tr(isBn, "স্মার্ট সামারি", "Smart Summary")) })
                    FilterChip(selected = readMode == ReadMode.FULL_MESSAGE, onClick = { readMode = ReadMode.FULL_MESSAGE; prefs.readMode = readMode }, label = { Text(tr(isBn, "সম্পূর্ণ মেসেজ", "Full Message")) })
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = part1, onValueChange = { part1 = it; prefs.globalPart1 = it },
                    label = { Text(tr(isBn, "১ম অংশ (নামের আগের লেখা)", "Part 1 (Before Sender)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "মাঝখানের অংশ: যেখান থেকে মেসেজ আসবে তার নাম অটো বসবে", "Middle: Automatic Sender or Company Name"), color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = part2, onValueChange = { part2 = it; prefs.globalPart2 = it },
                    label = { Text(tr(isBn, "২য় অংশ (নামের পরের লেখা)", "Part 2 (After Sender)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = palette.glassBorder)
                Spacer(Modifier.height(10.dp))
                Text(tr(isBn, "স্যান্ডবক্স প্রিভিউ (নিজের লেখা ও ভলিউম টেস্ট)", "Live Voice Sandbox Preview"), color = palette.secondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sampleSender, onValueChange = { sampleSender = it }, label = { Text(tr(isBn, "প্রেরক", "Sender")) }, placeholder = { Text("Auralis") }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp))
                    OutlinedTextField(value = sampleBody, onValueChange = { sampleBody = it }, label = { Text(tr(isBn, "মেসেজ", "Message")) }, placeholder = { Text(tr(isBn, "নমুনা লেখা...", "Sample text...")) }, modifier = Modifier.weight(1.6f), singleLine = true, shape = RoundedCornerShape(14.dp))
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val sTitle = sampleSender.ifBlank { "Auralis" }
                        val sBody = sampleBody.ifBlank { "This is a crystal clear voice preview at your selected volume." }
                        val res = AdvancedTextProcessor.process(prefs, "com.test", "Preview", sTitle, sBody, null, false)
                        if (res != null) {
                            StudioChimeEngine.playChime(prefs.chimeStyle, prefs)
                            tts?.setSpeechRate(prefs.speechRate)
                            tts?.setPitch(prefs.speechPitch)
                            Toast.makeText(context, tr(isBn, "প্রিভিউ চালু হচ্ছে...", "Playing Preview..."), Toast.LENGTH_SHORT).show()
                            MasterAudioPipeline.speak(context = context, tts = tts, text = res.text, prefs = prefs)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.bgDeep),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr(isBn, "প্রিভিউ শুনুন (NAHIM Engine)", "Play Preview (NAHIM Engine)"), fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            NahimSignatureHeader(tr(isBn, "ভয়েস স্পিড, পিচ ও টোন", "Voice Speed, Pitch & Chime"), palette, isBn)
            LuxuryGlassCard(palette = palette) {
                LuxuryToggleRow(tr(isBn, "ফোনের মেইন সিস্টেম ভয়েস ব্যবহার", "Use Phone Main System Voice"), tr(isBn, "মোবাইলে সেট করা মেইন ভয়েসই বাজবে", "Matches your System TTS voice"), sysVoice, palette) {
                    sysVoice = it; prefs.useSystemDefaultVoice = it
                }
                LuxuryToggleRow(tr(isBn, "অটো বাংলা/ইংলিশ ভয়েস সুইচ", "Auto Bangla/English Switch"), tr(isBn, "বাংলা লেখা পেলে অটো বাংলা ভয়েস ব্যবহার করবে", "Auto locale switch for Bangla & English"), autoBilingual, palette) {
                    autoBilingual = it; prefs.autoBilingualVoice = it
                }
                LuxuryToggleRow(tr(isBn, "বড় মেসেজে স্মার্ট গতি", "Adaptive Speed for Long Texts"), tr(isBn, "লম্বা মেসেজ হলে সামান্য দ্রুত পড়বে", "Slightly faster on long messages"), adaptiveSpeed, palette) {
                    adaptiveSpeed = it; prefs.adaptiveSpeedLongText = it
                }
                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "গতি (Speed): ${"%.1f".format(speechRate)}x", "Speed: ${"%.1f".format(speechRate)}x"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = speechRate, onValueChange = { speechRate = it; prefs.speechRate = it }, valueRange = 0.5f..2.0f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                Text(tr(isBn, "পিচ (Pitch): ${"%.1f".format(speechPitch)}", "Pitch: ${"%.1f".format(speechPitch)}"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = speechPitch, onValueChange = { speechPitch = it; prefs.speechPitch = it }, valueRange = 0.6f..1.6f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                Text(tr(isBn, "VIP মেসেজ রিপিট সংখ্যা: ${repeatCount}x", "Urgent VIP Repeat: ${repeatCount}x"), color = palette.textPrimary, fontSize = 12.sp)
                Slider(value = repeatCount.toFloat(), onValueChange = { repeatCount = it.toInt(); prefs.repeatUrgentCount = repeatCount }, valueRange = 1f..3f, colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary))

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "48kHz স্টুডিও টোন (Chime)", "48kHz Studio Chime"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChimeStyle.entries.forEach { style ->
                        FilterChip(
                            selected = chimeStyle == style,
                            onClick = {
                                chimeStyle = style; prefs.chimeStyle = style
                                StudioChimeEngine.playChime(style, prefs)
                            },
                            label = { Text(style.name.replace("_", " "), fontSize = 11.sp) }
                        )
                    }
                }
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
                            dictMap = updated; newKey = ""; newVal = ""
                        }
                    }) { Icon(Icons.Rounded.Add, null, tint = palette.primary) }
                }
                Spacer(Modifier.height(8.dp))
                dictMap.forEach { (k, v) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$k  →  $v", color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val updated = dictMap.toMutableMap().apply { remove(k) }
                            prefs.savePronunciationMap(updated); dictMap = updated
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
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 108.dp)) {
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
                            prefs.setBlockedApps(next); blockedApps = next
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

    var schedulesEnabled by remember { mutableStateOf(prefs.voiceSchedulesEnabled) }
    var missedAfterSchedule by remember { mutableStateOf(prefs.announceMissedAfterSchedule) }
    var schedules by remember { mutableStateOf(prefs.getVoiceSchedules()) }
    var editingSchedule by remember { mutableStateOf<VoiceSchedule?>(null) }
    var isNewScheduleDialog by remember { mutableStateOf(false) }

    var bioLock by remember { mutableStateOf(prefs.biometricLockEnabled) }
    var finParser by remember { mutableStateOf(prefs.smartFinancialParser) }
    var grpSep by remember { mutableStateOf(prefs.groupChatSeparate) }
    var burstSum by remember { mutableStateOf(prefs.burstSummarizerEnabled) }
    var cleanUrls by remember { mutableStateOf(prefs.cleanUrls) }
    var cleanEmoji by remember { mutableStateOf(prefs.cleanEmojis) }
    var hideOtp by remember { mutableStateOf(prefs.hideOtpMessages) }
    var digitMode by remember { mutableStateOf(prefs.digitByDigitNumbers) }
    var abbr by remember { mutableStateOf(prefs.expandAbbreviations) }
    var timestamp by remember { mutableStateOf(prefs.includeTimestamp) }
    var regexSkip by remember { mutableStateOf(prefs.customRegexSkip) }

    var lockPrivacy by remember { mutableStateOf(prefs.privacyOnLockScreen) }
    var muteScreenOn by remember { mutableStateOf(prefs.muteWhenScreenOn) }
    var headphoneOnly by remember { mutableStateOf(prefs.headphoneOnlyMode) }
    var chargingOnly by remember { mutableStateOf(prefs.speakingOnlyWhenCharging) }
    var shakeStop by remember { mutableStateOf(prefs.shakeToStop) }
    var faceDown by remember { mutableStateOf(prefs.faceDownMute) }
    var respectDnd by remember { mutableStateOf(prefs.respectSystemDnd) }
    var quietHours by remember { mutableStateOf(prefs.quietHoursEnabled) }
    var cooldown by remember { mutableIntStateOf(prefs.perAppCooldownSec) }

    var battAlerts by remember { mutableStateOf(prefs.announceBatteryAlerts) }
    var chargerAlerts by remember { mutableStateOf(prefs.announceChargerState) }
    var callerName by remember { mutableStateOf(prefs.announceCallerName) }
    var missedCall by remember { mutableStateOf(prefs.announceMissedCall) }
    var netAlerts by remember { mutableStateOf(prefs.announceNetworkChange) }
    var ringerAlerts by remember { mutableStateOf(prefs.announceRingerChange) }
    var hourlyClock by remember { mutableStateOf(prefs.hourlyTimeChime) }
    var dailyBrief by remember { mutableStateOf(prefs.dailyBriefingEnabled) }
    var vipWords by remember { mutableStateOf(prefs.vipKeywordsRaw) }
    var blackWords by remember { mutableStateOf(prefs.blacklistWordsRaw) }
    var logSearch by remember { mutableStateOf("") }
    var logs by remember { mutableStateOf(prefs.getOfflineLogs()) }
    val topStats = remember(logs) { prefs.getTopAppStats() }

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
            schedules = prefs.getVoiceSchedules()
            schedulesEnabled = prefs.voiceSchedulesEnabled
            Toast.makeText(context, if (ok) tr(isBn, "রিস্টোর সম্পন্ন!", "Restored!") else "Error", Toast.LENGTH_SHORT).show()
        }
    }

    fun persistSchedules(next: List<VoiceSchedule>) {
        schedules = next
        prefs.saveVoiceSchedules(next)
        ImmortalKeepAliveService.refreshNotification(context)
        AuralisWidgetProvider.refreshAll(context)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NahimSignatureHeader(tr(isBn, "এলিট সেটিংস ও ২৪/৭ শিডিউল (v4.1)", "Elite Center & 24/7 Voice Schedule"), palette, isBn)

            ExpandableSettingGroup(
                title = tr(isBn, "২৪/৭ রানিং + কাস্টম ভয়েস শিডিউল", "24/7 Running + Voice Schedule"),
                subtitle = tr(isBn, "অ্যাপ চালু থাকবে, শুধু শিডিউলে ভয়েস বন্ধ থাকবে", "App stays alive 24/7, only voice mutes on schedule"),
                icon = Icons.Rounded.Schedule,
                palette = palette,
                isBn = isBn,
                initiallyExpanded = true
            ) {
                LuxuryToggleRow(
                    tr(isBn, "ভয়েস শিডিউল ইঞ্জিন চালু", "Enable Voice Schedules"),
                    tr(isBn, "নির্ধারিত সময়ে শুধু ভয়েস বন্ধ থাকবে, অ্যাপ চলবে", "App runs 24/7 & logs alerts while voice rests"),
                    schedulesEnabled, palette
                ) {
                    schedulesEnabled = it
                    prefs.voiceSchedulesEnabled = it
                    ImmortalKeepAliveService.refreshNotification(context)
                    AuralisWidgetProvider.refreshAll(context)
                }
                LuxuryToggleRow(
                    tr(isBn, "শিডিউল শেষে মিসড সামারি বলো", "Announce Missed Summary After Schedule"),
                    tr(isBn, "সময় শেষ হলে কয়টি নোটিফিকেশন এসেছিল বলবে", "Speaks missed count when silent schedule ends"),
                    missedAfterSchedule, palette
                ) {
                    missedAfterSchedule = it
                    prefs.announceMissedAfterSchedule = it
                }

                Spacer(Modifier.height(6.dp))
                Text(tr(isBn, "দ্রুত যোগ করুন (Quick Presets):", "Quick Add Presets:"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            isNewScheduleDialog = true
                            editingSchedule = VoiceSchedule(
                                label = tr(isBn, "কাস্টম শিডিউল", "Custom Mute"),
                                startHour = 13, startMinute = 0,
                                endHour = 14, endMinute = 0
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = palette.primary.copy(alpha = 0.2f), contentColor = palette.primary)
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(isBn, "নতুন শিডিউল", "New Schedule"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            persistSchedules(
                                schedules + VoiceSchedule(
                                    label = tr(isBn, "অফিস / ক্লাস", "Office / Class"),
                                    startHour = 9, startMinute = 0,
                                    endHour = 17, endMinute = 0,
                                    days = setOf(Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY)
                                )
                            )
                        },
                        shape = RoundedCornerShape(50)
                    ) { Text(tr(isBn, "+ অফিস (9–5)", "+ Office 9-5"), fontSize = 11.sp, color = palette.textPrimary) }

                    OutlinedButton(
                        onClick = {
                            persistSchedules(
                                schedules + VoiceSchedule(
                                    label = tr(isBn, "রাতের ঘুম", "Night Sleep"),
                                    startHour = 23, startMinute = 0,
                                    endHour = 6, endMinute = 30
                                )
                            )
                        },
                        shape = RoundedCornerShape(50)
                    ) { Text(tr(isBn, "+ ঘুম (11PM–6:30AM)", "+ Sleep 11PM-6:30AM"), fontSize = 11.sp, color = palette.textPrimary) }
                }

                Spacer(Modifier.height(10.dp))
                if (schedules.isEmpty()) {
                    Text(
                        tr(isBn, "এখনো কোনো শিডিউল যোগ করা হয়নি। উপরে 'নতুন শিডিউল' চাপুন।", "No schedules added yet. Tap 'New Schedule' above."),
                        color = palette.textSecondary, fontSize = 12.sp
                    )
                } else {
                    schedules.forEach { sched ->
                        val activeNow = schedulesEnabled && sched.enabled && prefs.isTimeInSchedule(sched)
                        val timeRange = "${AuralisPrefs.formatTime12h(sched.startHour, sched.startMinute)} → ${AuralisPrefs.formatTime12h(sched.endHour, sched.endMinute)}"
                        val daySummary = formatDaysSummary(sched.days, isBn)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (activeNow) Color(0x26F59E0B) else palette.bgDeep.copy(alpha = 0.55f))
                                .border(
                                    1.dp,
                                    if (activeNow) Color(0xFFF59E0B) else palette.glassBorder,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    isNewScheduleDialog = false
                                    editingSchedule = sched
                                }
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(sched.label, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        if (activeNow) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                tr(isBn, "চলছে", "ACTIVE"),
                                                color = Color(0xFFFBBF24),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                        if (sched.allowVipBreakthrough) {
                                            Spacer(Modifier.width(6.dp))
                                            Text("VIP", color = palette.emerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Text(timeRange, color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(daySummary, color = palette.textSecondary, fontSize = 11.sp)
                                }
                                IconButton(onClick = {
                                    isNewScheduleDialog = false
                                    editingSchedule = sched
                                }) {
                                    Icon(Icons.Rounded.Edit, null, tint = palette.primary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = {
                                    persistSchedules(schedules.filterNot { it.id == sched.id })
                                }) {
                                    Icon(Icons.Rounded.Delete, null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                }
                                Switch(
                                    checked = sched.enabled,
                                    onCheckedChange = { on ->
                                        persistSchedules(schedules.map { if (it.id == sched.id) it.copy(enabled = on) else it })
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.primary)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "৬টি লাক্সারি থিম ও বায়োমেট্রিক লক", "6 Luxury Themes & Biometric Lock"),
                subtitle = tr(isBn, "লাইভ অরোরা থিম ও ফিঙ্গারপ্রিন্ট সুরক্ষা", "Aurora Themes & Fingerprint Lock"),
                icon = Icons.Rounded.Palette, palette = palette, isBn = isBn
            ) {
                Text(tr(isBn, "থিম সিলেক্ট করুন", "Select Theme"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LuxuryTheme.entries.forEach { th ->
                        FilterChip(selected = currentTheme == th, onClick = { onThemeChange(th) }, label = { Text(th.name.replace("_", " "), fontSize = 11.sp) })
                    }
                }
                LuxuryToggleRow(tr(isBn, "ফিঙ্গারপ্রিন্ট / ফেস লক (Biometric 1.4)", "Fingerprint / Face Lock"), tr(isBn, "অ্যাপ ওপেন করার সময় ভেরিফাই চাইবে", "Locks Auralis behind biometrics"), bioLock, palette) {
                    bioLock = it; prefs.biometricLockEnabled = it
                }
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "স্মার্ট টেক্সট ও ফাইন্যান্সিয়াল পার্সার", "Smart Text & Financial Parser"),
                subtitle = tr(isBn, "বিকাশ/নগদ, বার্স্ট সামারি, Regex ও OTP শিল্ড", "Transactions, Burst Summary, Regex, OTP"),
                icon = Icons.Rounded.AutoAwesome, palette = palette, isBn = isBn
            ) {
                LuxuryToggleRow(tr(isBn, "বিকাশ/নগদ/রকেট স্মার্ট রিডার", "bKash/Nagad Smart Reader"), tr(isBn, "সংক্ষেপে শুধু টাকা ও ধরন বলবে", "Clean transaction summary"), finParser, palette) { finParser = it; prefs.smartFinancialParser = it }
                LuxuryToggleRow(tr(isBn, "গ্রুপ চ্যাট আলাদা করে পড়া", "Group Chat Parser"), tr(isBn, "গ্রুপ ও প্রেরক আলাদা বলবে", "Separates sender & group"), grpSep, palette) { grpSep = it; prefs.groupChatSeparate = it }
                LuxuryToggleRow(tr(isBn, "বার্স্ট মেসেজ সামারাইজার", "Burst Message Summarizer"), tr(isBn, "পরপর ৪+ মেসেজ এলে সংক্ষেপে বলবে", "Summarizes rapid spam bursts"), burstSum, palette) { burstSum = it; prefs.burstSummarizerEnabled = it }
                LuxuryToggleRow(tr(isBn, "লিংক (URL) পরিষ্কার করা", "Clean Web Links"), tr(isBn, "লিংক না পড়ে 'a web link' বলবে", "Replaces URLs cleanly"), cleanUrls, palette) { cleanUrls = it; prefs.cleanUrls = it }
                LuxuryToggleRow(tr(isBn, "ইমোজি ও সিম্বল বাদ দেওয়া", "Strip Emojis & Markdown"), tr(isBn, "শুধু পরিষ্কার কথা পড়বে", "Clean speech only"), cleanEmoji, palette) { cleanEmoji = it; prefs.cleanEmojis = it }
                LuxuryToggleRow(tr(isBn, "OTP ও পিন কোড লুকানো", "Hide OTP / Security Codes"), tr(isBn, "OTP উচ্চস্বরে পড়বে না", "Protects OTP codes"), hideOtp, palette) { hideOtp = it; prefs.hideOtpMessages = it }
                LuxuryToggleRow(tr(isBn, "ডিজিট-বাই-ডিজিট নম্বর", "Digit-by-Digit Numbers"), tr(isBn, "ফোন নম্বর একটি একটি সংখ্যা করে বলবে", "Reads long numbers digit-by-digit"), digitMode, palette) { digitMode = it; prefs.digitByDigitNumbers = it }
                LuxuryToggleRow(tr(isBn, "সংক্ষিপ্ত শব্দ পূর্ণ করা", "Expand Abbreviations"), tr(isBn, "MSG, ASAP পূর্ণ রূপে পড়া", "Expands common abbreviations"), abbr, palette) { abbr = it; prefs.expandAbbreviations = it }
                LuxuryToggleRow(tr(isBn, "সময় বলে দেওয়া (Timestamp)", "Include Time Tag"), tr(isBn, "মেসেজের সাথে সময় যোগ করা", "Prepends current time"), timestamp, palette) { timestamp = it; prefs.includeTimestamp = it }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = regexSkip, onValueChange = { regexSkip = it; prefs.customRegexSkip = it }, label = { Text(tr(isBn, "Regex Skip ফিল্টার (প্রো)", "Custom Regex Skip Pattern")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "প্রাইভেসি, সেন্সর ও কুলডাউন", "Privacy, Sensors & Cooldown"),
                subtitle = tr(isBn, "Shake-to-Stop, ফেস-ডাউন, হেডফোন ও DND", "Shake, Face-Down, Headset, DND"),
                icon = Icons.Rounded.Shield, palette = palette, isBn = isBn
            ) {
                LuxuryToggleRow(tr(isBn, "লক স্ক্রিন প্রাইভেসি শিল্ড", "Lock-Screen Privacy Shield"), tr(isBn, "ফোন লক থাকলে শুধু নাম বলবে", "Hides body when locked"), lockPrivacy, palette) { lockPrivacy = it; prefs.privacyOnLockScreen = it }
                LuxuryToggleRow(tr(isBn, "স্ক্রিন অন থাকলে চুপ থাকবে", "Mute When Screen On"), tr(isBn, "স্ক্রিন চালানো অবস্থায় ডিস্টার্ব করবে না", "Silent while using phone"), muteScreenOn, palette) { muteScreenOn = it; prefs.muteWhenScreenOn = it }
                LuxuryToggleRow(tr(isBn, "শুধু হেডফোন / ব্লুটুথে পড়বে", "Headphone / Bluetooth Only"), tr(isBn, "স্পিকারে না পড়ে শুধু ইয়ারফোনে", "Speaks only on headset/BT"), headphoneOnly, palette) { headphoneOnly = it; prefs.headphoneOnlyMode = it }
                LuxuryToggleRow(tr(isBn, "শুধু চার্জিং অবস্থায় পড়া (Desk Mode)", "Speak Only When Charging"), tr(isBn, "চার্জারে লাগানো থাকলেই শুধু কথা বলবে", "Desk speaker mode"), chargingOnly, palette) { chargingOnly = it; prefs.speakingOnlyWhenCharging = it }
                LuxuryToggleRow(tr(isBn, "ঝাঁকালে থেমে যাবে (Shake-to-Stop)", "Shake-to-Stop Sensor"), tr(isBn, "ফোন ঝাঁকালেই কথা থামবে", "Shake to stop speaking"), shakeStop, palette) { shakeStop = it; prefs.shakeToStop = it }
                LuxuryToggleRow(tr(isBn, "ফোন উল্টো রাখলে চুপ (Face-Down Mute)", "Face-Down Table Mute"), tr(isBn, "টেবিলে উল্টো করে রাখলেই চুপ", "Silences when placed face-down"), faceDown, palette) { faceDown = it; prefs.faceDownMute = it }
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
                title = tr(isBn, "ব্যাটারি, কল, নেটওয়ার্ক ও মর্নিং ব্রিফিং", "Battery, Call, Network & Briefing"),
                subtitle = tr(isBn, "সকালের ব্রিফিং, ওভারহিট, মিসড কল ও ঘড়ি", "Morning Briefing, Temp, Missed Call, Clock"),
                icon = Icons.Rounded.BatteryChargingFull, palette = palette, isBn = isBn
            ) {
                LuxuryToggleRow(tr(isBn, "সকালের ডেইলি ব্রিফিং (Morning Briefing)", "Morning Daily Briefing"), tr(isBn, "সকালে প্রথম আনলকে সময়, ব্যাটারি ও মিসড মেসেজ বলবে", "Speaks time, battery & missed alerts on first morning unlock"), dailyBrief, palette) { dailyBrief = it; prefs.dailyBriefingEnabled = it }
                LuxuryToggleRow(tr(isBn, "ব্যাটারি লো / ফুল / তাপ সতর্কতা", "Battery Low/Full/Overheat/Cold"), tr(isBn, "১৫% লো, ১০০% ফুল ও ৪৩°C+ গরম হলে বলবে", "Smart thermal & charge alerts"), battAlerts, palette) { battAlerts = it; prefs.announceBatteryAlerts = it }
                LuxuryToggleRow(tr(isBn, "চার্জার কানেক্ট/ডিসকানেক্ট", "Charger Connect/Disconnect"), tr(isBn, "চার্জার লাগালে ও খুললে বলবে", "Announces power plug state"), chargerAlerts, palette) { chargerAlerts = it; prefs.announceChargerState = it }
                LuxuryToggleRow(tr(isBn, "ইনকামিং কলার নাম ঘোষণা", "Incoming Caller Name"), tr(isBn, "কল এলে কলারের নাম বলে দেবে", "Speaks caller name"), callerName, palette) { callerName = it; prefs.announceCallerName = it }
                LuxuryToggleRow(tr(isBn, "মিসড কল রিমাইন্ডার", "Missed Call Voice Alert"), tr(isBn, "কল মিস হলে ভয়েসে জানিয়ে দেবে", "Announces missed caller"), missedCall, palette) { missedCall = it; prefs.announceMissedCall = it }
                LuxuryToggleRow(tr(isBn, "নেটওয়ার্ক পরিবর্তন অ্যালার্ট", "Network Voice Alert"), tr(isBn, "নেট এলে বা গেলে বলবে", "Online/Offline alert"), netAlerts, palette) { netAlerts = it; prefs.announceNetworkChange = it }
                LuxuryToggleRow(tr(isBn, "রিংগার মোড পরিবর্তন অ্যালার্ট", "Ringer Mode Change Alert"), tr(isBn, "ভাইব্রেট/নরমাল হলে বলবে", "Speaks ringer mode switch"), ringerAlerts, palette) { ringerAlerts = it; prefs.announceRingerChange = it }
                LuxuryToggleRow(tr(isBn, "প্রতি ঘণ্টায় সময় বলা", "Hourly Speaking Clock"), tr(isBn, "প্রতি ১ ঘণ্টা পরপর সময় বলবে", "Speaks time every hour"), hourlyClock, palette) { hourlyClock = it; prefs.hourlyTimeChime = it }
            }
        }

        item {
            ExpandableSettingGroup(
                title = tr(isBn, "অফলাইন অ্যানালিটিক্স, ব্যাকআপ ও লগ", "Analytics, Backup & History"),
                subtitle = tr(isBn, "Wavy চার্ট, JSON ব্যাকআপ ও সার্চ", "Wavy Chart, Backup & Search"),
                icon = Icons.Rounded.History, palette = palette, isBn = isBn
            ) {
                if (topStats.isNotEmpty()) {
                    Text(tr(isBn, "শীর্ষ নোটিফিকেশন অ্যাপসমূহ (অফলাইন চার্ট)", "Top Apps Offline Chart"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    val maxC = topStats.maxOf { it.second }
                    topStats.forEach { (app, cnt) -> AnalyticsProgressBar(app, cnt, maxC, palette) }
                    HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(vertical = 8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { exportLauncher.launch("Auralis_NAHIM_Backup.json") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Export", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Import", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = logSearch, onValueChange = { logSearch = it },
                    label = { Text(tr(isBn, "লগের ভেতর খুঁজুন...", "Search logs...")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(isBn, "রেকর্ড (${logs.size})", "Logs (${logs.size})"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = { prefs.clearAllLogs(); logs = emptyList() }) {
                        Text(tr(isBn, "সব মুছুন", "Wipe All"), color = Color(0xFFEF4444), fontSize = 12.sp)
                    }
                }
                logs.filter { logSearch.isBlank() || it.spoken.contains(logSearch, true) || it.app.contains(logSearch, true) }
                    .take(15).forEach { entry ->
                        val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(entry.time))
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text("${entry.app} • $t", color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(entry.spoken, color = palette.textSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        HorizontalDivider(color = palette.glassBorder)
                    }
                Spacer(Modifier.height(10.dp))
                Text("Auralis v4.1.0 APEX • Phone Volume Sync & 24/7 Voice Scheduler • Crafted by NAHIM", color = palette.textSecondary, fontSize = 11.sp)
            }
        }
    }

    editingSchedule?.let { target ->
        VoiceScheduleEditorDialog(
            initial = target,
            palette = palette,
            isBn = isBn,
            onDismiss = { editingSchedule = null },
            onSave = { saved ->
                val next = if (isNewScheduleDialog) {
                    schedules + saved
                } else {
                    schedules.map { if (it.id == saved.id) saved else it }
                }
                persistSchedules(next)
                editingSchedule = null
            }
        )
    }
}

@Composable
private fun VoiceScheduleEditorDialog(
    initial: VoiceSchedule,
    palette: AuralisPalette,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSave: (VoiceSchedule) -> Unit
) {
    var label by remember { mutableStateOf(initial.label) }
    var startHr by remember { mutableIntStateOf(initial.startHour) }
    var startMin by remember { mutableIntStateOf(initial.startMinute) }
    var endHr by remember { mutableIntStateOf(initial.endHour) }
    var endMin by remember { mutableIntStateOf(initial.endMinute) }
    var selectedDays by remember { mutableStateOf(initial.days) }
    var allowVip by remember { mutableStateOf(initial.allowVipBreakthrough) }

    val weekDays = listOf(
        Calendar.SATURDAY to tr(isBn, "শনি", "Sat"),
        Calendar.SUNDAY to tr(isBn, "রবি", "Sun"),
        Calendar.MONDAY to tr(isBn, "সোম", "Mon"),
        Calendar.TUESDAY to tr(isBn, "মঙ্গল", "Tue"),
        Calendar.WEDNESDAY to tr(isBn, "বুধ", "Wed"),
        Calendar.THURSDAY to tr(isBn, "বৃহ", "Thu"),
        Calendar.FRIDAY to tr(isBn, "শুক্র", "Fri")
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.bgDeep,
        title = {
            Text(tr(isBn, "ভয়েস শিডিউল সেটআপ", "Voice Schedule Setup"), color = palette.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(tr(isBn, "শিডিউলের নাম (যেমন: অফিস, নামাজ)", "Schedule Label")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                TimeStepperRow(
                    title = tr(isBn, "ভয়েস বন্ধ শুরু:", "Mute Starts:"),
                    hour = startHr,
                    minute = startMin,
                    palette = palette,
                    onChange = { h, m -> startHr = h; startMin = m }
                )

                TimeStepperRow(
                    title = tr(isBn, "আবার চালু হবে:", "Voice Resumes:"),
                    hour = endHr,
                    minute = endMin,
                    palette = palette,
                    onChange = { h, m -> endHr = h; endMin = m }
                )

                Text(tr(isBn, "দিন নির্বাচন (খালি রাখলে প্রতিদিন):", "Repeat Days (Empty = Every Day):"), color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedDays.isEmpty(),
                        onClick = { selectedDays = emptySet() },
                        label = { Text(tr(isBn, "প্রতিদিন", "Every Day"), fontSize = 11.sp) }
                    )
                    weekDays.forEach { (dayConst, dayName) ->
                        val picked = selectedDays.contains(dayConst)
                        FilterChip(
                            selected = picked,
                            onClick = {
                                selectedDays = if (picked) selectedDays - dayConst else selectedDays + dayConst
                            },
                            label = { Text(dayName, fontSize = 11.sp) }
                        )
                    }
                }

                LuxuryToggleRow(
                    tr(isBn, "জরুরি VIP শব্দ শুনতে দাও", "Allow VIP Breakthrough"),
                    tr(isBn, "শিডিউল চলাকালেও VIP শব্দ এলে বলবে", "VIP keywords still speak during schedule"),
                    allowVip, palette
                ) { allowVip = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            label = label.trim().ifBlank { "Scheduled Mute" },
                            startHour = startHr,
                            startMinute = startMin,
                            endHour = endHr,
                            endMinute = endMin,
                            days = selectedDays,
                            allowVipBreakthrough = allowVip
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.bgDeep)
            ) {
                Text(tr(isBn, "সেভ করুন", "Save"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(isBn, "বাতিল", "Cancel"), color = palette.textSecondary)
            }
        }
    )
}

@Composable
private fun TimeStepperRow(
    title: String,
    hour: Int,
    minute: Int,
    palette: AuralisPalette,
    onChange: (Int, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.glassSurface)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = palette.textSecondary, fontSize = 12.sp)
            Text(AuralisPrefs.formatTime12h(hour, minute), color = palette.primary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onChange((hour + 23) % 24, minute) },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)
            ) { Text("-1h", fontSize = 11.sp, color = palette.textPrimary) }
            OutlinedButton(
                onClick = { onChange((hour + 1) % 24, minute) },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)
            ) { Text("+1h", fontSize = 11.sp, color = palette.textPrimary) }
            OutlinedButton(
                onClick = {
                    val prevM = (minute - 15 + 60) % 60
                    onChange(hour, prevM)
                },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)
            ) { Text("-15m", fontSize = 11.sp, color = palette.textPrimary) }
            OutlinedButton(
                onClick = {
                    val nextM = (minute + 15) % 60
                    onChange(hour, nextM)
                },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)
            ) { Text("+15m", fontSize = 11.sp, color = palette.textPrimary) }
        }
    }
}

private fun formatDaysSummary(days: Set<Int>, isBn: Boolean): String {
    if (days.isEmpty() || days.size == 7) return tr(isBn, "প্রতিদিন", "Every day")
    val names = mapOf(
        Calendar.SATURDAY to tr(isBn, "শনি", "Sat"),
        Calendar.SUNDAY to tr(isBn, "রবি", "Sun"),
        Calendar.MONDAY to tr(isBn, "সোম", "Mon"),
        Calendar.TUESDAY to tr(isBn, "মঙ্গল", "Tue"),
        Calendar.WEDNESDAY to tr(isBn, "বুধ", "Wed"),
        Calendar.THURSDAY to tr(isBn, "বৃহ", "Thu"),
        Calendar.FRIDAY to tr(isBn, "শুক্র", "Fri")
    )
    return listOf(
        Calendar.SATURDAY, Calendar.SUNDAY, Calendar.MONDAY,
        Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY
    ).filter { days.contains(it) }.mapNotNull { names[it] }.joinToString(", ")
}

fun isNotificationAccessGranted(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val cn = ComponentName(context, AuralisListenerService::class.java).flattenToString()
    return flat.split(":").any { TextUtils.equals(it, cn) }
}

private fun openOemAutostartSettings(context: Context) {
    val intents = listOf(
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")),
        Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")),
        Intent().setComponent(ComponentName("com.transsion.phonemanager", "com.transsion.phonemanager.module.appmanager.autostart.AutoStartActivity"))
    )
    for (i in intents) {
        if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }
}

private fun openImmortalChannelSettings(context: Context) {
    runCatching {
        val i = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, ImmortalKeepAliveService.CHANNEL_ID)
        }
        context.startActivity(i)
    }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
    }
}
