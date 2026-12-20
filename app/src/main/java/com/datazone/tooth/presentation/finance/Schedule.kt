package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.repository.LedgerFilter
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.flow

@Composable
fun Schedule() {
    val vm = LocalFinance.current
    val now by vm.clock.collectAsStateWithLifecycle()
    val today = now.toLocalDate()
    var day by remember(today) { mutableStateOf(today) }
    var calendar by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(12) }
    ScrollPage(limit = 1150.dp) {
        GlassTopBar("Schedule", "Clinic time")
        GlassButton("New appointment", { vm.show(Sheet.Book(day)) }, icon = R.drawable.ic_calendar_plus)
        val daily: @Composable () -> Unit = {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ day = day.minusDays(1) }) { Glyph(R.drawable.ic_chevron_left, description = "Previous day") }
                    TextButton({ calendar = true }, Modifier.weight(1f)) {
                        Text(day.display(), style = type.titleMedium)
                    }
                    IconButton({ day = day.plusDays(1) }) { Glyph(R.drawable.ic_chevron_right, description = "Next day") }
                }
                if (day != today) TextButton({ day = today }) { Text("Go to today") }
                Live(day, read = { vm.repo.schedule(day) }) { slots ->
                    if (slots.isEmpty()) EmptyState("No appointments", "Choose a date or book a visit.", R.drawable.ic_calendar_days)
                    slots.forEach { BookingRow(it) }
                }
            }
        }
        val next: @Composable () -> Unit = {
            GlassCard {
                Text("Upcoming appointments", style = type.titleLarge)
                Live(now, limit, read = { vm.repo.upcoming(now, limit + 1) }) { slots ->
                    if (slots.isEmpty()) Text("No upcoming visits", color = colors.onSurfaceVariant)
                    slots.take(limit).forEach { BookingRow(it, true) }
                    if (slots.size > limit) TextButton({ limit += 12 }) { Text("Show more") }
                }
            }
        }
        Split(daily, next)
    }
    if (calendar) ClinicalDatePicker(day.toString(), { calendar = false }, true) {
        day = LocalDate.parse(it)
        calendar = false
    }
}

@Composable
fun BookingRow(row: Booking, showDate: Boolean = false) {
    val vm = LocalFinance.current
    val slot = row.visit
    Row(Modifier.fillMaxWidth().clickable { vm.show(Sheet.Book(LocalDate.parse(slot.date), previous = row)) }
        .padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text(timeLabel(slot.start), style = type.titleMedium, color = colors.primary)
            Text("${slot.duration} min", style = type.bodySmall)
        }
        Column(Modifier.weight(1f)) {
            Text(row.name + if (row.archived) " · Archived" else "", style = type.titleMedium)
            if (showDate) Text(slot.date.displayDate(), style = type.labelMedium)
            Text(slot.reason, style = type.bodyMedium, color = colors.onSurfaceVariant)
            Text(slot.status.label, color = colors.primary, style = type.labelMedium)
        }
        Glyph(R.drawable.ic_chevron_right, tint = colors.onSurfaceVariant)
    }
}

@Composable
fun Split(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 758.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(Glass.gap)) {
                Column(Modifier.weight(1.12f), verticalArrangement = Arrangement.spacedBy(Glass.gap)) { first() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Glass.gap)) { second() }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(Glass.gap)) { first(); second() }
    }
}
