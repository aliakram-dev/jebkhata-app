package com.jebkhata.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

/** Colours taken from the final design PDF (calm cream look). */
object C {
    val bg = Color(0xFFF4F2EC)
    val card = Color(0xFFFFFFFF)
    val ink = Color(0xFF1C1B19)
    val muted = Color(0xFF6B665B)
    val faint = Color(0xFF9B968A)
    val line = Color(0xFFECE9E1)
    val chip = Color(0xFFECEAE4)
    val brand = Color(0xFF0F6E5C)
    val brandSoft = Color(0xFFDDEFE8)

    /** Money that left you as udhaar. */
    val lent = Color(0xFF9A4A12)
    val lentBg = Color(0xFFFBEDE1)
    val gain = Color(0xFF166B45)
    val gainBg = Color(0xFFE5F1EA)
    val loss = Color(0xFFA3261B)
    val lossBg = Color(0xFFFBE5E2)
    val warnBg = Color(0xFFFDF3D6)
    val warnDot = Color(0xFFC98A0B)
    val warnText = Color(0xFF5C4300)
    val spentBg = Color(0xFFEEEDE8)
}

/** Category colour pairs: light tile background and the icon colour on it. */
@Immutable
data class Tint(val bg: Color, val fg: Color)

object Tints {
    val all: Map<String, Tint> = linkedMapOf(
        "orange" to Tint(Color(0xFFFBE5D6), Color(0xFFB0521A)),
        "blue" to Tint(Color(0xFFDFE7FA), Color(0xFF2E5AAC)),
        "purple" to Tint(Color(0xFFECE6FA), Color(0xFF6B4BC4)),
        "pink" to Tint(Color(0xFFFBE3EA), Color(0xFFB0335E)),
        "slate" to Tint(Color(0xFFE3EAF0), Color(0xFF44546A)),
        "red" to Tint(Color(0xFFFBE4E1), Color(0xFFB3261E)),
        "gray" to Tint(Color(0xFFECEAE4), Color(0xFF6B665B)),
        "green" to Tint(Color(0xFFDDF0E8), Color(0xFF0F6E5C)),
        "teal" to Tint(Color(0xFFD9F0F0), Color(0xFF1B6F75)),
        "yellow" to Tint(Color(0xFFFBF1D2), Color(0xFF8A6A00)),
        "brown" to Tint(Color(0xFFF3E6DA), Color(0xFF8A4B1C)),
    )

    fun of(key: String): Tint = all[key] ?: all.getValue("gray")
}

/** Chart colours for the donut, in order. Strong enough to tell apart, each with a text label too. */
val ChartColors = listOf(
    Color(0xFFB0521A), Color(0xFF2E5AAC), Color(0xFF7B55D6), Color(0xFF1B8A6B),
    Color(0xFFC0407A), Color(0xFFC98A0B), Color(0xFF6B665B),
)

private val base = TextStyle(color = C.ink)

val AppType = Typography(
    displayLarge = base.copy(fontSize = 44.sp, fontWeight = FontWeight.Bold, lineHeight = 50.sp),
    headlineLarge = base.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp),
    headlineSmall = base.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp),
    titleLarge = base.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleMedium = base.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
    titleSmall = base.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = base.copy(fontSize = 14.sp, lineHeight = 20.sp, color = C.muted),
    bodySmall = base.copy(fontSize = 13.sp, lineHeight = 18.sp, color = C.muted),
    labelLarge = base.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = C.muted),
    labelSmall = base.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = C.muted, textAlign = TextAlign.Center),
)

private val scheme = lightColorScheme(
    primary = C.brand,
    onPrimary = Color.White,
    primaryContainer = C.brandSoft,
    onPrimaryContainer = C.brand,
    secondary = C.lent,
    background = C.bg,
    onBackground = C.ink,
    surface = C.card,
    onSurface = C.ink,
    surfaceVariant = C.chip,
    onSurfaceVariant = C.muted,
    surfaceContainer = C.card,
    surfaceContainerHigh = C.card,
    surfaceContainerHighest = C.chip,
    outline = C.faint,
    outlineVariant = C.line,
    error = C.loss,
)

@Composable
fun JebKhataTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = AppType, content = content)
}
