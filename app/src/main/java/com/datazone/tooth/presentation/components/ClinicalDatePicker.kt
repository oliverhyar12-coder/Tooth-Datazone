package com.datazone.tooth.presentation.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.datazone.tooth.domain.birthDateError
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinicalDatePicker(value: String, dismiss: () -> Unit, select: (String) -> Unit) {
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
