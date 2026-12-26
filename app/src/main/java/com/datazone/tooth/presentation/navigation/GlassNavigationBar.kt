package com.datazone.tooth.presentation.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datazone.tooth.presentation.components.Glass
import com.datazone.tooth.presentation.components.Glyph
import com.datazone.tooth.presentation.components.darkGlass
import com.datazone.tooth.presentation.components.colors
import com.datazone.tooth.presentation.components.type
import kotlin.math.roundToInt

@Composable
internal fun GlassNavigationBar(selected: Section, go: (Section) -> Unit) {
    val sections = Section.entries
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentSelection by rememberUpdatedState(selected.ordinal)
    val onSelect by rememberUpdatedState(go)
    val position = remember { Animatable(selected.ordinal.toFloat()) }
    var preview by remember { mutableFloatStateOf(selected.ordinal.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var settlingFrom by remember { mutableStateOf<Float?>(null) }
    var completedDrags by remember { mutableIntStateOf(0) }
    val glassColor = colors.primaryContainer
    val light = !darkGlass

    LaunchedEffect(selected, dragging, completedDrags) {
        if (!dragging) {
            settlingFrom?.let {
                position.snapTo(it)
                settlingFrom = null
            }
            position.animateTo(selected.ordinal.toFloat(), spring(Spring.DampingRatioNoBouncy, Glass.stiffness))
        }
    }

    Surface(
        Modifier.padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surface.copy(alpha = .88f),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (light) .86f else .18f)),
    ) {
        Row(
            Modifier.padding(5.dp)
                .testTag("glass-navigation")
                .selectableGroup()
                .pointerInput(rtl) {
                    var dragStart = 0
                    var displacement = 0f
                    val direction = if (rtl) -1 else 1
                    fun settle() {
                        settlingFrom = preview
                        dragging = false
                        completedDrags++
                    }

                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragStart = currentSelection
                            displacement = 0f
                            preview = dragStart.toFloat()
                            dragging = true
                        },
                        onHorizontalDrag = { _, pixels ->
                            val slotWidth = size.width.toFloat() / sections.size
                            if (slotWidth > 0f) {
                                displacement += direction * pixels / slotWidth
                                preview = (dragStart + displacement).coerceIn(0f, sections.lastIndex.toFloat())
                            }
                        },
                        onDragEnd = {
                            val destination = preview.roundToInt()
                            settle()
                            if (destination != currentSelection) onSelect(sections[destination])
                        },
                        onDragCancel = { settle() },
                    )
                }
                .drawWithCache {
                    val slotWidth = size.width / sections.size
                    val inset = 2.dp.toPx()
                    val width = (slotWidth - inset * 2).coerceAtLeast(0f)
                    val height = (size.height - inset * 2).coerceAtLeast(0f)
                    val bounds = Size(width, height)
                    val corners = CornerRadius(18.dp.toPx())
                    val fill = Brush.verticalGradient(
                        colors = listOf(
                            glassColor.copy(alpha = if (light) .76f else .98f),
                            glassColor.copy(alpha = if (light) .98f else .72f),
                        ),
                        endY = height.coerceAtLeast(1f),
                    )
                    val reflection = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (light) .88f else .34f),
                            Color.White.copy(alpha = .08f),
                        ),
                        endY = height.coerceAtLeast(1f),
                    )
                    val outline = Stroke(width = 1.dp.toPx())

                    // Read pointer and spring values in drawing so the tab row keeps its measured layout.
                    onDrawBehind {
                        val index = if (dragging || settlingFrom != null) preview else position.value
                        val visualIndex = if (rtl) sections.lastIndex - index else index
                        translate(left = slotWidth * visualIndex + inset, top = inset) {
                            drawRoundRect(fill, size = bounds, cornerRadius = corners)
                            drawRoundRect(reflection, topLeft = Offset.Zero, size = bounds,
                                cornerRadius = corners, style = outline)
                        }
                    }
                },
        ) {
            sections.forEach { item ->
                val active = selected == item
                val tint by animateColorAsState(
                    if (active) colors.primary else colors.onSurfaceVariant,
                    label = "Navigation label color",
                )
                Column(
                    Modifier.weight(1f)
                        .clip(MaterialTheme.shapes.large)
                        .selectable(active, role = Role.Tab) { if (!active) go(item) }
                        .heightIn(min = 58.dp)
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Glyph(item.icon, 21.dp, tint)
                    Text(
                        if (item == Section.HOME) "Home" else item.label,
                        color = tint,
                        style = type.labelMedium.copy(fontSize = 11.sp),
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
