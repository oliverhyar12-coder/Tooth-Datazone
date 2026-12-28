package com.datazone.tooth.presentation.chart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.datazone.tooth.R
import com.datazone.tooth.core.util.display
import com.datazone.tooth.domain.Patient
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.patientNumber
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate

@Composable
internal fun DiscardConfirmation(stay: () -> Unit, leave: () -> Unit) {
    GlassDialog("Discard unsaved changes?", stay, "Discard", confirm = leave) {
        Text("Your unsaved chart changes will be lost. Saved examination history will be kept.")
    }
}

@Composable
internal fun NewExamDialog(patient: Patient, vm: DentalViewModel, state: DentalState, close: () -> Unit) {
    val initial = remember { LocalDate.now().toString() }
    var date by remember { mutableStateOf(initial) }
    var mode by remember { mutableStateOf<Dentition?>(null) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var calendar by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    fun dismiss() {
        if (mode != null || date != initial || note.isNotEmpty()) discard = true else close()
    }
    GlassDialog("New examination", ::dismiss, "Create exam", state.busy, error = error ?: state.error, confirm = {
        val value = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
        error = when {
            value == null -> "Enter a real date in YYYY-MM-DD format."
            mode == null -> "Select the dentition for this examination."
            note.length > 4000 -> "Use up to 4,000 characters for the examination note."
            else -> examDateError(value, LocalDate.parse(patient.info.birthDate))
        }
        if (value != null && error == null) vm.create(value, checkNotNull(mode), note, close)
    }) {
        Text(patient.info.name + "  ·  " + patientNumber(patient.id), style = type.titleMedium)
        GlassTextField("Examination date", date, { date = it }, keyboard = KeyboardType.Ascii, hint = "YYYY-MM-DD",
            trailing = {
                IconButton({ calendar = true }) { Glyph(R.drawable.ic_calendar_days, description = "Choose examination date") }
            })
        Text("Dentition", style = type.titleMedium)
        Column {
            Dentition.entries.forEach { choice ->
                Row(
                    Modifier.fillMaxWidth().selectable(mode == choice, onClick = { mode = choice },
                        role = Role.RadioButton).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(mode == choice, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(choice.label, Modifier.weight(1f))
                    Text(if (choice == Dentition.MIXED) "Both sets" else "${choice.teeth.size} teeth", style = type.bodySmall)
                }
            }
        }
        Text("Each chart starts unassessed. Earlier exams stay in history.", style = type.bodyMedium)
        GlassTextField("Examination note (optional)", note, { note = it }, lines = 2)
    }
    if (calendar) ClinicalDatePicker(date, { calendar = false }) { date = it; calendar = false }
    if (discard) DiscardConfirmation({ discard = false }, close)
}

internal data class FormTarget(
    val chart: Chart, val ids: Set<Int>, val kind: ChangeKind, val original: Revision? = null,
    val positionOnly: Boolean = false,
)

@Composable
internal fun FindingDialog(target: FormTarget, vm: DentalViewModel, close: () -> Unit) {
    val original = target.original
    val initial = original?.finding
    val invalidate = target.kind == ChangeKind.INVALIDATE
    val removal = invalidate && original!!.id < 0
    val selected = Selection(target.ids)
    var condition by remember { mutableStateOf(initial?.condition) }
    var faces by remember { mutableStateOf(initial?.faces.orEmpty()) }
    var procedure by remember { mutableStateOf(initial?.type == RecordType.COMPLETED) }
    var attention by remember { mutableStateOf(initial?.attention == true) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf(false) }
    fun value() = condition?.let {
        Finding(it, faces, if (procedure) RecordType.COMPLETED else RecordType.OBSERVED, notes.trim(), attention)
    }
    fun dismiss() {
        if (reason.isNotEmpty() || value() != initial || notes != initial?.notes.orEmpty() ||
            attention != (initial?.attention == true)) discard = true else close()
    }
    val title = when (target.kind) {
        ChangeKind.ADD -> if (target.positionOnly) "Tooth position" else "Add finding"
        ChangeKind.EDIT -> "Edit finding"
        ChangeKind.CORRECT -> "Correct finding"
        ChangeKind.INVALIDATE -> if (removal) "Remove draft?" else "Invalidate finding?"
    }
    val action = when {
        removal -> "Remove"
        invalidate -> "Invalidate"
        target.ids.size > 1 -> "Apply to ${target.ids.size} teeth"
        else -> "Apply finding"
    }
    GlassDialog(title, ::dismiss, action, error = error, confirm = {
        val next = if (invalidate) null else value()
        error = if (!invalidate && next == null) "Select a condition." else {
            vm.apply(target.chart, target.ids, original, target.kind, next, reason)
        }
        if (error == null) close()
    }) {
        Text("FDI " + target.ids.joinToString() + "  ·  " + target.chart.exam.date.display(), style = type.titleMedium)
        if (invalidate) {
            Text(checkNotNull(initial).label + "  ·  " + initial.site)
            if (!removal) Text("After saving, this finding will appear only in the change history.")
        } else {
            if (target.positionOnly || condition?.axis != null) {
                Text("Record an observed direction. The 3D model illustrates the direction only. It cannot measure angles.",
                    style = type.bodyMedium)
            }
            Text(if (target.positionOnly) "Direction" else "Condition", style = type.labelLarge)
            val choices = if (target.positionOnly) Condition.entries.filter { it.axis != null } else Condition.entries
            Options(condition, choices, { it?.label ?: "Select a condition" }, {
                condition = it
                if (it?.supportsFaces != true) faces = emptySet()
                if (it?.canRecordProcedure != true) procedure = false
            })
            if (condition?.canRecordProcedure == true) {
                Options(if (procedure) RecordType.COMPLETED else RecordType.OBSERVED,
                    RecordType.entries, RecordType::label, { procedure = it == RecordType.COMPLETED })
            } else if (condition != null) Text("Observed", style = type.labelLarge, color = colors.primary)
            if (condition?.supportsFaces == true) {
                FacePicker(selected, faces) { faces = it }
            } else if (condition != null) Text("Whole tooth", style = type.bodyMedium)
            Row(
                Modifier.fillMaxWidth().toggleable(attention, role = Role.Checkbox, onValueChange = { attention = it })
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(attention, onCheckedChange = null)
                Spacer(Modifier.width(12.dp))
                Text("Flag for clinical attention")
            }
            GlassTextField("Clinical notes", notes, { notes = it }, lines = 3)
        }
        if (!removal && target.kind in setOf(ChangeKind.CORRECT, ChangeKind.INVALIDATE)) {
            GlassTextField("Reason for change", reason, { reason = it }, lines = 2)
        }
    }
    if (discard) DiscardConfirmation({ discard = false }, close)
}

@Composable
internal fun ConditionBadge(condition: Condition) {
    Box(Modifier.size(32.dp).background(condition.ink(), MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center) {
        Text(condition.code, color = Color.White, style = type.labelMedium)
    }
}

@Composable
internal fun LegendDialog(close: () -> Unit) {
    GlassDialog("Chart legend", close) {
        Text("Plain teeth are unassessed. Codes identify findings. A plus after a code indicates more findings. A red ! marks a dentist’s attention flag. A check mark indicates at least one completed procedure.")
        Text("Select a tooth for surface codes, notes and the status of each entry. Observed findings and completed procedures are labelled separately.")
        Text("3D uses illustrative anatomy. Gold marks your selection. An × marks a missing or extracted tooth without a recorded replacement. Tap Tooth to inspect one position. Drag to rotate, pinch to zoom and slide two fingers to pan.")
        Condition.entries.forEach { condition ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ConditionBadge(condition)
                Text(condition.label)
            }
        }
    }
}
