package com.auralis.app

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.service.AuralisListenerService
import com.auralis.app.ui.*

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var previewTts: TextToSpeech? = null
    private lateinit var prefs: AuralisPrefs

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        prefs = AuralisPrefs(applicationContext)
        previewTts = TextToSpeech(applicationContext, this)

        if (prefs.masterSwitch && Build.VERSION.SDK_INT >= 37) {
            runCatching { startForegroundService(Intent(this, AuralisListenerService::class.java)) }
        }

        setContent {
            var currentTab by remember { mutableIntStateOf(0) }
            var isBn by remember { mutableStateOf(prefs.appLanguage == "bn") }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgDark,
                    surface = CardDark,
                    primary = AccentCyan,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                Scaffold(
                    containerColor = BgDark,
                    bottomBar = {
                        NavigationBar(containerColor = CardDark) {
                            val tabs = listOf(
                                Triple(0, Icons.Rounded.Home, tr(isBn, "হোম", "Home")),
                                Triple(1, Icons.Rounded.GraphicEq, tr(isBn, "স্টুডিও", "Studio")),
                                Triple(2, Icons.Rounded.Apps, tr(isBn, "অ্যাপস", "Apps")),
                                Triple(3, Icons.Rounded.Tune, tr(isBn, "সেটিংস", "Settings"))
                            )
                            tabs.forEach { (idx, icon, label) ->
                                NavigationBarItem(
                                    selected = currentTab == idx,
                                    onClick = { currentTab = idx },
                                    icon = { Icon(icon, label) },
                                    label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = AccentCyan,
                                        selectedTextColor = AccentCyan,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary,
                                        indicatorColor = AccentCyan.copy(alpha = 0.15f)
                                    )
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        when (currentTab) {
                            0 -> HomeDashboardScreen(
                                prefs = prefs,
                                isBn = isBn,
                                onToggleLang = {
                                    isBn = !isBn
                                    prefs.appLanguage = if (isBn) "bn" else "en"
                                },
                                tts = previewTts
                            )
                            1 -> TemplateAndVoiceStudioScreen(prefs, isBn, previewTts)
                            2 -> AppsAndFiltersScreen(prefs, isBn)
                            3 -> AllSettingsAndLogsScreen(prefs, isBn)
                        }
                    }
                }
            }
        }
    }

    override fun onInit(status: Int) {}

    override fun onDestroy() {
        previewTts?.stop()
        previewTts?.shutdown()
        super.onDestroy()
    }
}
