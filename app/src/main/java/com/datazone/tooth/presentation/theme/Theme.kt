package com.datazone.tooth.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datazone.tooth.R
import com.datazone.tooth.domain.ThemeMode

val Navy = Color(0xFF091F36)
val Sea = Color(0xFF63E3CF)
val Mist = Color(0xFFBAD0DE)

private val Day = lightColorScheme(
    primary = Color(0xFF07665C), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F1EB), onPrimaryContainer = Color(0xFF104F46),
    secondary = Color(0xFF3C587A), secondaryContainer = Color(0xFFE8EDF6),
    onSecondaryContainer = Navy,
    surface = Color.White, onSurface = Navy, background = Color(0xFFF3F5F7), onBackground = Navy,
    surfaceVariant = Color(0xFFEAF0F4), onSurfaceVariant = Color(0xFF485C6A),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF8FAFC),
    surfaceContainerLow = Color.White, surfaceContainerLowest = Color.White,
    surfaceContainerHighest = Color(0xFFE4EAF0),
    outlineVariant = Color(0xFFD8E1E8), outline = Color(0xFF657C8A),
    error = Color(0xFFAD3038),
)

private val Night = darkColorScheme(
    primary = Sea, onPrimary = Color(0xFF003932),
    primaryContainer = Color(0xFF123F42), onPrimaryContainer = Color(0xFFA5F4E8),
    secondary = Mist, secondaryContainer = Color(0xFF21425A), onSecondaryContainer = Color.White,
    surface = Color(0xFF192837), onSurface = Color(0xFFEAF3F9),
    background = Color(0xFF111C28), onBackground = Color(0xFFEAF3F9),
    surfaceVariant = Color(0xFF243646), onSurfaceVariant = Color(0xFFC0D0DC),
    surfaceContainer = Color(0xFF192837), surfaceContainerHigh = Color(0xFF203142),
    surfaceContainerLow = Color(0xFF172534), surfaceContainerLowest = Color(0xFF101A24),
    surfaceContainerHighest = Color(0xFF2B4051),
    outlineVariant = Color(0xFF35495A), outline = Color(0xFF8DA5B7),
)

private val Headings = FontFamily(
    Font(R.font.manrope, FontWeight.Bold),
)
private fun heading(size: Int, line: Int) = TextStyle(
    fontFamily = Headings, fontWeight = FontWeight.Bold,
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.35).sp,
)
private val Type = Typography(
    displaySmall = heading(40, 48),
    headlineLarge = heading(31, 39),
    headlineMedium = heading(26, 34),
    headlineSmall = heading(22, 30),
    titleLarge = heading(19, 26),
    titleMedium = heading(16, 23),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
)

@Composable
fun ToothTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    MaterialTheme(
        colorScheme = if (dark) Night else Day,
        typography = Type,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}
