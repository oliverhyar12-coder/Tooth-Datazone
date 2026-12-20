package com.datazone.tooth.presentation.patients

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.display
import com.datazone.tooth.core.util.displayDate
import com.datazone.tooth.core.util.displayTimestamp
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.Exam
import com.datazone.tooth.presentation.components.*

enum class ProfileSection(val label: String) {
    OVERVIEW("Overview"), MEDICAL("Medical history"), NOTES("Clinical notes")
}

@Composable
fun PatientRecord(
    id: Long, vm: PatientsViewModel, back: (() -> Unit)?, edit: (Long, ProfileSection) -> Unit,
    chart: (Long, Long) -> Unit,
) {
    val record by remember(id, vm) { vm.find(id) }.collectAsStateWithLifecycle(Load.Reading)
    val saving by vm.saving.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    var section by rememberSaveable(id) { mutableStateOf(ProfileSection.OVERVIEW) }
    var confirm by remember(id) { mutableStateOf(false) }
    when (val result = record) {
        Load.Reading -> Loading()
        Load.Failed -> ReadError(vm::retry)
        is Load.Ready -> {
            val patient = result.value
            if (patient == null) {
                EmptyState("Record unavailable", "Select another patient or refresh the register.")
                return
            }
            val action = if (patient.archived) "Restore" else "Archive"
            val info = patient.info
            val age = info.ageOn(today)?.let { if (it == 1) "1 year" else "$it years" } ?: "Age unknown"
            ScrollPage {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (back != null) {
                        TextButton(back) {
                            Glyph(R.drawable.ic_arrow_left, 18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Patients")
                        }
                    } else Text("Patient profile", style = type.titleMedium, color = colors.onSurfaceVariant)
                    TextButton({ confirm = true }, enabled = !saving) {
                        Glyph(if (patient.archived) R.drawable.ic_archive_restore else R.drawable.ic_archive, 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(action)
                    }
                }
                error?.let { ErrorLine(it) }
                Panel {
                    Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PatientAvatar(info.name, large = true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(info.name, style = type.headlineSmall)
                            Text(patientNumber(id), style = type.labelLarge, color = colors.onSurfaceVariant)
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (patient.archived) colors.surfaceVariant else colors.primaryContainer,
                        ) {
                            Text(
                                if (patient.archived) "Archived" else "Active",
                                Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = type.labelMedium,
                                color = if (patient.archived) colors.onSurfaceVariant else colors.onPrimaryContainer,
                            )
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Age" to age, "Gender" to info.gender.label, "Blood type" to info.bloodType.label)
                            .forEach { (label, value) ->
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
                                    Text(value, style = type.titleMedium)
                                }
                            }
                    }
                    if (section != ProfileSection.MEDICAL) {
                        val known = info.allergies.isNotBlank()
                        Surface(
                            color = if (known) colors.errorContainer else colors.surfaceVariant,
                            contentColor = if (known) colors.onErrorContainer else colors.onSurfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Glyph(if (known) R.drawable.ic_triangle_alert else R.drawable.ic_cross, 18.dp)
                                Text("Allergies · " + info.allergies.ifBlank { "Unknown" }, style = type.bodyMedium)
                            }
                        }
                    }
                }
                if (section == ProfileSection.OVERVIEW) DentalSummary(patient, vm) { chart(id, it) }
                Panel(padding = 0.dp) {
                    SecondaryTabRow(selectedTabIndex = section.ordinal, containerColor = colors.surface) {
                        ProfileSection.entries.forEach { tab ->
                            Tab(
                                selected = tab == section, onClick = { section = tab },
                                modifier = Modifier.heightIn(min = 54.dp),
                                selectedContentColor = colors.primary, unselectedContentColor = colors.onSurfaceVariant,
                            ) {
                                Text(tab.label, Modifier.padding(6.dp), textAlign = TextAlign.Center, style = type.labelLarge)
                            }
                        }
                    }
                    Crossfade(section, label = "Profile section") { current ->
                        Column(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (current == ProfileSection.OVERVIEW) "Personal details" else current.label,
                                    Modifier.weight(1f), style = type.titleLarge,
                                )
                                if (!patient.archived) TextButton({
                                    vm.select(id)
                                    edit(id, current)
                                }, enabled = !saving) {
                                    Glyph(R.drawable.ic_pencil, 17.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Edit")
                                }
                            }
                            when (current) {
                                ProfileSection.OVERVIEW -> OverviewDetails(patient)
                                ProfileSection.MEDICAL -> MedicalDetails(info)
                                ProfileSection.NOTES -> Text(
                                    info.notes.ifBlank { "No clinical notes recorded." },
                                    style = type.bodyLarge, color = if (info.notes.isBlank()) colors.onSurfaceVariant else colors.onSurface,
                                )
                            }
                            if (patient.archived) Text(
                                "Restore this patient to edit the record.", style = type.bodyMedium, color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (section == ProfileSection.OVERVIEW) PlannedSections()
            }
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("$action patient?") },
                text = {
                    Text(info.name + " (" + patientNumber(id) + ") " + if (patient.archived)
                        "will return to the active register." else
                        "will move to the archive. All details and notes will be kept.")
                },
                confirmButton = {
                    TextButton({ confirm = false; vm.archive(patient) }, enabled = !saving) { Text(action) }
                },
                dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun OverviewDetails(patient: Patient) {
    val info = patient.info
    Paired(
        { LabeledValue("Date of birth", info.birthDate.displayDate(), R.drawable.ic_calendar_days) },
        { LabeledValue("Phone number", info.phone, R.drawable.ic_phone) },
    )
    LabeledValue("Email address", info.email, R.drawable.ic_mail)
    LabeledValue("Residential address", info.address, R.drawable.ic_map_pin)
    LabeledValue("Emergency contact", info.emergencyContact, R.drawable.ic_contact_round)
    HorizontalDivider()
    Paired(
        { LabeledValue("Registered", patient.registered.display(), R.drawable.ic_calendar_plus) },
        { LabeledValue("Last modified", patient.modifiedAt.displayTimestamp(), R.drawable.ic_history) },
    )
}

@Composable
private fun MedicalDetails(info: PatientInfo) {
    LabeledValue("Allergies", info.allergies.ifBlank { "Unknown" }, R.drawable.ic_triangle_alert)
    LabeledValue("Chronic diseases", info.chronicDiseases.ifBlank { "Unknown" }, R.drawable.ic_heart_pulse)
    LabeledValue("Current medications", info.medications.ifBlank { "Unknown" }, R.drawable.ic_pill)
    LabeledValue("Previous surgeries", info.surgeries.ifBlank { "Unknown" }, R.drawable.ic_cross)
    LabeledValue("Additional history", info.medicalHistory.ifBlank { "Unknown" }, R.drawable.ic_history)
}

@Composable
private fun PlannedSections() {
    Panel {
        listOf(
            "Treatments" to R.drawable.ic_clipboard_list,
            "Appointments" to R.drawable.ic_calendar_days, "Payments" to R.drawable.ic_receipt_text,
        ).forEach { (title, icon) ->
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Glyph(icon, 20.dp, colors.onSurfaceVariant)
                Text(title, Modifier.weight(1f), style = type.titleMedium)
                Text("Planned", color = colors.onSurfaceVariant, style = type.labelMedium)
            }
        }
    }
}

@Composable
private fun DentalSummary(patient: Patient, vm: PatientsViewModel, open: (Long) -> Unit) {
    val result by remember(vm, patient.id) { vm.examinations(patient.id) }
        .collectAsStateWithLifecycle(Load.Reading)
    var expanded by remember(patient.id) { mutableStateOf(false) }
    Panel(padding = 16.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.ic_stethoscope, 21.dp, colors.primary)
            Spacer(Modifier.width(10.dp))
            Text("Dental chart", Modifier.weight(1f), style = type.titleMedium)
            if (!patient.archived) TextButton({ open(-1) }) {
                Glyph(R.drawable.ic_plus, 17.dp)
                Spacer(Modifier.width(5.dp))
                Text("New exam")
            }
        }
        when (val data = result) {
            Load.Reading -> Loading()
            Load.Failed -> ReadError(vm::retry)
            is Load.Ready -> {
                val exams = data.value
                val latest: Exam? = exams.firstOrNull()
                if (latest == null) {
                    Text("No examinations recorded.", style = type.bodyMedium, color = colors.onSurfaceVariant)
                } else {
                    Text(latest.date.display() + "   ·   " + latest.dentition.label + "   ·   " +
                        if (latest.count == 1) "1 finding" else "${latest.count} findings", style = type.bodyMedium)
                    if (latest.attention.isNotEmpty()) {
                        Text("Flagged for attention  ·  " + latest.attention.joinToString(), color = colors.error, style = type.labelLarge)
                    }
                    if (latest.count > 0) key(patient.id, latest.id) {
                        FindingPreviewList(vm, latest)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Button({ open(latest.id) }, shape = MaterialTheme.shapes.medium) { Text("Open chart") }
                        TextButton({ expanded = !expanded }) { Text("History (${exams.size})") }
                    }
                    if (expanded) exams.forEach { exam ->
                        TextButton({ open(exam.id) }, Modifier.fillMaxWidth()) {
                            Text("#${exam.id}   ·   " + exam.date.display() + "   ·   " + exam.dentition.label,
                                Modifier.weight(1f))
                            Glyph(R.drawable.ic_chevron_right)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FindingPreviewList(vm: PatientsViewModel, latest: Exam) {
    val result by remember(vm, latest.patientId, latest.id) { vm.preview(latest.patientId, latest.id) }
        .collectAsStateWithLifecycle(Load.Reading)
    when (val data = result) {
        Load.Reading -> Loading()
        Load.Failed -> ReadError(vm::retry)
        is Load.Ready -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            data.value.forEach {
                Text("FDI ${it.fdi}  ·  ${it.condition.labelFor(it.type)}  ·  ${it.type.label}",
                    style = type.bodyMedium)
            }
            if (latest.count > data.value.size) {
                Text("${latest.count - data.value.size} more in chart", style = type.labelLarge,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}
