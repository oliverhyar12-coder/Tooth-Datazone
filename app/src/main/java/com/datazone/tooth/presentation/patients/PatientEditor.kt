package com.datazone.tooth.presentation.patients

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.displayDate
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.components.*
import kotlinx.coroutines.flow.first

@Composable
fun PatientEditor(
    id: Long?, part: ProfileSection, vm: PatientsViewModel,
    back: () -> Unit, details: (Long, Boolean) -> Unit,
) {
    val saving by vm.saving.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val matches by vm.duplicates.collectAsStateWithLifecycle()
    var retry by remember { mutableIntStateOf(0) }
    // Freeze the initial version. A background change must never replace a draft or
    // advance its optimistic concurrency token before the dentist saves it.
    val source by produceState<Load<Patient?>>(Load.Reading, id, retry) {
        vm.clearError()
        value = if (id == null) Load.Ready(null) else vm.find(id).first { it !is Load.Reading }
    }
    when (val result = source) {
        Load.Reading -> Loading()
        Load.Failed -> ReadError { retry++ }
        is Load.Ready -> {
            val original = result.value
            if (id != null && (original == null || original.archived)) {
                EmptyState("Record unavailable", "Only active patients can be edited.",
                    R.drawable.ic_archive, "Back to patients", back)
                return
            }
            Editor(original, part, saving, error, matches, back, vm::clearError) { info, reviewed ->
                vm.save(original, info, reviewed) { saved ->
                    if (original == null) details(saved, false) else back()
                }
            }
        }
    }
}

@Composable
private fun Editor(
    patient: Patient?, part: ProfileSection, saving: Boolean, error: String?, matches: List<DuplicateMatch>,
    back: () -> Unit, reset: () -> Unit, save: (PatientInfo, Set<Long>) -> Unit,
) {
    val original = patient?.info ?: PatientInfo()
    var info by remember { mutableStateOf(original) }
    var tried by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf(false) }
    var includeMedical by remember { mutableStateOf(part == ProfileSection.MEDICAL) }
    var includeNotes by remember { mutableStateOf(part == ProfileSection.NOTES) }
    val errors = if (tried) info.errors() else emptyMap()
    fun leave() {
        if (!saving) {
            if (original == info) { reset(); back() } else discard = true
        }
    }
    BackHandler { leave() }
    ScrollPage(limit = 860.dp) {
        GlassTopBar(
            when {
                patient == null -> "Add patient"
                part == ProfileSection.MEDICAL -> "Edit medical history"
                part == ProfileSection.NOTES -> "Edit clinical notes"
                else -> "Edit patient"
            },
            patient?.let { it.info.name + "  ·  " + patientNumber(it.id) }
                ?: "An ID and registration date will be assigned on save.",
            ::leave,
        )
        if (part == ProfileSection.OVERVIEW) {
            Panel {
                Text("Personal details", style = type.titleLarge)
                Text("Full name, date of birth and phone number are required.", style = type.bodyMedium,
                    color = colors.onSurfaceVariant)
                GlassTextField("Full name", info.name, { info = info.copy(name = it) },
                    icon = R.drawable.ic_user_round, error = errors[Field.NAME])
                Paired(
                    {
                        GlassTextField("Date of birth", info.birthDate, { info = info.copy(birthDate = it) },
                            keyboard = KeyboardType.Ascii, error = errors[Field.DOB], hint = "YYYY-MM-DD",
                            trailing = {
                                IconButton({ datePicker = true }) {
                                    Glyph(R.drawable.ic_calendar_days, description = "Choose date of birth")
                                }
                            })
                    },
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Gender", style = type.labelMedium, color = colors.onSurfaceVariant)
                            Options(info.gender, Gender.entries, Gender::label, { info = info.copy(gender = it) })
                        }
                    },
                )
                Paired(
                    {
                        GlassTextField("Phone number", info.phone, { info = info.copy(phone = it) },
                            icon = R.drawable.ic_phone, keyboard = KeyboardType.Phone, error = errors[Field.PHONE])
                    },
                    {
                        GlassTextField("Email address", info.email, { info = info.copy(email = it) },
                            icon = R.drawable.ic_mail, keyboard = KeyboardType.Email, error = errors[Field.EMAIL])
                    },
                )
                GlassTextField("Residential address", info.address, { info = info.copy(address = it) },
                    icon = R.drawable.ic_map_pin, error = errors[Field.ADDRESS], lines = 2)
                GlassTextField("Emergency contact", info.emergencyContact, { info = info.copy(emergencyContact = it) },
                    icon = R.drawable.ic_contact_round, error = errors[Field.EMERGENCY])
            }
            if (!includeMedical || !includeNotes) Paired(
                {
                    if (!includeMedical) ExpandButton("Medical history", R.drawable.ic_heart_pulse) {
                        includeMedical = true
                    }
                },
                {
                    if (!includeNotes) ExpandButton("Clinical notes", R.drawable.ic_notebook_pen) {
                        includeNotes = true
                    }
                },
            )
        }
        if (includeMedical) MedicalInputs(info, errors) { info = it }
        if (includeNotes) Panel {
            Text("Clinical notes", style = type.titleLarge)
            GlassTextField("General clinical notes", info.notes, { info = info.copy(notes = it) },
                error = errors[Field.NOTES], lines = 6)
        }
        if (errors.isNotEmpty()) ErrorLine("Check the highlighted patient details above.")
        if (error != null) ErrorLine(error)
        PrimaryAction(
            if (patient == null) "Save patient" else "Save changes",
            { tried = true; if (info.errors().isEmpty()) save(info, emptySet()) },
            Modifier.fillMaxWidth(), R.drawable.ic_check, saving,
        )
    }
    if (datePicker) ClinicalDatePicker(info.birthDate, { datePicker = false }) {
        info = info.copy(birthDate = it)
        datePicker = false
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text("Discard changes?") },
        text = { Text("Your unsaved patient details will be lost.") },
        confirmButton = { TextButton({ reset(); back() }) { Text("Discard") } },
        dismissButton = { TextButton({ discard = false }) { Text("Keep editing") } },
    )
    if (matches.isNotEmpty()) DuplicateReview(matches, reset) {
        save(info, matches.map { it.patient.id }.toSet())
    }
}

