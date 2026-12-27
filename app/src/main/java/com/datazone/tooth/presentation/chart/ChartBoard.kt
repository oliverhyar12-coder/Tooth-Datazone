package com.datazone.tooth.presentation.chart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.display
import com.datazone.tooth.domain.chart.Chart
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.chart.model3d.*
import kotlin.math.roundToInt

@Composable
internal fun ChartBoard(
    state: DentalState, vm: DentalViewModel, viewport: ChartViewport, spatial: ModelViewport,
    choose: (Tool) -> Unit, modifier: Modifier,
) {
    val chart = state.chart ?: return
    val comparison = state.data?.comparison
    val showModel = comparison == null && spatial.enabled
    Surface(
        modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val roomy = maxWidth >= 520.dp
            val wide = maxWidth >= 440.dp && maxWidth > maxHeight * .74f
            Column(Modifier.fillMaxSize()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (comparison == null) ModelSwitch(spatial)
                    if (roomy || comparison != null) Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(if (comparison == null) chart.exam.dentition.label + if (roomy) " dentition" else ""
                            else "Comparison", style = type.titleMedium)
                        if (roomy && comparison == null) Text(
                            chart.exam.date.display() + "  ·  Exam #${chart.exam.id}", style = type.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    ZoomControls(viewport, if (showModel) spatial else null)
                }
                HorizontalDivider()
                if (showModel) {
                    ModelPanel(chart, spatial, state.selection, vm::select, vm::clearSelection,
                        { choose(Tool.INSPECT) }, Modifier.weight(1f))
                } else if (comparison == null) {
                    Diagram(null, chart, state, vm, viewport, Modifier.weight(1f))
                } else {
                    if (!wide) TextButton({ vm.show(chart.exam.id) }, Modifier.fillMaxWidth()) { Text("End comparison") }
                    if (wide) {
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            Diagram("Earlier", comparison, state, vm, viewport, Modifier.weight(1f))
                            VerticalDivider()
                            Diagram("Latest", chart, state, vm, viewport, Modifier.weight(1f))
                        }
                    } else {
                        Diagram("Earlier", comparison, state, vm, viewport, Modifier.weight(1f))
                        HorizontalDivider()
                        Diagram("Latest", chart, state, vm, viewport, Modifier.weight(1f))
                    }
                }
                HorizontalDivider()
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    TextButton({ choose(Tool.PICK) }, contentPadding = PaddingValues(5.dp)) {
                        Glyph(R.drawable.ic_list_checks, 18.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(if (roomy) "Select by FDI" else "FDI")
                    }
                    if (state.editable) {
                        FilterChip(state.selection.multiple, vm::toggleMultiple, label = {
                            Text(if (state.selection.multiple) "Selected (${state.selection.ids.size})" else "Multi-select")
                        })
                    }
                    TextButton({ choose(Tool.LEGEND) }, contentPadding = PaddingValues(5.dp)) {
                        Glyph(R.drawable.ic_info, 18.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("Legend")
                    }
                }
            }
        }
    }
}

@Composable
private fun Diagram(
    label: String?, chart: Chart, state: DentalState, vm: DentalViewModel, viewport: ChartViewport, modifier: Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (label != null) {
            Text("$label  ·  " + chart.exam.date.display() + "  ·  #${chart.exam.id}", style = type.labelLarge)
            Text(chart.exam.dentition.label, style = type.bodySmall)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Patient’s right", style = type.labelMedium, color = colors.onSurfaceVariant)
            Text("Patient’s left", style = type.labelMedium, color = colors.onSurfaceVariant)
        }
        Odontogram(chart, state.selection, viewport, vm::select, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun ZoomControls(chart: ChartViewport, model: ModelViewport?) {
    // Isolate the zoom label from camera rotation and pan updates.
    val zoom by remember(chart, model) { derivedStateOf { model?.camera?.zoom ?: chart.zoom } }
    fun adjust(factor: Float) {
        if (model != null) model.camera = model.camera.move(factor) else chart.update(factor)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ adjust(.8f) }, enabled = zoom > 1f) {
            Glyph(R.drawable.ic_zoom_out, description = "Zoom out")
        }
        Text("${(zoom * 100).roundToInt()}%", style = type.labelMedium)
        IconButton({ adjust(1.25f) }, enabled = zoom < 4f) {
            Glyph(R.drawable.ic_zoom_in, description = "Zoom in")
        }
        IconButton({ if (model != null) model.reset() else chart.reset() }) {
            Glyph(R.drawable.ic_scan, description = if (model != null) "Reset 3D view" else "Fit chart")
        }
    }
}
