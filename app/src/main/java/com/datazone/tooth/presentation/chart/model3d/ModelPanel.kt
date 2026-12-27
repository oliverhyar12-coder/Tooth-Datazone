package com.datazone.tooth.presentation.chart.model3d

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.theme.BrandGold
import com.datazone.tooth.presentation.theme.BrandInk
import kotlin.math.roundToInt

@Stable
internal class ModelViewport {
    var enabled by mutableStateOf(false)
    var primary by mutableStateOf(false)
    var mode by mutableStateOf(ViewMode.BOTH)
    var camera by mutableStateOf(Camera())
    fun reset() {
        camera = Camera()
    }

    fun show(mode: ViewMode) {
        this.mode = mode
        reset()
    }

    fun reveal(focus: Tooth?) {
        if (focus == null) {
            if (mode == ViewMode.SINGLE) show(ViewMode.BOTH)
            return
        }
        primary = focus.primary
        if (mode == ViewMode.UPPER && !focus.upper || mode == ViewMode.LOWER && focus.upper) {
            show(if (focus.upper) ViewMode.UPPER else ViewMode.LOWER)
        }
    }
}

@Composable
internal fun ModelSwitch(viewport: ModelViewport) {
    Row(Modifier.clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant).selectableGroup()) {
        listOf(false, true).forEach { spatial ->
            val active = spatial == viewport.enabled
            Box(
                Modifier.size(48.dp).selectable(active, role = Role.Tab, onClick = { viewport.enabled = spatial })
                    .padding(3.dp).background(if (active) colors.primary else Color.Transparent, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (spatial) "3D" else "2D", color = if (active) colors.onPrimary else colors.onSurface,
                    style = type.labelLarge)
            }
        }
    }
}

@Composable
internal fun ModelZoom(viewport: ModelViewport) {
    val zoom by remember(viewport) { derivedStateOf { viewport.camera.zoom } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ viewport.camera = viewport.camera.move(.8f) }, enabled = zoom > 1f) {
            Glyph(R.drawable.ic_zoom_out, description = "Zoom out")
        }
        Text("${(zoom * 100).roundToInt()}%", style = type.labelMedium)
        IconButton({ viewport.camera = viewport.camera.move(1.25f) }, enabled = zoom < 4f) {
            Glyph(R.drawable.ic_zoom_in, description = "Zoom in")
        }
        IconButton(viewport::reset) {
            Glyph(R.drawable.ic_scan, description = "Reset 3D view")
        }
    }
}

@Composable
private fun RowScope.Choice(label: String, selected: Boolean, action: () -> Unit) {
    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
        .selectable(selected, role = Role.Tab, onClick = action), contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) BrandInk else Color.White, style = type.labelMedium,
            modifier = Modifier.background(if (selected) BrandGold else Color.Transparent, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

private val studio = Brush.radialGradient(listOf(Color(0xFF48505D), Color(0xFF252A32), Color(0xFF191C23)))

@Composable
internal fun ModelPanel(
    chart: Chart, viewport: ModelViewport, selection: Selection, select: (Int) -> Unit,
    clear: () -> Unit, inspect: () -> Unit, modifier: Modifier,
) {
    val front by remember(viewport) { derivedStateOf { viewport.camera.yaw == 0f } }
    val dentition = chart.exam.dentition
    val focus = selection.focused?.let(Tooth::require)
    LaunchedEffect(focus) { viewport.reveal(focus) }
    val primary = dentition == Dentition.PRIMARY || dentition == Dentition.MIXED && viewport.primary
    val view = if (viewport.mode == ViewMode.SINGLE && focus == null) ViewMode.BOTH else viewport.mode
    val sites = remember(chart, primary, view, if (view == ViewMode.SINGLE) focus else null) {
        chart.sites(primary, view, focus?.fdi)
    }
    Column(modifier.fillMaxWidth().background(studio), horizontalAlignment = Alignment.CenterHorizontally) {
        if (dentition == Dentition.MIXED) {
            Row(Modifier.widthIn(max = 400.dp).fillMaxWidth().selectableGroup()) {
                for (isPrimary in listOf(false, true)) {
                    Choice(if (isPrimary) "Primary  ·  20" else "Permanent  ·  32", primary == isPrimary) {
                        if (primary != isPrimary) {
                            if (!selection.multiple) clear()
                            viewport.primary = isPrimary
                            viewport.show(ViewMode.BOTH)
                        }
                    }
                }
            }
        }
        Row(Modifier.widthIn(max = 408.dp).fillMaxWidth().selectableGroup()) {
            for (option in ViewMode.entries) {
                Choice(option.title, view == option) {
                    if (option == ViewMode.SINGLE && focus == null) {
                        inspect()
                    } else {
                        if (focus != null && !selection.multiple &&
                            (option == ViewMode.UPPER && !focus.upper || option == ViewMode.LOWER && focus.upper)) clear()
                        if (option == ViewMode.SINGLE && focus != null) viewport.primary = focus.primary
                        viewport.show(option)
                    }
                }
            }
        }
        ModelCanvas(sites, view, viewport, selection.ids, select, Modifier.fillMaxWidth().weight(1f))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val caption = if (focus != null && sites.any { it.tooth == focus }) "FDI ${focus.fdi}  ·  ${focus.name}"
                else "Tap a tooth  ·  Drag to turn  ·  Pinch to zoom"
            Text(caption, style = type.labelLarge, color = BrandGold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (view == ViewMode.SINGLE) "Illustrative anatomy  ·  Drag to turn"
                else if (front) "Patient’s right on left  ·  Illustrative model"
                else "Rotated view  ·  Illustrative model", style = type.bodySmall, color = Color(0xFFE3E6EC))
        }
    }
}
