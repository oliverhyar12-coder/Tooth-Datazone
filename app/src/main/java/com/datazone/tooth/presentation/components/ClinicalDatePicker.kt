package com.datazone.tooth.presentation.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinicalDatePicker(value: String, dismiss: () -> Unit, future: Boolean = false, select: (String) -> Unit) {
    val today = LocalDate.now()
    val initial = runCatching { LocalDate.parse(value.trim()) }.getOrNull()?.takeIf {
        it.year in (today.year - 130)..(today.year + 50) && (future || it <= today)
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        yearRange = (today.year - 130)..(today.year + if (future) 50 else 0),
        selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = future ||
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
    ) {
        ProtectClinicalDialog()
        DatePicker(state)
    }
}