@Composable
private fun ExpandButton(label: String, icon: Int, expand: () -> Unit) {
    OutlinedButton(expand, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) {
        Glyph(icon, 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f))
        Glyph(R.drawable.ic_chevron_down, 18.dp)
    }
}

@Composable
private fun MedicalInputs(info: PatientInfo, errors: Map<Field, String>, update: (PatientInfo) -> Unit) {
    Panel {
        Text("Medical history", style = type.titleLarge)
        Text("Optional. Leave a field blank if the information is unknown.", style = type.bodyMedium,
            color = colors.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Blood type", style = type.labelMedium, color = colors.onSurfaceVariant)
            Options(info.bloodType, BloodType.entries, BloodType::label,
                { update(info.copy(bloodType = it)) }, icon = R.drawable.ic_droplet)
        }
        GlassTextField("Medical alerts", info.alerts, { update(info.copy(alerts = it)) },
            error = errors[Field.ALERTS], lines = 2)
        GlassTextField("Allergies", info.allergies, { update(info.copy(allergies = it)) },
            error = errors[Field.ALLERGIES], lines = 2)
        GlassTextField("Chronic diseases", info.chronicDiseases, { update(info.copy(chronicDiseases = it)) },
            error = errors[Field.CHRONIC], lines = 2)
        GlassTextField("Current medications", info.medications, { update(info.copy(medications = it)) },
            error = errors[Field.MEDICATIONS], lines = 2)
        GlassTextField("Previous surgeries", info.surgeries, { update(info.copy(surgeries = it)) },
            error = errors[Field.SURGERIES], lines = 2)
        GlassTextField("Dental history", info.dentalHistory, { update(info.copy(dentalHistory = it)) },
            error = errors[Field.DENTAL], lines = 3)
        GlassTextField("Additional history", info.medicalHistory, { update(info.copy(medicalHistory = it)) },
            error = errors[Field.HISTORY], lines = 3)
    }
}

@Composable
private fun DuplicateReview(matches: List<DuplicateMatch>, dismiss: () -> Unit, proceed: () -> Unit) {
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = dismiss,
        title = { Text("Possible duplicate") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Check these matches. Save only if this is a different patient.")
                matches.forEach { (row, reasons) ->
                    HorizontalDivider()
                    Text(row.name, style = type.titleMedium)
                    Text(patientNumber(row.id) + (if (row.archived) "  ·  Archived" else "  ·  Active"))
                    Text("Born " + row.birthDate.displayDate() + "  ·  " + row.phone)
                    Text("Matches " + reasons.joinToString(" and ") { it.label.lowercase() },
                        color = colors.primary, style = type.labelLarge)
                }
            }
        },
        confirmButton = { TextButton(proceed) { Text("Save anyway") } },
        dismissButton = { TextButton(dismiss) { Text("Review details") } },
    )
}
