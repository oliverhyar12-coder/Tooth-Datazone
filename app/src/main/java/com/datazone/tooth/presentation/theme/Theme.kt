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

val BrandInk = Color(0xFF28231E)
val BrandGold = Color(0xFFE7BE70)
val BrandMuted = Color(0xFFE1D6C4)
val BrandBrown = Color(0xFF51402B)

private val Day = lightColorScheme(
    primary = Color(0xFF76520F), onPrimary = Color.White,
    primaryContainer = Color(0xFFF5E4BF), onPrimaryContainer = Color(0xFF503604),
    secondary = Color(0xFF675B4A), secondaryContainer = Color(0xFFEDE3D3),
    onSecondaryContainer = BrandInk,
    surface = Color.White, onSurface = BrandInk, background = Color(0xFFFAF7F1), onBackground = BrandInk,
    surfaceVariant = Color(0xFFF3EDE2), onSurfaceVariant = Color(0xFF605648),
    surfaceContainer = Color(0xFFF9F4EB), surfaceContainerHigh = Color(0xFFF6F1E8),
    surfaceContainerLow = Color(0xFFFCF9F4), surfaceContainerLowest = Color.White,
    surfaceContainerHighest = Color(0xFFEEE6D9),
    outlineVariant = Color(0xFFE1D7C6), outline = Color(0xFF80715B),
    error = Color(0xFFA32D32), onError = Color.White,
    errorContainer = Color(0xFFFFDCD9), onErrorContainer = Color(0xFF7F1820),
)

private val Night = darkColorScheme(
    primary = BrandGold, onPrimary = Color(0xFF392700),
    primaryContainer = Color(0xFF4A3920), onPrimaryContainer = Color(0xFFFBE2AD),
    secondary = BrandMuted, secondaryContainer = Color(0xFF453B30), onSecondaryContainer = Color(0xFFF5EBDA),
    surface = Color(0xFF29241E), onSurface = Color(0xFFF5EEE3),
    background = Color(0xFF1C1916), onBackground = Color(0xFFF5EEE3),
    surfaceVariant = Color(0xFF3C3329), onSurfaceVariant = Color(0xFFDBCCB8),
    surfaceContainer = Color(0xFF2B251F), surfaceContainerHigh = Color(0xFF342D24),
    surfaceContainerLow = Color(0xFF221E19), surfaceContainerLowest = Color(0xFF191613),
    surfaceContainerHighest = Color(0xFF41372B),
    outlineVariant = Color(0xFF4E4336), outline = Color(0xFFAD9D84),
    error = Color(0xFFFFB3AE), onError = Color(0xFF66151C),
    errorContainer = Color(0xFF562126), onErrorContainer = Color(0xFFFFDAD6),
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
