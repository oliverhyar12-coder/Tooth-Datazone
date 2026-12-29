package com.datazone.tooth.presentation.patients

import androidx.compose.ui.platform.LocalContext
import com.datazone.tooth.domain.finance.EntryKind
import java.io.ByteArrayOutputStream
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.RecordType
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

import com.datazone.tooth.domain.finance.Tender
import com.datazone.tooth.data.repository.Course
import java.time.LocalDate

@Composable
internal fun ReviewBanner(patient: Patient, medical: Boolean, today: LocalDate) = key(patient.id, patient.modifiedAt) {
    val repo = LocalFinance.current.repo.clinical
    Live(patient.id, read = { repo.review(patient.id) }) { last ->
        val current = last?.takeIf { it.patientVersion == patient.modifiedAt }
        val allergy = patient.info.allergies.ifBlank {
            if (current?.noAllergies == true) "None reported · confirmed" else "Unknown"
        }
        val risk = last?.severity
        val warning = risk == Severity.CRITICAL || patient.info.allergies.isNotBlank()
        Surface(color = if (warning) colors.errorContainer else colors.surfaceVariant,
            shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("Allergies · $allergy", style = type.titleSmall)
                if (risk != null) Text("Clinical priority · $risk" +
                    if (current?.acknowledged == true) " · acknowledged" else "")
                if (current == null || current.reviewDue <= today.toString()) Text("Medical review due")
                else Text("Next review · ${current.reviewDue}")
                if (medical && last != null) Text("Reviewed ${last.recordedAt.displayTimestamp()}")
            }
        }
        if (medical && !patient.archived) {
            var show by remember { mutableStateOf(false) }
            OutlinedButton({ show = true }) { Text("Review medical history") }
            if (show) {
                val previous = remember { last?.id }
                var level by remember { mutableStateOf(risk ?: Severity.ROUTINE) }
                var none by remember { mutableStateOf(current?.noAllergies == true) }
                var ack by remember(level) { mutableStateOf(false) }
                var due by remember { mutableStateOf("") }
                CareDialog("Medical review", "Record review", { show = false }, {
                    repo.reviewMedical(MedicalReview(patientId = patient.id, patientVersion = patient.modifiedAt,
                        noAllergies = none, severity = level, reviewDue = due, acknowledged = ack), previous)
                }) {
                    Text(patient.info.name)
                    Text("Allergies · $allergy")
                    if (patient.info.allergies.isBlank()) LabeledSwitch("Confirm no known allergies", none) { none = it }
                    if (patient.info.alerts.isNotBlank()) Text(patient.info.alerts)
                    Options(level, Severity.entries, { "Severity · $it" }, { level = it })
                    DateField("Review by", due, true) { due = it }
                    if (level == Severity.CRITICAL) LabeledSwitch("I reviewed the critical alert", ack) { ack = it }
                }
            }
        }
    }
}

@Composable
internal fun PlanManager(patient: Patient, open: (Long) -> Unit) = key(patient.id) {
    val repo = LocalFinance.current.repo.clinical
    ExpandableCard("Treatment details", "Priority, cost and session history") {
        var filter by remember { mutableStateOf<Stage?>(null) }
        Options(filter, listOf(null) + Stage.entries, { it?.label ?: "All statuses" }, { filter = it })
        Live(patient.id, read = { repo.courses(patient.id) }) { all ->
            val plans = all.filter { filter == null || filter == it.current.step.stage }
            val finished = all.count { it.current.step.stage == Stage.COMPLETED }
            val tracked = all.count { it.current.step.stage != Stage.CANCELLED }
            if (tracked > 0) {
                Text("$finished of $tracked treatments complete")
                LinearProgressIndicator({ finished.toFloat() / tracked }, Modifier.fillMaxWidth())
            }
            if (plans.isEmpty()) Text("No matching plans. Plan treatment from the chart.")
            var limit by remember(filter) { mutableIntStateOf(10) }
            plans.take(limit).forEach { plan ->
                key(plan.id) {
                    val item = plan.current
                    ExpandableCard("#${plan.id} · ${item.label()}", item.step.stage.label) {
                        Text(item.step.notes.ifBlank { "No progress notes" })
                        TextButton({ open(item.examId) }) { Text("Open chart") }
                        PlanDetails(patient, plan)
                        PhotoGallery(patient, plan.id)
                    }
                }
            }
            if (plans.size > limit) TextButton({ limit += 10 }) { Text("More treatments") }
        }
    }
}

