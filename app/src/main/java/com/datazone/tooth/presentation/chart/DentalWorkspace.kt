package com.datazone.tooth.presentation.chart

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.display
import com.datazone.tooth.core.util.displayDate
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.patientNumber
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.chart.model3d.ModelViewport
import com.datazone.tooth.presentation.chart.model3d.ViewMode
import com.datazone.tooth.presentation.theme.ClinicLayout
import com.datazone.tooth.presentation.patients.Load
import com.datazone.tooth.presentation.theme.*

internal enum class Tool { CREATE, HISTORY, SAVE, PICK, INSPECT, LEGEND }

@Composable
fun DentalWorkspace(vm: DentalViewModel, startNew: Boolean, back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tool by remember { mutableStateOf(if (startNew) Tool.CREATE else null) }
    var form by remember { mutableStateOf<FormTarget?>(null) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun changeScreen(action: () -> Unit) {
        if (state.busy) return
        if (state.dirty) pending = action else action()
    }
    fun navigate(exam: Long, comparison: Long?) {
        tool = null
        changeScreen { vm.show(exam, comparison) }
    }
    fun newExam() {
        tool = null
        changeScreen { vm.clearError(); tool = Tool.CREATE }
    }
    fun closeTool() {
        tool = null
        vm.clearError()
    }
    BackHandler { changeScreen(back) }
    val data = state.data
    val spatial = remember(vm) { ModelViewport() }
    Column(Modifier.fillMaxSize()) {
        ChartHeader(state, { changeScreen(back) }, vm::undo, { tool = Tool.SAVE })
        val info = data?.patient?.info
        val alerts = remember(info?.alerts, info?.allergies) {
            buildList {
                info?.let {
                    if (it.alerts.isNotBlank()) add(it.alerts)
                    if (it.allergies.isNotBlank()) add("Allergies · ${it.allergies}")
                }
            }.joinToString(" · ")
        }
        if (alerts.isNotBlank()) {
            var show by remember { mutableStateOf(false) }
            TextButton({ show = true }, Modifier.fillMaxWidth()) {
                Glyph(R.drawable.ic_triangle_alert, 20.dp, colors.error)
                Text("Review alerts · $alerts", Modifier.weight(1f).padding(start = 8.dp), color = colors.error,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (show) GlassDialog("Alerts and allergies", { show = false }) { Text(alerts) }
        }
        if (state.error != null && tool == null) ErrorLine(checkNotNull(state.error))
        when {
            state.records == Load.Failed -> ReadError(vm::retry)
            data == null -> Loading()
            state.chart == null -> EmptyState(
                "No examinations yet", "Start an examination to record findings for this patient.",
                R.drawable.ic_stethoscope, if (data.patient.archived) null else "New exam", ::newExam,
            )
            else -> {
                val chart = checkNotNull(state.chart)
                val comparison = data.comparison
                val viewport = remember(chart.exam.id, comparison?.exam?.id) { ChartViewport() }
                val choose: (Tool) -> Unit = { tool = it }
                val edit: (FormTarget) -> Unit = { form = it }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth
                    // A wide but shallow split-screen window still needs a scrollable chart.
                    if (width >= ClinicLayout.chartWorkspaceBreakpoint && maxHeight >= 380.dp) {
                        Row(Modifier.fillMaxSize()) {
                            Surface(Modifier.width((width * .175f).coerceIn(192.dp, 248.dp)).fillMaxHeight(),
                                color = colors.surfaceContainerHigh) {
                                ExamControls(data, ::newExam, ::navigate)
                            }
                            VerticalDivider()
                            Column(Modifier.weight(1f).fillMaxHeight().padding(if (width > 1080.dp) 16.dp else 8.dp)) {
                                ChartBoard(state, vm, viewport, spatial, choose, Modifier.weight(1f))
                            }
                            VerticalDivider()
                            Surface(Modifier.width((width * .25f).coerceIn(274.dp, 360.dp)).fillMaxHeight()) {
                                key(state.selection.focused, comparison?.exam?.id) {
                                    Box(Modifier.verticalScroll(rememberScrollState())) { ToothDetails(state, vm, edit, spatial.enabled && comparison == null) }
                                }
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton({ tool = Tool.HISTORY }, Modifier.weight(1f)) {
                                    Glyph(R.drawable.ic_history, 18.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(chart.exam.date.display() + "  ·  #" + chart.exam.id)
                                    Glyph(R.drawable.ic_chevron_down, 18.dp)
                                }
                                if (!data.patient.archived) TextButton(::newExam) {
                                    Glyph(R.drawable.ic_plus, 18.dp)
                                    Spacer(Modifier.width(5.dp))
                                    Text("New exam")
                                }
                            }
                            val height = width.coerceAtMost(545.dp) * (if (comparison != null) 1.9f else 1f) +
                                (if (spatial.enabled && comparison == null) 72.dp else 0.dp) +
                                (if (width < 350.dp || LocalDensity.current.fontScale > 1.25f)
                                    100.dp else 0.dp)
                            ChartBoard(state, vm, viewport, spatial, choose, Modifier.height(height + 144.dp).padding(horizontal = 8.dp))
                            Surface(Modifier.fillMaxWidth().padding(top = 8.dp)) { ToothDetails(state, vm, edit, spatial.enabled && comparison == null) }
                        }
                    }
                }
            }
        }
    }
    pending?.let { action ->
        DiscardConfirmation({ pending = null }) { pending = null; vm.discard(); action() }
    }
    if (data == null) return
    form?.let { FindingDialog(it, vm) { form = null } }
    when (tool) {
        Tool.CREATE -> if (!data.patient.archived) NewExamDialog(data.patient, vm, state, ::closeTool)
        Tool.HISTORY -> GlassDialog("Examination history", ::closeTool) {
            ExamList(data, ::navigate)
        }
        Tool.LEGEND -> LegendDialog(::closeTool)
        Tool.PICK, Tool.INSPECT -> ToothPicker(state, vm, ::closeTool) {
            if (tool == Tool.INSPECT) {
                spatial.show(ViewMode.SINGLE)
                closeTool()
            }
        }
        Tool.SAVE -> state.draft?.let { draft ->
            GlassDialog("Save chart changes?", ::closeTool, "Save changes", confirm = {
                tool = null
                vm.save()
            }) {
                Text(data.patient.info.name + "  ·  " + patientNumber(data.patient.id), style = type.titleMedium)
                Text("Exam #${draft.base.exam.id}  ·  " + draft.base.exam.date.display())
                if (data.exams.first().id != draft.base.exam.id) ErrorLine("You are revising an earlier examination.")
                draft.changes.forEach { change ->
                    HorizontalDivider()
                    Text("FDI ${change.fdi}  ·  " + change.kind.label, style = type.labelLarge)
                    change.finding?.let {
                        Text(it.type.label + "  ·  " + it.label + "  ·  " + it.site)
                        if (it.attention) Text("Flagged for attention", color = colors.error)
                        if (it.notes.isNotBlank()) Text(it.notes, style = type.bodyMedium)
                    }
                    if (change.reason.isNotBlank()) Text("Reason  ·  " + change.reason)
                }
            }
        }
        null -> Unit
    }
}

@Composable
private fun ChartHeader(state: DentalState, back: () -> Unit, undo: () -> Unit, save: () -> Unit) {
    val patient = state.data?.patient
    Surface(color = BrandInk, contentColor = androidx.compose.ui.graphics.Color.White) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 720.dp
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (wide) 16.dp else 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 2.dp),
            ) {
                IconButton(back, enabled = !state.busy) { Glyph(R.drawable.ic_arrow_left, description = "Back to patient") }
                if (wide) {
                    Glyph(R.drawable.tooth, 34.dp, androidx.compose.ui.graphics.Color.Unspecified)
                    Text("Dental chart", style = type.titleLarge)
                    VerticalDivider(Modifier.height(34.dp).padding(horizontal = 7.dp), color = BrandMuted.copy(alpha = .4f))
                }
                Column(Modifier.weight(1f)) {
                    Text(patient?.info?.name ?: "Dental chart", style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (patient != null) Text(
                        patientNumber(patient.id) + if (wide) "   ·   Born " + patient.info.birthDate.displayDate() else "",
                        style = type.bodySmall, color = BrandMuted,
                    )
                }
                val status = when {
                    state.busy -> "Saving…"
                    state.dirty -> "${state.draft!!.pending.size} unsaved"
                    patient?.archived == true -> "Archived"
                    state.data?.comparison != null -> "Comparing"
                    state.chart != null -> if (wide) "Saved on device" else "Saved"
                    else -> ""
                }
                Text(status, color = BrandGold, style = type.labelMedium)
                if (state.steps.isNotEmpty()) IconButton(undo, enabled = !state.busy) {
                    Glyph(R.drawable.ic_undo_2, description = "Undo")
                }
                if (state.dirty) {
                    Button(save, enabled = state.editable, shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = BrandInk)) {
                        if (wide) {
                            Glyph(R.drawable.ic_save, 18.dp)
                            Spacer(Modifier.width(7.dp))
                        }
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamControls(data: Workstation, create: () -> Unit, navigate: (Long, Long?) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Examinations", style = type.titleLarge)
        if (!data.patient.archived) PrimaryAction("New exam", create, Modifier.fillMaxWidth(), R.drawable.ic_plus)
        ExamList(data, navigate)
    }
}

@Composable
private fun ColumnScope.ExamList(data: Workstation, navigate: (Long, Long?) -> Unit) {
    val exam = data.saved?.exam ?: return
    val latest = data.exams.first()
    val compare = data.comparison
    if (data.exams.size > 1) {
        OutlinedButton(
            {
                if (compare != null) navigate(latest.id, null)
                else navigate(latest.id, if (latest.id == exam.id) data.exams[1].id else exam.id)
            },
            Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(8.dp),
        ) {
            Glyph(R.drawable.ic_columns_2, 17.dp)
            Spacer(Modifier.width(6.dp))
            Text(when {
                compare != null -> "End comparison"
                exam == latest -> "Compare previous"
                else -> "Compare latest"
            }, style = type.labelLarge)
        }
    }
    if (exam.note.isNotBlank()) {
        Text("Examination note", style = type.labelMedium, color = colors.onSurfaceVariant)
        Text(exam.note, style = type.bodyMedium)
    }
    HorizontalDivider()
    data.exams.forEach { item ->
        val selected = exam.id == item.id || item.id == compare?.exam?.id
        val bg = if (selected) colors.primaryContainer else colors.surface
        Column(
            Modifier.fillMaxWidth().background(bg, MaterialTheme.shapes.medium)
                .selectable(selected, onClick = { navigate(item.id, null) }).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(if (item.id == latest.id) "Latest  ·  #${item.id}" else "Exam #${item.id}",
                color = colors.primary, style = type.labelMedium)
            Text(item.date.display(), style = type.titleMedium)
            Text(item.dentition.label, style = type.bodyMedium)
            Text(if (item.count == 1) "1 finding" else "${item.count} findings", style = type.bodySmall)
            if (item.attention.isNotEmpty()) Text("Flagged  ·  " + item.attention.joinToString(),
                style = type.bodySmall, color = colors.error)
        }
    }
}

@Composable
private fun ToothPicker(state: DentalState, vm: DentalViewModel, close: () -> Unit, picked: () -> Unit) {
    val chart = state.chart ?: return
    GlassDialog("Select by FDI", close) {
        val mode = state.data?.comparison?.let {
            if (it.exam.dentition != chart.exam.dentition) Dentition.MIXED else chart.exam.dentition
        } ?: chart.exam.dentition
        for ((quadrant, teeth) in mode.teeth.groupBy { it.quadrant }) {
            val sample = teeth.first()
            Text((if (sample.upper) "Upper " else "Lower ") + (if (sample.right) "right" else "left") +
                if (quadrant > 4) "  ·  Primary" else "  ·  Permanent", style = type.labelLarge)
            FlowRow {
                teeth.forEach { tooth ->
                    FilterChip(tooth.fdi in state.selection.ids, {
                        vm.select(tooth.fdi)
                        picked()
                        if (!state.selection.multiple) close()
                    }, label = { Text(tooth.fdi.toString()) }, modifier = Modifier.widthIn(min = 52.dp).padding(end = 4.dp))
                }
            }
        }
    }
}
