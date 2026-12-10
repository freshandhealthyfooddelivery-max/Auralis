package com.auralis.app.ui

import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import com.auralis.app.data.LuxuryTheme
import kotlin.math.PI
import kotlin.math.sin

data class AuralisPalette(
    val bgDeep: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val emerald: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

fun paletteFor(theme: LuxuryTheme): AuralisPalette = when (theme) {
    LuxuryTheme.SAPPHIRE_AURORA -> AuralisPalette(
        bgDeep = Color(0xFF040711),
        glassSurface = Color(0xCC0D1528),
        glassBorder = Color(0x3838BDF8),
        primary = Color(0xFF38BDF8),
        secondary = Color(0xFF818CF8),
        tertiary = Color(0xFFC084FC),
        emerald = Color(0xFF10B981),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFF94A3B8)
    )
    LuxuryTheme.EMERALD_PULSE -> AuralisPalette(
        bgDeep = Color(0xFF030D0B),
        glassSurface = Color(0xCC081D19),
        glassBorder = Color(0x3810B981),
        primary = Color(0xFF10B981),
        secondary = Color(0xFF2DD4BF),
        tertiary = Color(0xFF38BDF8),
        emerald = Color(0xFF34D399),
        textPrimary = Color(0xFFF0FDF4),
        textSecondary = Color(0xFF86EFAC)
    )
    LuxuryTheme.ROYAL_AMETHYST -> AuralisPalette(
        bgDeep = Color(0xFF080414),
        glassSurface = Color(0xCC140B29),
        glassBorder = Color(0x38C084FC),
        primary = Color(0xFFC084FC),
        secondary = Color(0xFFE879F9),
        tertiary = Color(0xFF818CF8),
        emerald = Color(0xFF34D399),
        textPrimary = Color(0xFFFAF5FF),
        textSecondary = Color(0xFFC4B5FD)
    )
    LuxuryTheme.ROSE_GOLD -> AuralisPalette(
        bgDeep = Color(0xFF11060B),
        glassSurface = Color(0xCC210D16),
        glassBorder = Color(0x38FB7185),
        primary = Color(0xFFFB7185),
        secondary = Color(0xFFFBBF24),
        tertiary = Color(0xFFF472B6),
        emerald = Color(0xFF34D399),
        textPrimary = Color(0xFFFFF1F2),
        textSecondary = Color(0xFFFDA4AF)
    )
    LuxuryTheme.OBSIDIAN_GOLD -> AuralisPalette(
        bgDeep = Color(0xFF090704),
        glassSurface = Color(0xCC19140A),
        glassBorder = Color(0x40F59E0B),
        primary = Color(0xFFF59E0B),
        secondary = Color(0xFFFBBF24),
        tertiary = Color(0xFFD97706),
        emerald = Color(0xFF34D399),
        textPrimary = Color(0xFFFFFBEB),
        textSecondary = Color(0xFFFDE68A)
    )
    LuxuryTheme.ARCTIC_FROST -> AuralisPalette(
        bgDeep = Color(0xFF040B12),
        glassSurface = Color(0xCC0A1929),
        glassBorder = Color(0x3D7DD3FC),
        primary = Color(0xFF7DD3FC),
        secondary = Color(0xFFE2E8F0),
        tertiary = Color(0xFF38BDF8),
        emerald = Color(0xFF2DD4BF),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFFBAE6FD)
    )
}

fun tr(isBn: Boolean, bn: String, en: String) = if (isBn) bn else en

