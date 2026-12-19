package com.datazone.tooth.presentation.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.presentation.theme.Mist
import com.datazone.tooth.presentation.theme.Sea

val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
val type: Typography @Composable get() = MaterialTheme.typography

@Composable
fun Glyph(
    @DrawableRes id: Int,
    size: Dp = 21.dp,
    tint: Color = LocalContentColor.current,
    description: String? = null,
) {
    Icon(painterResource(id), description, Modifier.size(size), tint)
}

@Composable
fun Emblem(@DrawableRes id: Int, size: Dp = 44.dp) {
    Box(
        Modifier.size(size).background(colors.primaryContainer, MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) { Glyph(id, size * 0.52f, colors.onPrimaryContainer) }
}

@Composable
fun Brand(compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(R.drawable.tooth, 38.dp, Color.Unspecified, if (compact) "Tooth Data Zone" else null)
        if (!compact) Column {
            Text("Tooth Data Zone", color = Color.White, style = type.titleMedium)
            Text("by Data Zone", color = Mist, style = type.labelMedium)
        }
    }
}

@Composable
fun PrimaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    busy: Boolean = false,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick, enabled = enabled && !busy, modifier = modifier.heightIn(min = 52.dp),
        shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Glyph(icon, 20.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(label, style = type.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun OfflineBadge(onNavy: Boolean = false) {
    val text = if (onNavy) Sea else colors.onPrimaryContainer
    Row(
        Modifier.background(if (onNavy) Sea.copy(alpha = .09f) else colors.primaryContainer, CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Glyph(R.drawable.ic_shield_check, 16.dp, text)
        Text("Offline", color = text, style = type.labelMedium)
    }
}

@Composable
fun PageTitle(title: String, subtitle: String? = null, back: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (back != null) {
            IconButton(onClick = back) { Glyph(R.drawable.ic_arrow_left, description = "Back") }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = type.headlineMedium)
            if (subtitle != null) Text(subtitle, style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
fun ScrollPage(
    modifier: Modifier = Modifier,
    limit: Dp = 940.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val inset = if (maxWidth < 600.dp) 18.dp else 32.dp
        Column(
            Modifier.widthIn(max = limit).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(inset),
            verticalArrangement = Arrangement.spacedBy(20.dp), content = content,
        )
    }
}

@Composable
fun ErrorLine(text: String) {
    Row(
        Modifier.fillMaxWidth().background(colors.errorContainer, MaterialTheme.shapes.small).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph(R.drawable.ic_circle_alert, 18.dp, colors.onErrorContainer)
        Text(text, color = colors.onErrorContainer, style = type.bodyMedium)
    }
}

@Composable
fun EmptyPanel(
    title: String, detail: String, icon: Int = R.drawable.ic_book_user,
    action: String? = null, onClick: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Emblem(icon, 52.dp)
        Text(title, style = type.titleLarge, textAlign = TextAlign.Center)
        Text(detail, style = type.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) TextButton(onClick) { Text(action) }
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxWidth().padding(42.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
    }
}

@Composable
fun ReadError(retry: () -> Unit) = EmptyPanel(
    "Couldn’t load records", "Check local storage and try again.",
    R.drawable.ic_shield_alert, "Try again", retry,
)

@Composable
fun LabeledValue(label: String, value: String, icon: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Glyph(icon, 20.dp, colors.primary)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
            Text(value.ifBlank { "Not provided" }, style = type.bodyLarge)
        }
    }
}

@Composable
fun <T> Options(
    selected: T,
    values: List<T>,
    describe: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            { expanded = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, colors.outline),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (icon != null) {
                Glyph(icon, 18.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                describe(selected), Modifier.weight(1f), color = colors.onSurface,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Glyph(R.drawable.ic_chevron_down, 18.dp)
        }
        DropdownMenu(expanded, { expanded = false }) {
            values.forEach { value ->
                DropdownMenuItem(
                    text = { Text(describe(value)) },
                    onClick = { expanded = false; onSelect(value) },
                    trailingIcon = { if (value == selected) Glyph(R.drawable.ic_check, tint = colors.primary) },
                )
            }
        }
    }
}
