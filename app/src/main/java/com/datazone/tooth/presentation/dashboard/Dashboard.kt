package com.datazone.tooth.presentation.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            val itemWidth = if (maxWidth < 620.dp) (maxWidth - 8.dp) / 2 else 158.dp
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
                RegisterMetrics(data.stats, all)
                Live(read = { ledger.repo.currency }) { currency ->
                    Split({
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
                    }, {
                        GlassCard {
                            DashboardLink("Next visits", schedule)
                            Live(now, read = { ledger.repo.upcoming(now, 4) }) { slots ->
                                if (slots.isEmpty()) Text("No upcoming appointments.", color = colors.onSurfaceVariant)
                                slots.forEach { BookingRow(it, true) }
                            }
                        }
                    })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Financial overview", Modifier.weight(1f), style = type.titleLarge)
                        CurrencyPicker(currency)
                    }
                    FinancialOverview(currency, today)
                    GlassCard {
                        DashboardLink("Recent transactions", finance)
                        Live(currency, read = { ledger.repo.rows(LedgerFilter(currency, limit = 5)) }) { rows ->
                            if (rows.isEmpty()) Text("No transactions in $currency yet.", color = colors.onSurfaceVariant)
                            rows.forEach { LedgerItem(it) }
                        }
                    }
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

private data class RegisterMetric(
    val label: String,
    val value: Long,
    val icon: Int,
    val tone: MetricTint,
    val archive: Boolean? = null,
)

@Composable
private fun RegisterMetrics(stats: PatientStats, directory: (Boolean) -> Unit) {
    val metrics = listOf(
        RegisterMetric("Active patients", stats.active, R.drawable.ic_users_round, MetricTint.TEAL, false),
        RegisterMetric("Total patients", stats.active + stats.archived, R.drawable.ic_book_user, MetricTint.BLUE),
        RegisterMetric("Added this month", stats.thisMonth, R.drawable.ic_calendar_plus, MetricTint.ORCHID),
        RegisterMetric("Archived patients", stats.archived, R.drawable.ic_archive, MetricTint.AMBER, true),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 720.dp -> 4
            maxWidth >= 290.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            metrics.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { metric ->
                        MetricCard(metric, Modifier.weight(1f), directory)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(metric: RegisterMetric, modifier: Modifier, directory: (Boolean) -> Unit) {
    val ink = metric.tone.ink
    val background = metric.tone.background
    val content: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(metric.icon, 18.dp, ink)
                AnimatedContent(metric.value, label = metric.label) { value ->
                    Text(value.toString(), color = ink, style = type.headlineSmall)
                }
            }
            Text(metric.label, color = ink, style = type.labelMedium)
        }
    }
    if (metric.archive == null) {
        Surface(modifier, shape = MaterialTheme.shapes.large, color = background, content = content)
    } else {
        Surface(
            onClick = { directory(metric.archive) }, modifier = modifier,
            shape = MaterialTheme.shapes.large, color = background, content = content,
        )
    }
}
