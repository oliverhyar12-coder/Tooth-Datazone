package com.datazone.tooth.presentation.components

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.datazone.tooth.R

object Glass {
    val gap = 14.dp
    val gutter = 18.dp
    val lift = 3.dp
    val blur = 18.dp
    const val motion = 220
    const val stiffness = 520f
}

val darkGlass: Boolean @Composable get() = colors.background.luminance() < .25f
val emerald: Color @Composable get() = if (darkGlass) Color(0xFF64E6BD) else Color(0xFF007653)
val coral: Color @Composable get() = if (darkGlass) Color(0xFFFFA198) else Color(0xFFB5383F)

@Composable
fun PremiumBackground(content: @Composable () -> Unit) {
    val dark = darkGlass
    val backdrop = remember(dark) {
        Brush.linearGradient(
            if (dark) listOf(Color(0xFF07192C), Color(0xFF0E3044), Color(0xFF101D36))
            else listOf(Color(0xFFD7EBFA), Color(0xFFECF5FA), Color(0xFFD5F4EE)),
        )
    }
    Box(Modifier.fillMaxSize().background(backdrop)) { content() }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: androidx.compose.ui.unit.Dp = Glass.gutter,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val tint = colors.surface
    val highlight = if (darkGlass) .19f else .94f
    val outline = colors.outlineVariant
    val border = remember(highlight, outline) {
        BorderStroke(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = highlight), outline.copy(.6f))))
    }
    val fill = remember(tint) {
        // The two previous fills used the same tint, so their alpha can be combined.
        val base = tint.copy(alpha = .62f)
        Brush.linearGradient(listOf(tint.copy(.8f).compositeOver(base), tint.copy(.22f).compositeOver(base)))
    }
    Surface(
        modifier.fillMaxWidth(), shape = shape, color = Color.Transparent,
        contentColor = colors.onSurface, shadowElevation = Glass.lift, border = border,
    ) {
        Column(
            Modifier.background(fill).padding(padding),
            verticalArrangement = Arrangement.spacedBy(Glass.gap),
            content = content,
        )
    }
}

@Composable
fun ExpandableCard(title: String, summary: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    GlassCard(Modifier.animateContentSize(spring(stiffness = Glass.stiffness)), padding = 14.dp) {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { expanded = !expanded }
            .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = type.titleMedium)
                Text(summary, color = colors.onSurfaceVariant, style = type.bodyMedium)
            }
            val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "details")
            Box(Modifier.graphicsLayer { rotationZ = angle }) {
                Glyph(R.drawable.ic_chevron_down, description = if (expanded) "Collapse" else "Expand")
            }
        }
        if (expanded) content()
    }
}

@Composable
fun GlassButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null,
    busy: Boolean = false, enabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) .965f else 1f, spring(stiffness = Glass.stiffness), label = "press")
    val shape = MaterialTheme.shapes.medium
    val gradient = if (darkGlass) listOf(Color(0xFF85F1DD), Color(0xFF5FCFE4))
        else listOf(Color(0xFF00796F), Color(0xFF005F73))
    Button(
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier.graphicsLayer { scaleX = size; scaleY = size }.heightIn(min = 50.dp)
            .clip(shape).background(Brush.linearGradient(gradient)),
        enabled = enabled && !busy, shape = shape, interactionSource = source,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent,
            disabledContainerColor = colors.surfaceVariant, contentColor = colors.onPrimary),
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        else if (icon != null) Glyph(icon, 20.dp)
        if (busy || icon != null) Spacer(Modifier.width(8.dp))
        Text(label, style = type.labelLarge)
    }
}

@Composable
fun LoadingSkeleton() {
    val opacity = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "loading").animateFloat(.48f, .90f,
            infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "skeleton")
    } else null
    Column(Modifier.fillMaxWidth().padding(20.dp).graphicsLayer { alpha = opacity?.value ?: .8f },
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(.44f, .94f, .7f).forEach {
            Spacer(Modifier.fillMaxWidth(it).height(16.dp).background(colors.outlineVariant, MaterialTheme.shapes.medium))
        }
    }
}

@Composable
private fun DialogBlur() {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    DisposableEffect(view, density) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (Build.VERSION.SDK_INT >= 31 && window != null && view.isHardwareAccelerated &&
            !context.getSystemService(ActivityManager::class.java).isLowRamDevice) {
            val manager = context.getSystemService(WindowManager::class.java)
            val radius = with(density) { Glass.blur.roundToPx() }
            val listener = java.util.function.Consumer<Boolean> { supported ->
                if (supported && ValueAnimator.areAnimatorsEnabled() &&
                    !context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = radius.coerceAtMost(48) }
                } else window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            }
            manager.addCrossWindowBlurEnabledListener(listener)
            onDispose { manager.removeCrossWindowBlurEnabledListener(listener) }
        } else onDispose {}
    }
}

@Composable
internal fun GlassDialog(
    title: String, dismiss: () -> Unit, action: String? = null, busy: Boolean = false,
    error: String? = null, confirm: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn, usePlatformDefaultWidth = false),
        onDismissRequest = { if (!busy) dismiss() },
    ) {
        DialogBlur()
        val focus = LocalFocusManager.current
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.widthIn(max = 540.dp).fillMaxWidth(),
                color = colors.surface.copy(.95f), contentColor = colors.onSurface,
                shape = MaterialTheme.shapes.extraLarge, border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, style = type.titleLarge, modifier = Modifier.padding(top = 4.dp))
                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(13.dp), content = content,
                    )
                    if (error != null) ErrorLine(error) else HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(dismiss, enabled = !busy) { Text(if (action == null) "Close" else "Cancel") }
                        if (action != null) {
                            Spacer(Modifier.width(10.dp))
                            Button({ focus.clearFocus(); confirm() }, enabled = !busy, shape = MaterialTheme.shapes.medium) {
                                Text(if (busy) "Saving…" else action)
                            }
                        }
                    }
                }
            }
        }
    }
}
