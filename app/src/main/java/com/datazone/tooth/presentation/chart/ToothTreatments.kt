package com.datazone.tooth.presentation.chart

import com.datazone.tooth.data.repository.PlannedSite
import com.datazone.tooth.domain.finance.Tender
import com.datazone.tooth.domain.patientNumber
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datazone.tooth.core.util.display
import com.datazone.tooth.core.util.displayTimestamp
import com.datazone.tooth.data.database.CareItem
import com.datazone.tooth.domain.Stage
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import com.datazone.tooth.presentation.patients.CareDialog
import com.datazone.tooth.presentation.patients.label

@Composable
internal fun ToothTreatments(exam: Exam, fdi: Int, editable: Boolean, dirty: Boolean) = key(exam.id, fdi) {
    val care = LocalFinance.current.repo.care
    val patient = exam.patientId
    var creating by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf<Pair<CareItem, Stage>?>(null) }
    HorizontalDivider()
    Text("Treatment plan", style = type.titleMedium)
    if (editable && !dirty) {
        OutlinedButton({ creating = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Plan treatment") }
    } else if (dirty) Text("Save or undo chart changes first.", style = type.bodyMedium)
    Live(patient, fdi, read = { care.pending(patient, fdi) }) { plans ->
        if (plans.isEmpty()) Text("No open treatments for FDI $fdi.", style = type.bodySmall)
        plans.forEach { item ->
            GlassCard(padding = 12.dp) {
                Text(item.label(), style = type.titleMedium)
                Text(item.step.stage.label + " · " + item.step.recordedAt.displayTimestamp(), color = colors.primary,
                    style = type.labelLarge)
                if (item.step.notes.isNotEmpty()) Text(item.step.notes)
                if (editable && !dirty && item.permitsExam(exam.date.toString(), exam.id)) {
                    FlowRow {
                        Stage.entries.filter(item.step.stage::accepts).forEach { stage ->
                            TextButton({ move = item to stage }) {
                                Text(when (stage) {
                                    Stage.SCHEDULED -> "Schedule"
                                    Stage.HOLD -> "Put on hold"
                                    Stage.ONGOING -> if (item.step.stage == Stage.HOLD) "Resume" else "Start"
                                    Stage.COMPLETED -> "Complete"
                                    else -> "Cancel plan"
                                })
                            }
                        }
                    }
                } else if (editable && !dirty) {
                    Text("Open exam #${item.examId} or a later visit to update this plan.", style = type.bodySmall)
                }
            }
        }
    }
    if (creating) {
        var procedure by remember { mutableStateOf(Condition.FILLING) }
        var faces by remember { mutableStateOf(emptySet<Face>()) }
        var notes by remember { mutableStateOf("") }
        CareDialog("Plan treatment · FDI $fdi", "Save plan", { creating = false }, {
            care.plan(patient, exam.id, fdi, procedure, faces, notes)
        }) {
            Text(Tooth.require(fdi).name, style = type.titleMedium)
            Options(procedure, Condition.entries.filter(Condition::canRecordProcedure),
                { it.labelFor(RecordType.COMPLETED) }, { procedure = it; faces = emptySet() })
            if (procedure.supportsFaces) FacePicker(Selection(setOf(fdi)), faces) { faces = it }
            GlassTextField("Plan notes", notes, { notes = it }, lines = 3)
            Text("Planning does not record a completed procedure or create a charge.", style = type.bodyMedium)
        }
    }
    move?.let { (row, next) ->
        val end = next == Stage.CANCELLED
        var reason by remember { mutableStateOf(if (end) "" else row.step.notes) }
        CareDialog("${next.label} · FDI $fdi", "Confirm", { move = null }, {
            care.advance(patient, row.step.id, next, reason, exam)
        }) {
            Text(row.label())
            if (next == Stage.COMPLETED) {
                Text("Record this procedure on exam #${exam.id} dated ${exam.date.display()}? Confirm the exam date matches the visit. Billing remains separate.")
            }
            GlassTextField(if (end) "Cancellation reason" else "Progress notes", reason, { reason = it }, lines = 3)
        }
    }
}

@Composable
internal fun GroupPlanner(exam: Exam, teeth: Set<Int>) = key(exam.id, teeth) {
    val vm = LocalFinance.current
    var show by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<Long?>(null) }
    saved?.let { Text("Plan #$it saved · open the patient overview for estimates", color = colors.primary) }
    OutlinedButton({ show = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Plan treatment · ${teeth.size} teeth")
    }
    if (show) {
        val snapshot = remember { exam }
        val sites = remember { teeth.sorted().map { PlannedSite(it) }.toMutableStateList() }
        var currency by remember { mutableStateOf(Tender.USD) }
        var start by remember { mutableStateOf("") }
        CareDialog("Multi-tooth treatment plan", "Save plan", { show = false }, {
            saved = vm.repo.planning.create(snapshot, sites.toList(), currency, start.ifBlank { null })
        }) {
            Text("Exam #${exam.id} · ${exam.date} · ${patientNumber(exam.patientId)}")
            Options(currency, Tender.entries, { it.name }, { next ->
                if (currency != next) {
                    currency = next
                    sites.indices.forEach { sites[it] = sites[it].copy(estimate = "") }
                }
            })
            DateField("Start date (optional)", start, true) { start = it }
            sites.forEachIndexed { index, site ->
                HorizontalDivider()
                Text("FDI ${site.fdi} · ${Tooth.require(site.fdi).name}", style = type.titleMedium)
                Options(site.procedure, Condition.entries.filter { it.canRecordProcedure },
                    { it.labelFor(RecordType.COMPLETED) }, {
                        sites[index] = site.copy(procedure = it, faces = emptySet())
                    })
                if (site.procedure.supportsFaces) FacePicker(Selection(setOf(site.fdi)), site.faces) {
                    sites[index] = site.copy(faces = it)
                }
                GlassTextField("Description", site.description, { sites[index] = site.copy(description = it) })
                GlassTextField("Estimate · $currency", site.estimate, { sites[index] = site.copy(estimate = it) })
                FlowRow {
                    TextButton({ sites.add(index + 1, PlannedSite(site.fdi)) }) { Text("Add procedure · ${site.fdi}") }
                    if (sites.count { it.fdi == site.fdi } > 1) {
                        TextButton({ sites.removeAt(index) }) { Text("Remove procedure") }
                    }
                }
            }
        }
    }
}
