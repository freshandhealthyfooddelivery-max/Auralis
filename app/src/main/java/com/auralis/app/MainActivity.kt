package com.auralis.app

import android.content.ComponentName
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.speech.tts.TextToSpeech
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.engine.MasterAudioPipeline
import com.auralis.app.service.AuralisListenerService
import com.auralis.app.service.HealthWatchdogWorker
import com.auralis.app.service.ImmortalKeepAliveService
import com.auralis.app.ui.AllSettingsAndLogsScreen
import com.auralis.app.ui.AppsAndFiltersScreen
import com.auralis.app.ui.AuralisJewelLogo
import com.auralis.app.ui.AuralisPalette
import com.auralis.app.ui.AuroraMeshBackground
import com.auralis.app.ui.HomeDashboardScreen
import com.auralis.app.ui.SecurityVaultScreen
import com.auralis.app.ui.TemplateAndVoiceStudioScreen
import com.auralis.app.ui.paletteFor
import com.auralis.app.ui.tr
import com.auralis.app.widget.AuralisWidgetProvider
import java.util.Locale

class MainActivity : FragmentActivity(), TextToSpeech.OnInitListener {

    private var previewTts: TextToSpeech? = null
    private lateinit var prefs: AuralisPrefs

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        prefs = AuralisPrefs(applicationContext)
        previewTts = TextToSpeech(applicationContext, this)

        HealthWatchdogWorker.schedule(applicationContext)
        AuralisWidgetProvider.refreshAll(applicationContext)
        ensureServicesBound()

