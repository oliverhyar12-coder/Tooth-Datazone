package com.datazone.tooth.presentation.patients

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datazone.tooth.core.util.displayTimestamp
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.Patient
import com.datazone.tooth.domain.patientNumber
import com.datazone.tooth.domain.finance.VisitStatus
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import java.time.LocalDate

@Composable
internal fun Recalls(patient: Patient) = key(patient.id) {
    val plans = LocalFinance.current.repo.planning
    ExpandableCard("Recalls and follow-up", "Checkups, post-op reviews and unfinished care") {
        var add by remember { mutableStateOf(false) }
        var limit by remember { mutableIntStateOf(12) }
        if (!patient.archived) OutlinedButton({ add = true }) { Text("Add recall") }
        if (add) RecallEditor(patient, null) { add = false }
        Live(patient.id, limit, read = { plans.recalls(patient.id, limit + 1) }) { history ->
            if (history.isEmpty()) Text("No recalls recorded.")
            history.take(limit).forEach { row ->
                key(row.recall.id) { RecallDetails(patient, row) }
            }
            if (history.size > limit) TextButton({ limit += 12 }) { Text("Earlier recalls") }
        }
    }
}

@Composable
private fun RecallDetails(patient: Patient, row: RecallRow) {
    val record = row.recall
    val status = if (row.replaced) "Previous" else record.recallState.name.lowercase().replaceFirstChar(Char::uppercase)
    HorizontalDivider()
    Text("${record.reasonType.label} · ${record.due}", style = type.titleMedium)
    Text("#${record.id} · $status · ${record.recordedAt.displayTimestamp()}", style = type.bodySmall)
    record.previousId?.let { Text("Updates recall #$it", style = type.bodySmall) }
    if (record.notes.isNotBlank()) Text(record.notes)
    if (!patient.archived && !row.replaced && record.recallState == RecallState.OPEN) {
        var action by remember { mutableStateOf<RecallState?>(null) }
        FlowRow {
            TextButton({ action = RecallState.OPEN }) { Text("Reschedule") }
            TextButton({ action = RecallState.COMPLETED }) { Text("Complete") }
            TextButton({ action = RecallState.CANCELLED }) { Text("Cancel recall") }
        }
        action?.let { RecallEditor(patient, record, it) { action = null } }
    }
}

@Composable
private fun RecallEditor(patient: Patient, previous: Recall?, state: RecallState = RecallState.OPEN, close: () -> Unit) {
    val vm = LocalFinance.current
    var reason by remember { mutableStateOf(previous?.reasonType ?: RecallReason.CHECKUP) }
    var due by remember { mutableStateOf(previous?.due ?: LocalDate.now().toString()) }
    var note by remember { mutableStateOf(previous?.notes.orEmpty()) }
    val title = when (state) {
        RecallState.COMPLETED -> "Complete recall?"
        RecallState.CANCELLED -> "Cancel recall?"
        RecallState.OPEN -> if (previous == null) "New recall" else "Reschedule recall"
    }
    CareDialog(title, if (state == RecallState.OPEN) "Save recall" else "Confirm", close, {
        vm.repo.planning.recall(patient.id, reason, due, note, previous?.id, state)
        vm.notice = "Recall saved"
    }) {
        Text("${patient.info.name} · ${patientNumber(patient.id)}")
        if (previous == null) Options(reason, RecallReason.entries, { it.label }, { reason = it })
        else Text(reason.label)
        if (state == RecallState.OPEN) DateField("Due date", due, true) { due = it }
        else Text("Due $due")
        GlassTextField("Follow-up note", note, { note = it }, lines = 3)
    }
}

@Composable
internal fun Worklist(today: LocalDate, view: (Long, Boolean) -> Unit) {
    val vm = LocalFinance.current
    var selected by remember(today) { mutableStateOf<DueItem?>(null) }
    GlassCard {
        Text("Today’s worklist", style = type.titleLarge)
        Live(today, read = { vm.repo.planning.due(today) }) { all ->
            Split({
                Live(today, read = { vm.repo.care.calendar(today..today) }) { slots ->
                    val booked = slots.filter { it.visit.status == VisitStatus.BOOKED }
                    Text("Booked visits · ${booked.size}", style = type.titleMedium)
                    if (booked.isEmpty()) Text("No visits booked for today.")
                    booked.forEach { BookingRow(it) }
                }
            }, {
                val (current, late) = all.partition { it.due == today.toString() }
                DueRows("Due today", current) { selected = it }
                DueRows("Overdue", late) { selected = it }
            })
        }
    }
    selected?.let { item ->
        GlassDialog(item.name, { selected = null }) {
            Text(patientNumber(item.patientId) + " · " + item.due)
            Live(item.patientId, read = { vm.patients.find(item.patientId) }) { patient ->
                if (patient == null || patient.archived) Text("Patient unavailable.")
                else {
                    when (item.source) {
                        "REVIEW" -> ReviewBanner(patient, true, today)
                        "PLAN" -> Live(patient.id, read = { vm.repo.clinical.courses(patient.id) }) { courses ->
                            courses.find { it.id == item.reference }?.let { plan ->
                                Text("#${plan.id} · ${plan.current.label()} · ${plan.current.step.stage.label}")
                                PlanDetails(patient, plan)
                            } ?: Text("Plan unavailable.")
                        }
                        "RECALL" -> Live(item.reference, read = { vm.repo.planning.currentRecall(patient.id, item.reference) }) { row ->
                            if (row == null) Text("Recall updated. Check the patient history.")
                            else RecallDetails(patient, RecallRow(row, false))
                        }
                    }
                    OutlinedButton({ selected = null; view(patient.id, false) }) { Text("Open patient") }
                }
            }
        }
    }
}

@Composable
private fun DueRows(title: String, rows: List<DueItem>, open: (DueItem) -> Unit) {
    var limit by remember { mutableIntStateOf(6) }
    Text("$title · ${rows.size}", style = type.titleMedium)
    if (rows.isEmpty()) Text("No tasks", color = colors.onSurfaceVariant)
    rows.take(limit).forEach { item ->
        val label = if (item.source == "RECALL") RecallReason.valueOf(item.label).label else item.label.replace('_', ' ')
        TextButton({ open(item) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Text("${item.name} · ${patientNumber(item.patientId)}", style = type.titleSmall)
                Text("$label · ${item.due}", style = type.bodyMedium, color = colors.onSurface)
            }
        }
    }
    if (rows.size > limit) TextButton({ limit += 12 }) { Text("More tasks") }
}
