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
    primary = Color(0xFF006B70), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFF4EE), onPrimaryContainer = Color(0xFF00534B),
    secondary = Color(0xFF346078), secondaryContainer = Color(0xFFE4EFF7),
    onSecondaryContainer = Navy,
    surface = Color.White, onSurface = Navy, background = Color(0xFFF3F7FA), onBackground = Navy,
    surfaceVariant = Color(0xFFEDF3F6), onSurfaceVariant = Color(0xFF4F6474),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF7FAFB),
    surfaceContainerLow = Color.White, surfaceContainerLowest = Color.White,
    surfaceContainerHighest = Color(0xFFE5EDF2),
    outlineVariant = Color(0xFFDCE6EC), outline = Color(0xFF758A98),
    error = Color(0xFFAD3038),
)

private val Night = darkColorScheme(
    primary = Sea, onPrimary = Color(0xFF003932),
    primaryContainer = Color(0xFF123F42), onPrimaryContainer = Color(0xFFA5F4E8),
    secondary = Mist, secondaryContainer = Color(0xFF21425A), onSecondaryContainer = Color.White,
    surface = Color(0xFF122C42), onSurface = Color(0xFFEAF3F9),
    background = Color(0xFF091B2A), onBackground = Color(0xFFEAF3F9),
    surfaceVariant = Color(0xFF203B50), onSurfaceVariant = Color(0xFFB0C6D4),
    surfaceContainer = Color(0xFF122C42), surfaceContainerHigh = Color(0xFF193448),
    surfaceContainerLow = Color(0xFF112536), surfaceContainerLowest = Color(0xFF0B1D2D),
    surfaceContainerHighest = Color(0xFF224057),
    outlineVariant = Color(0xFF2A465A), outline = Color(0xFF8DA5B7),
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
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
)

@Composable
fun ToothTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    MaterialTheme(
        colorScheme = if (dark) Night else Day,
        typography = Type,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(17.dp),
            large = RoundedCornerShape(23.dp), extraLarge = RoundedCornerShape(29.dp),
        ),
        content = content,
    )
}
