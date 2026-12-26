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
    TEAL(Color(0xFFE0F2EF), Color(0xFF075D54), Color(0xFF153C3B), Color(0xFFA4E5DA)),
    BLUE(Color(0xFFE8EEFA), Color(0xFF305287), Color(0xFF25344C), Color(0xFFBED4FF)),
    ORCHID(Color(0xFFF0EAF7), Color(0xFF624477), Color(0xFF392D46), Color(0xFFE0C6F7)),
    AMBER(Color(0xFFF8EFE0), Color(0xFF745219), Color(0xFF433523), Color(0xFFF9D698));

    val background: Color
        @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < .25f) nightBackground else dayBackground
    val ink: Color
        @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < .25f) nightInk else dayInk
}
