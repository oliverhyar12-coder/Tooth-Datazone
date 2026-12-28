package com.datazone.tooth.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

internal object ClinicLayout {
    val navigationBreakpoint = 600.dp
    val landscapeNavigationBreakpoint = 510.dp
    val shortWindow = 450.dp
    val expandedNavigationBreakpoint = 1000.dp
    val patientExpandedNavigationBreakpoint = 1200.dp
    val compactNavigationWidth = 72.dp
    val expandedNavigationWidth = 216.dp
    val splitRegisterBreakpoint = 760.dp
    val chartWorkspaceBreakpoint = 900.dp
    val phoneInset = 16.dp
    val compactPhoneInset = 12.dp
    val compactPhoneBreakpoint = 360.dp
    val tabletInset = 24.dp
    val sectionGap = 18.dp
    val controlHeight = 48.dp
}

internal enum class MetricTint(
    val dayBackground: Color,
    val dayInk: Color,
    val nightBackground: Color,
    val nightInk: Color,
) {
    GOLD(Color(0xFFF5E4BF), Color(0xFF634408), Color(0xFF4A3920), Color(0xFFF3D596)),
    LINEN(Color(0xFFF0E8DA), Color(0xFF5D4E3B), Color(0xFF3B332B), Color(0xFFEADAC4)),
    OLIVE(Color(0xFFE9EDDC), Color(0xFF485528), Color(0xFF303824), Color(0xFFDAE4BA)),
    CLAY(Color(0xFFF4E6DC), Color(0xFF704A36), Color(0xFF423129), Color(0xFFF4D1BC));

    val background: Color
        @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < .25f) nightBackground else dayBackground
    val ink: Color
        @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < .25f) nightInk else dayInk
}