@Composable
fun AuroraMeshBackground(palette: AuralisPalette, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "aurora")
    val shift1 by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "s1"
    )
    val shift2 by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(11500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "s2"
    )

    Canvas(modifier = modifier.fillMaxSize().background(palette.bgDeep)) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.primary.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(w * (0.2f + 0.5f * shift1), h * 0.16f),
                radius = (w * 0.72f).coerceAtLeast(1f)
            ),
            radius = w * 0.72f,
            center = Offset(w * (0.2f + 0.5f * shift1), h * 0.16f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.secondary.copy(alpha = 0.18f), Color.Transparent),
                center = Offset(w * (0.85f - 0.5f * shift2), h * 0.48f),
                radius = (w * 0.68f).coerceAtLeast(1f)
            ),
            radius = w * 0.68f,
            center = Offset(w * (0.85f - 0.5f * shift2), h * 0.48f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.tertiary.copy(alpha = 0.15f), Color.Transparent),
                center = Offset(w * 0.45f, h * (0.82f - 0.15f * shift1)),
                radius = (w * 0.65f).coerceAtLeast(1f)
            ),
            radius = w * 0.65f,
            center = Offset(w * 0.45f, h * (0.82f - 0.15f * shift1))
        )
    }
}

@Composable
fun AuralisJewelLogo(palette: AuralisPalette, sizeDp: Dp = 44.dp) {
    val inf = rememberInfiniteTransition(label = "logo")
    val rot by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "rot"
    )
    Canvas(modifier = Modifier.size(sizeDp)) {
        val s = size.minDimension.coerceAtLeast(1f)
        val c = Offset(s / 2f, s / 2f)

        rotate(degrees = rot, pivot = c) {
            drawCircle(
                brush = Brush.sweepGradient(listOf(palette.primary, palette.secondary, palette.tertiary, palette.primary)),
                radius = s * 0.46f,
                style = Stroke(width = s * 0.055f, cap = StrokeCap.Round)
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                listOf(palette.primary.copy(alpha = 0.25f), palette.bgDeep),
                center = c,
                radius = (s * 0.42f).coerceAtLeast(1f)
            ),
            radius = s * 0.42f,
            center = c
        )
        val crest = Path().apply {
            moveTo(s * 0.50f, s * 0.24f)
            lineTo(s * 0.28f, s * 0.72f)
            lineTo(s * 0.39f, s * 0.72f)
            lineTo(s * 0.50f, s * 0.44f)
            lineTo(s * 0.61f, s * 0.72f)
            lineTo(s * 0.72f, s * 0.72f)
            close()
        }
        drawPath(
            path = crest,
            brush = Brush.linearGradient(listOf(Color.White, palette.primary, palette.secondary))
        )
        drawCircle(color = Color.White, radius = s * 0.045f, center = Offset(s * 0.50f, s * 0.60f))
    }
}