        setContent {
            var currentTab by remember { mutableIntStateOf(0) }
            var isBn by remember { mutableStateOf(prefs.appLanguage == "bn") }
            var currentTheme by remember { mutableStateOf(prefs.luxuryTheme) }
            var isUnlocked by remember { mutableStateOf(!prefs.biometricLockEnabled) }
            val palette = remember(currentTheme) { paletteFor(currentTheme) }

            LaunchedEffect(Unit) {
                if (prefs.biometricLockEnabled && !isUnlocked) {
                    triggerBiometricAuth(isBn) { isUnlocked = true }
                }
            }

            MaterialExpressiveTheme(
                colorScheme = darkColorScheme(
                    background = palette.bgDeep,
                    surface = palette.glassSurface,
                    primary = palette.primary,
                    secondary = palette.secondary,
                    onBackground = palette.textPrimary,
                    onSurface = palette.textPrimary
                ),
                motionScheme = MotionScheme.expressive()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AuroraMeshBackground(palette = palette)

                    if (!isUnlocked) {
                        BiometricLockGate(
                            palette = palette,
                            isBn = isBn,
                            onUnlockClick = { triggerBiometricAuth(isBn) { isUnlocked = true } }
                        )
                    } else {
                        Scaffold(
                            containerColor = Color.Transparent,
                            bottomBar = {
                                FloatingGlassDock(
                                    currentTab = currentTab,
                                    palette = palette,
                                    isBn = isBn,
                                    onSelectTab = { currentTab = it }
                                )
                            }
                        ) { padding ->
                            Box(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                                AnimatedContent(
                                    targetState = currentTab,
                                    transitionSpec = {
                                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240)))
                                            .togetherWith(fadeOut(tween(180)))
                                    },
                                    label = "tabAnim"
                                ) { tab ->
                                    when (tab) {
                                        0 -> HomeDashboardScreen(
                                            prefs = prefs,
                                            palette = palette,
                                            isBn = isBn,
                                            onToggleLang = {
                                                isBn = !isBn
                                                prefs.appLanguage = if (isBn) "bn" else "en"
                                            },
                                            tts = previewTts
                                        )
                                        1 -> TemplateAndVoiceStudioScreen(prefs, palette, isBn, previewTts)
                                        2 -> AppsAndFiltersScreen(prefs, palette, isBn)
                                        3 -> SecurityVaultScreen(prefs, palette, isBn)
                                        4 -> AllSettingsAndLogsScreen(
                                            prefs = prefs,
                                            palette = palette,
                                            currentTheme = currentTheme,
                                            onThemeChange = {
                                                currentTheme = it
                                                prefs.luxuryTheme = it
                                            },
                                            isBn = isBn
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ensureServicesBound()
    }

    private fun ensureServicesBound() {
        if (prefs.masterSwitch) {
            // Starting from the visible foreground Activity grants Android 17 MediaPlayback WIU capability
            ImmortalKeepAliveService.start(applicationContext)
            ImmortalKeepAliveService.ensureListenerBound(applicationContext)
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(applicationContext, AuralisListenerService::class.java)
                )
            }
        }
    }

    private fun triggerBiometricAuth(isBn: Boolean, onSuccess: () -> Unit) {
        val bm = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (bm.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            onSuccess()
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Auralis • NAHIM")
            .setSubtitle(if (isBn) "অ্যাপ আনলক করতে ভেরিফাই করুন" else "Authenticate to unlock Auralis")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            runCatching {
                val loc = previewTts?.voice?.locale ?: Locale.getDefault()
                if (previewTts?.language == null) {
                    previewTts?.language = loc
                }
            }
        }
    }

    override fun onDestroy() {
        MasterAudioPipeline.stopAll(previewTts)
        runCatching { previewTts?.shutdown() }
        super.onDestroy()
    }
}

@Composable
private fun FloatingGlassDock(
    currentTab: Int,
    palette: AuralisPalette,
    isBn: Boolean,
    onSelectTab: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val items = listOf(
        Triple(0, Icons.Rounded.Home, tr(isBn, "হোম", "Home")),
        Triple(1, Icons.Rounded.GraphicEq, tr(isBn, "স্টুডিও", "Studio")),
        Triple(2, Icons.Rounded.Apps, tr(isBn, "অ্যাপস", "Apps")),
        Triple(3, Icons.Rounded.Security, tr(isBn, "ভল্ট", "Vault")),
        Triple(4, Icons.Rounded.Tune, tr(isBn, "সেটিংস", "Settings"))
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(palette.glassSurface.copy(alpha = 0.94f))
                .border(
                    1.dp,
                    Brush.horizontalGradient(
                        listOf(
                            palette.primary.copy(alpha = 0.4f),
                            palette.secondary.copy(alpha = 0.35f),
                            palette.tertiary.copy(alpha = 0.4f)
                        )
                    ),
                    RoundedCornerShape(32.dp)
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (idx, icon: ImageVector, label: String) ->
                val selected = currentTab == idx
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            if (selected) Brush.horizontalGradient(
                                listOf(palette.primary.copy(alpha = 0.25f), palette.secondary.copy(alpha = 0.20f))
                            ) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTab(idx)
                        }
                        .padding(horizontal = if (selected) 12.dp else 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, label, tint = if (selected) palette.primary else palette.textSecondary, modifier = Modifier.size(21.dp))
                    if (selected) {
                        Spacer(Modifier.width(5.dp))
                        Text(label, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BiometricLockGate(palette: AuralisPalette, isBn: Boolean, onUnlockClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AuralisJewelLogo(palette = palette, sizeDp = 96.dp)
        Spacer(Modifier.height(18.dp))
        Text("Auralis", color = palette.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Text(tr(isBn, "সুরক্ষিত ভয়েস সিস্টেম • নির্মাতা: NAHIM", "Secured Voice Engine • by NAHIM"), color = palette.primary, fontSize = 13.sp)
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onUnlockClick,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.bgDeep),
            shape = RoundedCornerShape(50),
            modifier = Modifier.height(52.dp).fillMaxWidth(0.75f)
        ) {
            Icon(Icons.Rounded.Fingerprint, null)
            Spacer(Modifier.width(8.dp))
            Text(tr(isBn, "আনলক করুন", "Unlock Auralis"), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}
