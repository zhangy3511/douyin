package com.streakkeeper.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 暖白底 + 火焰橙：与 iOS 版 / 云端控制台保持同一套视觉语言。 */
val FkFlame = Color(0xFFFF6B33)
val FkEmber = Color(0xFFF43F2E)
val FkAmber = Color(0xFFFFB347)
val FkPageBg = Color(0xFFF7F2EC)
val FkCardBg = Color(0xFFFFFBF6)
val FkTextMain = Color(0xFF2B1A12)
val FkTextSecondary = Color(0xFF7A5F4D)
val FkTextTertiary = Color(0xFFA18A7A)
val FkDivider = Color(0xFFF0E4D8)
val FkFieldBorder = Color(0xFFE8D9CA)
val FkSoftFill = Color(0xFFF4EBE1)
val FkOrangeText = Color(0xFFE08A00)
val FkGreen = Color(0xFF15803D)
val FkRed = Color(0xFFDC2626)

val HeroBrush: Brush = Brush.linearGradient(
    colors = listOf(Color(0xFFFF9A3D), Color(0xFFFF5A2E), Color(0xFFED2A34)),
    start = Offset.Zero,
    end = Offset(900f, 760f),
)

/** 头像渐变配色（8 套）。 */
val AvatarPalettes: List<Pair<Color, Color>> = listOf(
    Color(0xFFFF8C47) to Color(0xFFFA4533),
    Color(0xFFFFB84D) to Color(0xFFFA732E),
    Color(0xFFFC6B7A) to Color(0xFFEB3D73),
    Color(0xFF8F8FFA) to Color(0xFF615CE0),
    Color(0xFF4DC9B8) to Color(0xFF299CA8),
    Color(0xFFFA9E5C) to Color(0xFFE6664D),
    Color(0xFF6BABFA) to Color(0xFF4075E0),
    Color(0xFFB885F5) to Color(0xFF8557D6),
)

private val LightColors = lightColorScheme(
    primary = FkFlame,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3D3),
    onPrimaryContainer = Color(0xFF5A1D06),
    secondary = FkAmber,
    onSecondary = Color.White,
    background = FkPageBg,
    onBackground = FkTextMain,
    surface = FkCardBg,
    onSurface = FkTextMain,
    surfaceVariant = FkSoftFill,
    onSurfaceVariant = FkTextSecondary,
    outline = FkFieldBorder,
    outlineVariant = FkDivider,
    error = FkRed,
    onError = Color.White,
)

private val FkTypography = Typography(
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, color = FkTextMain),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = FkTextMain),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, color = FkTextSecondary),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun StreakTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = FkTypography,
        content = content,
    )
}

object DateText {
    private val monthDay = DateTimeFormatter.ofPattern("M月d日")
    private val weekdays = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

    fun header(date: LocalDate = LocalDate.now()): String {
        return "${date.format(monthDay)} ${weekdays[date.dayOfWeek.value - 1]}"
    }
}