@Composable
fun AuralisPowerOrb(
    isActive: Boolean,
    palette: AuralisPalette,
    isVoiceScheduledOff: Boolean = false,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val inf = rememberInfiniteTransition(label = "orb")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val rot by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing)),
        label = "orbRot"
    )
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "wave"
    )

    val targetOrbColor = when {
        !isActive -> Color(0xFF475569)
        isVoiceScheduledOff -> Color(0xFFF59E0B)
        else -> palette.primary
    }
    val mainCol by animateColorAsState(targetOrbColor, label = "col")

    val morph = remember {
        val circlePoly = RoundedPolygon.circle(numVertices = 12)
        val starPoly = RoundedPolygon.star(
            numVerticesPerRadius = 12,
            innerRadius = 0.86f,
            rounding = CornerRounding(0.24f)
        )
        Morph(circlePoly, starPoly)
    }
    val androidPath = remember { AndroidPath() }
    val matrix = remember { Matrix() }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .size(172.dp)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val s = size.minDimension.coerceAtLeast(1f)
                val center = Offset(s / 2f, s / 2f)

                if (isActive) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(mainCol.copy(alpha = 0.34f - 0.14f * pulse), Color.Transparent),
                            center = center,
                            radius = (s * (0.46f + 0.04f * pulse)).coerceAtLeast(1f)
                        ),
                        radius = s * (0.46f + 0.04f * pulse),
                        center = center
                    )
                }

                val morphProgress = if (isActive && !isVoiceScheduledOff) 0.25f + 0.75f * pulse else 0.15f
                androidPath.rewind()
                morph.toPath(morphProgress, androidPath)
                matrix.reset()
                matrix.setScale(s * 0.37f, s * 0.37f)
                matrix.postTranslate(center.x, center.y)
                androidPath.transform(matrix)
                val composeMorphPath = androidPath.asComposePath()

                rotate(degrees = if (isActive) rot else 0f, pivot = center) {
                    drawPath(
                        path = composeMorphPath,
                        brush = Brush.radialGradient(
                            colors = listOf(mainCol.copy(alpha = 0.26f), palette.bgDeep.copy(alpha = 0.94f)),
                            center = Offset(center.x, center.y - s * 0.06f),
                            radius = (s * 0.38f).coerceAtLeast(1f)
                        )
                    )
                    drawPath(
                        path = composeMorphPath,
                        brush = Brush.sweepGradient(
                            when {
                                !isActive -> listOf(Color(0xFF334155), Color(0xFF475569), Color(0xFF334155))
                                isVoiceScheduledOff -> listOf(Color(0xFFF59E0B), palette.secondary, Color(0xFFFBBF24), Color(0xFFF59E0B))
                                else -> listOf(palette.primary, palette.secondary, palette.tertiary, palette.primary)
                            }
                        ),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Rounded.PowerSettingsNew,
                    null,
                    tint = if (isActive) Color.White else palette.textSecondary,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        !isActive -> "STANDBY"
                        isVoiceScheduledOff -> "24/7 • MUTED"
                        else -> "APEX ON"
                    },
                    color = mainCol,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                )
            }
        }

        Canvas(modifier = Modifier.fillMaxWidth(0.75f).height(24.dp)) {
            val bars = 24
            val step = size.width / bars
            for (i in 0 until bars) {
                val norm = if (isActive && !isVoiceScheduledOff) {
                    0.30f + 0.70f * ((sin(wavePhase + i * 0.55f) + 1f) / 2f)
                } else if (isActive && isVoiceScheduledOff) {
                    0.18f
                } else {
                    0.12f
                }
                val barH = size.height * norm
                val x = i * step + step * 0.3f
                drawLine(
                    brush = Brush.verticalGradient(listOf(mainCol, palette.tertiary)),
                    start = Offset(x, (size.height - barH) / 2f),
                    end = Offset(x, (size.height + barH) / 2f),
                    strokeWidth = (step * 0.42f).coerceAtLeast(2f),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
fun NahimSignatureHeader(sectionTitle: String, palette: AuralisPalette, isBn: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(sectionTitle, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(palette.primary.copy(alpha = 0.12f))
                .border(1.dp, palette.primary.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.VerifiedUser, null, tint = palette.emerald, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text(tr(isBn, "NAHIM ইঞ্জিন", "By NAHIM"), color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 10.sp)
        }
    }
}

@Composable
fun LuxuryGlassCard(
    palette: AuralisPalette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.glassSurface)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        palette.glassBorder,
                        Color.White.copy(alpha = 0.06f),
                        palette.secondary.copy(alpha = 0.25f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(16.dp),
        content = content
    )
}

@Composable
fun ExpandableSettingGroup(
    title: String,
    subtitle: String,
    icon: ImageVector,
    palette: AuralisPalette,
    isBn: Boolean,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val haptic = LocalHapticFeedback.current

    LuxuryGlassCard(palette = palette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expanded = !expanded
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = palette.primary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("$subtitle • ${tr(isBn, "নির্মাতা: NAHIM", "by NAHIM")}", color = palette.textSecondary, fontSize = 11.sp)
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = palette.primary)
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                HorizontalDivider(color = palette.glassBorder, modifier = Modifier.padding(bottom = 8.dp))
                content()
            }
        }
    }
}

@Composable
fun LuxuryToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: AuralisPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.textSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.primary,
                uncheckedTrackColor = Color(0xFF1E293B),
                uncheckedThumbColor = palette.textSecondary
            )
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnalyticsProgressBar(label: String, count: Int, maxCount: Int, palette: AuralisPalette) {
    val ratio = (count.toFloat() / maxCount.coerceAtLeast(1)).coerceIn(0.08f, 1f)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text("$count", color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        LinearWavyProgressIndicator(
            progress = { ratio },
            modifier = Modifier.fillMaxWidth().height(10.dp),
            color = palette.primary,
            trackColor = palette.glassBorder
        )
    }
}
