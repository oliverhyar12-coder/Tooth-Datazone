package com.datazone.tooth.presentation.patients

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.display
import com.datazone.tooth.core.util.displayDate
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.components.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun PatientRecord(
    id: Long?, editing: Boolean, vm: PatientsViewModel, back: () -> Unit, saved: (Long) -> Unit,
) {
    val state = if (id == null) Load.Ready(null) else {
        remember(id, vm) { vm.find(id) }.collectAsStateWithLifecycle(Load.Reading).value
    }
    val saving by vm.saving.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    LaunchedEffect(id, editing) { vm.clearError() }
    when (state) {
        Load.Reading -> Loading()
        Load.Failed -> ReadError(vm::retry)
        is Load.Ready -> {
            val patient = state.value
            when {
                id != null && patient == null -> EmptyPanel(
                    "Patient unavailable", "Return to the register and try again.", action = "Go back", onClick = back,
                )
                editing -> Editor(patient, saving, error, back) { vm.save(id, it, saved) }
                patient != null -> Details(patient, saving, error, back, { saved(patient.id) }) {
                    vm.archive(patient)
                }
            }
        }
    }
}

@Composable
private fun Details(
    patient: Patient, saving: Boolean, error: String?, back: () -> Unit, edit: () -> Unit, archive: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    val action = if (patient.archived) "Restore" else "Archive"
    val info = patient.info
    ScrollPage {
        PageTitle(info.name, patientNumber(patient.id) + if (patient.archived) "  ·  Archived" else "  ·  Active", back)
        Panel {
            Text("Patient information", style = type.titleLarge)
            HorizontalDivider()
            Paired(
                { LabeledValue("Date of birth", info.birthDate.displayDate(), R.drawable.ic_calendar_days) },
                { LabeledValue("Gender", info.gender.label, R.drawable.ic_user_round) },
            )
            Paired(
                { LabeledValue("Phone number", info.phone, R.drawable.ic_phone) },
                { LabeledValue("Registered", patient.registered.display(), R.drawable.ic_calendar_days) },
            )
            LabeledValue("Address", info.address, R.drawable.ic_map_pin)
            LabeledValue("Emergency contact", info.emergencyContact, R.drawable.ic_contact_round)
        }
        Panel {
            LabeledValue("General notes", info.notes, R.drawable.ic_notebook_pen)
        }
        if (error != null) ErrorLine(error)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!patient.archived) {
                PrimaryAction("Edit", edit, icon = R.drawable.ic_pencil, enabled = !saving)
            }
            OutlinedButton({ confirm = true }, Modifier.heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium, enabled = !saving) {
                Glyph(if (patient.archived) R.drawable.ic_archive_restore else R.drawable.ic_archive)
                Spacer(Modifier.width(8.dp))
                Text(action)
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("$action patient?") },
            text = {
                Text(if (patient.archived) "This record will return to the active register."
                    else "The record will move to the archive. You can restore it at any time.")
            },
            confirmButton = { TextButton({ confirm = false; archive() }) { Text(action) } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Editor(
    patient: Patient?, saving: Boolean, error: String?, back: () -> Unit, save: (PatientInfo) -> Unit,
) {
    val original = patient?.info ?: PatientInfo()
    var info by remember { mutableStateOf(original) }
    var tried by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf(false) }
    val errors = if (tried) info.errors() else emptyMap()
    fun leave() {
        if (!saving) {
            if (original == info) back() else discard = true
        }
    }
    BackHandler { leave() }
    ScrollPage {
        PageTitle(
            if (patient == null) "Add patient" else "Edit patient",
            patient?.let { patientNumber(it.id) } ?: "An ID and registration date will be assigned on save.",
            ::leave,
        )
        Panel {
            Text("Personal details", style = type.titleLarge)
            Input("Full name", info.name, { info = info.copy(name = it) },
                icon = R.drawable.ic_user_round, error = errors[Field.NAME])
            Paired(
                {
                    Input("Date of birth", info.birthDate, { info = info.copy(birthDate = it.take(10)) },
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
            Input("Phone number", info.phone, { info = info.copy(phone = it) },
                icon = R.drawable.ic_phone, keyboard = KeyboardType.Phone, error = errors[Field.PHONE])
        }
        Panel {
            Text("Additional information", style = type.titleLarge)
            Text("Optional", color = colors.onSurfaceVariant, style = type.bodyMedium)
            Input("Address", info.address, { info = info.copy(address = it) },
                icon = R.drawable.ic_map_pin, error = errors[Field.ADDRESS], lines = 2)
            Input("Emergency contact", info.emergencyContact, { info = info.copy(emergencyContact = it) },
                icon = R.drawable.ic_contact_round, error = errors[Field.EMERGENCY])
            Input("General notes", info.notes, { info = info.copy(notes = it) }, error = errors[Field.NOTES], lines = 3)
        }
        if (errors.isNotEmpty()) ErrorLine("Check the highlighted patient details above.")
        if (error != null) ErrorLine(error)
        PrimaryAction(
            if (patient == null) "Save patient" else "Save changes",
            { tried = true; if (info.errors().isEmpty()) save(info) },
            Modifier.fillMaxWidth(), R.drawable.ic_check, saving,
        )
    }
    if (datePicker) BirthPicker(info.birthDate, { datePicker = false }) {
        info = info.copy(birthDate = it)
        datePicker = false
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text("Discard changes?") },
        text = { Text("Your unsaved patient details will be lost.") },
        confirmButton = { TextButton(back) { Text("Discard") } },
        dismissButton = { TextButton({ discard = false }) { Text("Keep editing") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthPicker(value: String, dismiss: () -> Unit, select: (String) -> Unit) {
    val today = LocalDate.now()
    val initial = if (birthDateError(value) == null) LocalDate.parse(value.trim()) else null
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        yearRange = (today.year - 130)..today.year,
        selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() <= today
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let {
                    select(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                }
            }, enabled = state.selectedDateMillis != null) { Text("Set date") }
        },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}
