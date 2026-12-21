package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.*
import java.time.format.DateTimeFormatter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate

@Composable
fun Schedule() {
    val vm = LocalFinance.current
    val now by vm.clock.collectAsStateWithLifecycle()
    val today = now.toLocalDate()
    var day by remember(today) { mutableStateOf(today) }
    var mode by remember { mutableStateOf(CalendarMode.DAY) }
    var calendar by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(12) }
    ScrollPage(limit = 1150.dp) {
        GlassTopBar("Schedule", "Clinic time")
        GlassButton("New appointment", { vm.show(Sheet.Book(day)) }, icon = R.drawable.ic_calendar_plus)
        val daily: @Composable () -> Unit = {
            GlassCard(padding = if (mode == CalendarMode.DAY) Glass.gutter else 9.dp) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CalendarMode.entries.forEachIndexed { i, choice ->
                        SegmentedButton(mode == choice, { mode = choice }, shape = SegmentedButtonDefaults.itemShape(i, 3),
                            modifier = Modifier.heightIn(min = 48.dp)) { Text(choice.label) }
                    }
                }
                val range = mode.range(day)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ day = mode.shift(day, -1) }, enabled = day.year > 1) {
                        Glyph(R.drawable.ic_chevron_left, description = "Previous ${mode.label.lowercase()}")
                    }
                    val title = when (mode) {
                        CalendarMode.DAY -> day.display()
                        CalendarMode.WEEK -> range.start.display() + " – " + range.endInclusive.display()
                        CalendarMode.MONTH -> day.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
                    }
                    TextButton({ calendar = true }, Modifier.weight(1f)) { Text(title, style = type.titleMedium) }
                    IconButton({ day = mode.shift(day, 1) }, enabled = day.year < 9999) {
                        Glyph(R.drawable.ic_chevron_right, description = "Next ${mode.label.lowercase()}")
                    }
                }
                if (day != today) TextButton({ day = today }) { Text("Go to today") }
                Live(range, read = { vm.repo.care.calendar(range) }) { slots ->
                    if (mode != CalendarMode.DAY) {
                        CalendarGrid(range, day, today, slots) { day = it }
                        Text(day.display(), style = type.titleMedium)
                    }
                    val daily = slots.filter { it.visit.date == day.toString() }
                    if (daily.isEmpty()) EmptyState("No appointments", "Choose a date or book a visit.", R.drawable.ic_calendar_days)
                    daily.forEach { BookingRow(it) }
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

@Composable
private fun CalendarGrid(
    range: ClosedRange<LocalDate>, selected: LocalDate, today: LocalDate, slots: List<Booking>, select: (LocalDate) -> Unit,
) {
    val counts = remember(slots) {
        slots.filter { it.visit.status != VisitStatus.CANCELLED }.groupingBy { it.visit.date }.eachCount()
    }
    val lead = range.start.dayOfWeek.value - 1
    val size = range.endInclusive.toEpochDay() - range.start.toEpochDay() + 1
    val rows = ((size + lead + 6) / 7).toInt()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(maxWidth, 336.dp)
        Column(Modifier.horizontalScroll(rememberScrollState()).width(width)) {
            Row {
                listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { label ->
                    Box(Modifier.weight(1f).heightIn(min = 32.dp), Alignment.Center) {
                        Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            repeat(rows) { week ->
                Row {
                    repeat(7) { pos ->
                        val date = range.start.plusDays((week * 7 + pos - lead).toLong())
                        if (date !in range) Spacer(Modifier.weight(1f)) else {
                            val active = selected == date
                            val total = counts[date.toString()] ?: 0
                            val tone = when {
                                active -> colors.primary
                                date == today -> colors.primaryContainer
                                else -> androidx.compose.ui.graphics.Color.Transparent
                            }
                            val ink = if (active) colors.onPrimary else colors.onSurface
                            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(tone)
                                .semantics { contentDescription = date.display() + " · $total appointments" }
                                .selectable(active, role = Role.Button) { select(date) }.heightIn(min = 52.dp),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(date.dayOfMonth.toString(), style = type.titleSmall, color = ink)
                                Text(if (total > 0) "• $total" else " ", style = type.labelSmall,
                                    color = if (active) ink else colors.primary)
                            }
                        }
                    }
                }
            }
        }
    }
    Text("Counts exclude cancelled visits. Select a day to see details.", style = type.bodySmall, color = colors.onSurfaceVariant)
}