@Composable
internal fun PlanDetails(patient: Patient, plan: Course) {
    val repo = LocalFinance.current.repo.clinical
    Live(plan.id, read = { repo.detail(plan.id) }) { saved ->
        var editing by remember { mutableStateOf(false) }
        if (saved != null) {
            Text("${saved.priority} · ${saved.description}")
            Text("${saved.starts ?: "Start unset"} – ${saved.expected ?: "End unset"}")
            Text("Estimate · ${saved.estimate?.let(saved.currency::format) ?: "Unset"}")
            Text("Actual · ${saved.actual?.let(saved.currency::format) ?: "Unset"}")
        }
        if (!patient.archived) TextButton({ editing = true }) { Text("Edit plan details") }
        if (editing) {
            val previous = remember { saved?.id }
            var priority by remember { mutableStateOf(saved?.priority ?: Priority.ROUTINE) }
            var description by remember { mutableStateOf(saved?.description.orEmpty()) }
            var currency by remember { mutableStateOf(saved?.currency ?: Tender.USD) }
            var estimate by remember { mutableStateOf(saved?.estimate?.let(currency::decimal).orEmpty()) }
            var actual by remember { mutableStateOf(saved?.actual?.let(currency::decimal).orEmpty()) }
            var start by remember { mutableStateOf(saved?.starts.orEmpty()) }
            var end by remember { mutableStateOf(saved?.expected.orEmpty()) }
            CareDialog("Treatment #${plan.id}", "Save", { editing = false }, {
                repo.describe(patient.id, plan, PlanDetail(planId = plan.id, priority = priority,
                    description = description, currency = currency,
                    estimate = estimate.takeIf(String::isNotBlank)?.let(currency::parse),
                    actual = actual.takeIf(String::isNotBlank)?.let(currency::parse),
                    starts = start.ifBlank { null }, expected = end.ifBlank { null }), previous)
            }) {
                Options(priority, Priority.entries, { "Priority · $it" }, { priority = it })
                GlassTextField("Description", description, { description = it }, lines = 3)
                Options(currency, Tender.entries, { it.name }, { if (it != currency) {
                    currency = it
                    estimate = ""
                    actual = ""
                } })
                Paired({ GlassTextField("Estimated cost", estimate, { estimate = it }) },
                    { GlassTextField("Actual cost", actual, { actual = it }) })
                DateField("Start date", start, true) { start = it }
                DateField("Expected completion", end, true) { end = it }
                Text("Plan costs are separate from patient charges.")
            }
        }
    }
    var adding by remember { mutableStateOf(false) }
    if (!patient.archived && plan.current.step.stage !in listOf(Stage.COMPLETED, Stage.CANCELLED)) {
        TextButton({ adding = true }) { Text("Add session") }
    }
    if (adding) {
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        var notes by remember { mutableStateOf("") }
        CareDialog("Session · #${plan.id}", "Record", { adding = false }, {
            repo.session(patient.id, plan, date, notes)
        }) {
            DateField("Session date", date) { date = it }
            GlassTextField("Session notes", notes, { notes = it }, lines = 4)
        }
    }
    var limit by remember { mutableIntStateOf(5) }
    Live(plan.id, limit, read = { repo.sessions(plan.id, limit + 1) }) { sessions ->
        sessions.take(limit).forEach { Text("${it.date} · ${it.notes}") }
        if (sessions.size > limit) TextButton({ limit += 5 }) { Text("Older sessions") }
    }
}

@Composable
internal fun GroupedPlans(patient: Patient) = key(patient.id) {
    val vm = LocalFinance.current
    val repo = vm.repo.planning
    Live(patient.id, read = { repo.groups(patient.id) }) { groups ->
        groups.forEach { group ->
            key(group.id) {
                ExpandableCard("Plan #${group.id} · ${group.courses.map { it.current.fdi }.distinct().joinToString()}",
                    "${group.completed} of ${group.active.size} complete") {
                    if (group.active.isNotEmpty()) LinearProgressIndicator(
                        { group.completed.toFloat() / group.active.size }, Modifier.fillMaxWidth())
                    group.courses.forEach { course ->
                        key(course.id) {
                            val item = course.current
                            Text("#${course.id} · ${item.label()} · ${item.step.stage.label}", style = type.titleSmall)
                            PlanDetails(patient, course)
                            item.step.performedId?.let { performed ->
                                if (!patient.archived) Live(performed, read = {
                                    repo.billable(patient.id, performed)
                                }) { procedure ->
                                    if (procedure == null) Text("Already billed or no longer billable")
                                    else TextButton({
                                        vm.show(Sheet.Editor(EntryKind.CHARGE, Person(patient.id, patient.info.name),
                                            completed = procedure))
                                    }) { Text("Invoice FDI ${procedure.fdi} · ${procedure.code.label}") }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                    if (!patient.archived && group.active.isNotEmpty()) {
                        val context = LocalContext.current
                        var print by remember { mutableStateOf(false) }
                        FilledTonalButton({ print = true }) { Text("Print estimate") }
                        if (print) CareDialog("Print estimate #${group.id}", "Print", { print = false }, {
                            val bytes = withContext(Dispatchers.IO) {
                                val estimate = repo.estimate(patient.id, group.id)
                                ByteArrayOutputStream().also { writeEstimate(estimate, it) }.toByteArray()
                            }
                            LocalPrint("Treatment estimate", bytes).launch(context)
                        }) {
                            Text("${patient.info.name} · ${patientNumber(patient.id)}")
                            Text("Send current estimates for all non-cancelled items to a trusted print service. No charge will be posted.")
                        }
                    }
                }
            }
        }
    }
}
