package com.datazone.tooth.presentation.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.longDisplay
import com.datazone.tooth.data.repository.LedgerFilter
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.EntryKind
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import com.datazone.tooth.presentation.patients.*
import com.datazone.tooth.presentation.theme.*

@Composable
fun Dashboard(
    clinic: Clinic, vm: PatientsViewModel, add: () -> Unit, view: (Long, Boolean) -> Unit,
    schedule: () -> Unit, finance: () -> Unit, all: (Boolean) -> Unit,
) {
    val overview by vm.dashboard.collectAsStateWithLifecycle()
    val ledger = LocalFinance.current
    val now by ledger.clock.collectAsStateWithLifecycle()
    val today = now.toLocalDate()
    ScrollPage(limit = 1240.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Welcome, ${clinic.dentist}", style = type.headlineMedium)
                Text(today.longDisplay(), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            OfflineBadge()
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val itemWidth = if (maxWidth < 620.dp) (maxWidth - 8.dp) / 2 else 149.dp
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Add patient", add, Modifier.width(itemWidth), icon = R.drawable.ic_user_round_plus)
                GlassButton("Book visit", { ledger.show(Sheet.Book(today)) }, Modifier.width(itemWidth), icon = R.drawable.ic_calendar_plus)
                FilledTonalButton({ ledger.show(Sheet.Editor(EntryKind.INCOME)) }, Modifier.width(itemWidth).heightIn(min = 50.dp)) {
                    Glyph(R.drawable.ic_arrow_down_left, 18.dp)
                    Text(" Income")
                }
                FilledTonalButton({ ledger.show(Sheet.Editor(EntryKind.EXPENSE)) }, Modifier.width(itemWidth).heightIn(min = 50.dp)) {
                    Glyph(R.drawable.ic_arrow_up_right, 18.dp)
                    Text(" Expense")
                }
            }
        }
        when (val result = overview) {
            Load.Reading -> Loading()
            Load.Failed -> ReadError(vm::retry)
            is Load.Ready -> {
                val data = result.value
                val register = @Composable { Register(data.stats, all) }
                val calendar = @Composable {
                    Live(now, read = { ledger.repo.counts(now) }) { counts ->
                        GlassCard(Modifier.clickable(onClick = schedule)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Emblem(R.drawable.ic_calendar_days, 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Text("Today’s appointments", Modifier.weight(1f), style = type.titleMedium)
                                AnimatedContent(counts.today, label = "Today") { Text("$it", style = type.headlineSmall) }
                            }
                            AmountLine("Upcoming appointments", counts.upcoming.toString())
                            AmountLine("Completed treatments", counts.completed.toString())
                        }
                    }
                }
                Split(register, calendar)
                Live(read = { ledger.repo.currency }) { currency ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Financial overview", Modifier.weight(1f), style = type.titleLarge)
                        CurrencyPicker(currency)
                    }
                    FinancialOverview(currency, today)
                    Split({
                        GlassCard {
                            DashboardLink("Recent transactions", finance)
                            Live(currency, read = { ledger.repo.rows(LedgerFilter(currency, limit = 5)) }) { rows ->
                                if (rows.isEmpty()) Text("No transactions in $currency yet.", color = colors.onSurfaceVariant)
                                rows.forEach { LedgerItem(it) }
                            }
                        }
                    }, {
                        GlassCard {
                            DashboardLink("Next visits", schedule)
                            Live(now, read = { ledger.repo.upcoming(now, 4) }) { slots ->
                                if (slots.isEmpty()) Text("No upcoming appointments.", color = colors.onSurfaceVariant)
                                slots.forEach { BookingRow(it, true) }
                            }
                        }
                    })
                }
                ClinicTrends(today)
                GlassCard(padding = 14.dp) {
                    DashboardLink("Recently added") { all(false) }
                    if (data.recent.isEmpty()) EmptyState("Your register is empty", "Add your first patient to see their record here.")
                    data.recent.forEach { row -> PatientRow(row, recent = true) { view(row.id, row.archived) } }
                }
            }
        }
    }
}

@Composable
private fun DashboardLink(label: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = type.titleLarge)
        Glyph(R.drawable.ic_arrow_right, tint = colors.primary)
    }
}

@Composable
private fun Register(stats: PatientStats, directory: (Boolean) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
        .background(Brush.linearGradient(listOf(Navy, Color(0xFF075C6B))))) {
        Canvas(Modifier.matchParentSize()) {
            repeat(7) { i ->
                drawCircle(Sea.copy(alpha = .14f), (48 + i * 12).dp.toPx(),
                    Offset(size.width, -14.dp.toPx()), style = Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
            Row(Modifier.fillMaxWidth().clickable { directory(false) }.heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_users_round, 24.dp, Sea)
                Spacer(Modifier.width(12.dp))
                Text("Active patients", Modifier.weight(1f), color = Color.White, style = type.titleMedium)
                AnimatedContent(stats.active, label = "Active") { Text("$it", style = type.headlineMedium, color = Color.White) }
            }
            HorizontalDivider(color = Mist.copy(.2f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f).padding(top = 10.dp)) {
                    Text((stats.active + stats.archived).toString(), color = Color.White, style = type.titleMedium)
                    Text("Total patients", color = Mist, style = type.bodySmall)
                }
                Column(Modifier.weight(1f).padding(top = 10.dp)) {
                    Text(stats.thisMonth.toString(), color = Color.White, style = type.titleMedium)
                    Text("Added this month", color = Mist, style = type.bodySmall)
                }
                Column(Modifier.weight(1f).clickable { directory(true) }.padding(top = 10.dp)) {
                    Text(stats.archived.toString(), color = Color.White, style = type.titleMedium)
                    Text("Archived patients", color = Mist, style = type.bodySmall)
                }
            }
        }
    }
}
