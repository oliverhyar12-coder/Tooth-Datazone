package com.datazone.tooth.presentation.finance

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.flow

@Composable
fun CurrencyPicker(unit: Tender) {
    val vm = LocalFinance.current
    Row(Modifier.clip(MaterialTheme.shapes.large).background(colors.surfaceContainerHighest).padding(3.dp).selectableGroup()) {
        Tender.entries.forEach { tender ->
            val active = unit == tender
            Box(
                Modifier.clip(MaterialTheme.shapes.large).background(if (active) colors.primary else Color.Transparent)
                    .selectable(selected = active, enabled = !vm.saving, role = Role.RadioButton) {
                        if (active) return@selectable
                        vm.save("Showing $tender") { vm.repo.currency(tender) }
                    }.sizeIn(minWidth = 60.dp, minHeight = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(tender.name, style = type.labelLarge, color = if (active) colors.onPrimary else colors.onSurface)
            }
        }
    }
}

@Composable
fun FinancialStatCard(title: String, value: String, icon: Int, tint: Color, modifier: Modifier = Modifier) {
    GlassCard(modifier, padding = 15.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, 18.dp, tint)
            Text(title, style = type.labelMedium, color = colors.onSurfaceVariant)
        }
        AnimatedContent(value, label = title) { number ->
            Text(number, style = if (number.length > 13) type.titleMedium else type.titleLarge, color = tint)
        }
    }
}

@Composable
fun RangeSelector(range: DateRange, change: (DateRange) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) {
        Glyph(R.drawable.ic_calendar_days, 17.dp)
        Spacer(Modifier.width(7.dp))
        Text(if (range.start == range.end) range.start.display() else range.start.display() + " – " + range.end.display(),
            style = type.labelLarge)
        Glyph(R.drawable.ic_chevron_down, 16.dp)
    }
    if (open) {
        var period by remember { mutableStateOf(Period.CUSTOM) }
        var start by remember { mutableStateOf(range.start.toString()) }
        var end by remember { mutableStateOf(range.end.toString()) }
        var error by remember { mutableStateOf<String?>(null) }
        GlassDialog("Reporting period", { open = false }, "Apply range", error = error, confirm = {
            val chosen = runCatching {
                val anchor = LocalDate.parse(start)
                if (period == Period.CUSTOM) DateRange(anchor, LocalDate.parse(end)) else period.range(anchor)
            }.getOrNull()
            if (chosen != null) { change(chosen); open = false } else error = "Choose valid dates in chronological order."
        }) {
            Options(period, Period.entries, Period::label, {
                period = it
                if (it != Period.CUSTOM) start = LocalDate.now().toString()
            })
            DateField(if (period == Period.CUSTOM) "Start date" else "Date in period", start, true) { start = it }
            if (period == Period.CUSTOM) DateField("End date", end, true) { end = it }
        }
    }
}

@Composable
fun AnimatedChart(report: Report, unit: Tender) {
    val income = emerald
    val expense = coral
    val grid = colors.outlineVariant
    val trend = report.trend
    val highest = trend.maxOf { maxOf(it.totals.income, it.totals.expense) }.coerceAtLeast(1)
    var selected by remember(report) { mutableStateOf<Int?>(null) }
    if (report.totals == Totals()) {
        EmptyState("No cash flow yet", "Record income or expenses for this date range.", R.drawable.ic_chart_no_axes_combined)
        return
    }
    val animate = remember(report.range, unit) { Animatable(0f) }
    LaunchedEffect(animate) { animate.animateTo(1f, tween(Glass.motion)) }
    val formatter = remember { DateTimeFormatter.ofPattern("MMM d") }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Income", style = type.labelLarge, color = income)
        Text("Expenses", style = type.labelLarge, color = expense)
    }
    // Ratios are used for drawing only. Monetary values are always integer minor units.
    Box(Modifier.fillMaxWidth().height(142.dp)) {
        Canvas(Modifier.matchParentSize()) {
            val cell = size.width / trend.size
            val stroke = minOf(cell * .24f, 18.dp.toPx())
            repeat(5) { i ->
                val y = size.height * i / 4
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            val line = Path()
            trend.forEachIndexed { i, item ->
                val x = cell * (i + .5f)
                fun height(value: Long) = size.height * .87f * (value.toDouble() / highest).toFloat() * animate.value
                if (selected == i) drawRect(income.copy(.10f), Offset(i * cell, 0f), androidx.compose.ui.geometry.Size(cell, size.height))
                fun bar(center: Float, value: Long, color: Color) {
                    if (value == 0L) return
                    val h = height(value).coerceAtLeast(1.dp.toPx())
                    drawRoundRect(color, Offset(center - stroke / 2, size.height - h),
                        androidx.compose.ui.geometry.Size(stroke, h), androidx.compose.ui.geometry.CornerRadius(stroke / 3))
                }
                bar(x - stroke * .62f, item.totals.income, income)
                bar(x + stroke * .62f, item.totals.expense, expense)
                val y = size.height - height(item.totals.income)
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                drawCircle(income, 3.dp.toPx(), Offset(x, y))
            }
            drawPath(line, income, style = Stroke(1.5.dp.toPx()))
        }
        Row(Modifier.matchParentSize()) {
            trend.forEachIndexed { index, item ->
                val label = "${item.range.start} through ${item.range.end}, income ${unit.format(item.totals.income)}, expenses ${unit.format(item.totals.expense)}"
                Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label }
                    .clickable { selected = if (selected == index) null else index })
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(report.range.start.format(formatter), style = type.labelMedium)
        Text(report.range.end.format(formatter), style = type.labelMedium)
    }
    val segment = selected?.let { trend.getOrNull(it) }
    val amount = segment?.totals ?: report.totals
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (segment == null) "Full period" else "${segment.range.start.display()} – ${segment.range.end.display()}",
            Modifier.weight(1f), style = type.labelMedium,
        )
        IconButton(
            onClick = { selected = selected?.minus(1)?.takeIf { it >= 0 } },
            enabled = selected != null,
        ) { Glyph(R.drawable.ic_chevron_left, description = "Previous chart interval") }
        IconButton(
            onClick = { selected = ((selected ?: -1) + 1).coerceAtMost(trend.lastIndex) },
            enabled = selected != trend.lastIndex,
        ) { Glyph(R.drawable.ic_chevron_right, description = "Next chart interval") }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("In  " + unit.format(amount.income), color = income, style = type.labelLarge)
        Text("Out  " + unit.format(amount.expense), color = expense, style = type.labelLarge)
        Text("Net  " + unit.format(amount.net), style = type.labelLarge)
    }
}

@Composable
fun FinancialOverview(currency: Tender, today: LocalDate, export: Boolean = false) {
    val vm = LocalFinance.current
    val documents = LocalDocuments.current
    var range by remember(today) { mutableStateOf(Period.MONTH.range(today)) }
    Live(currency, today, range, read = { vm.figures(currency, today, range) }) { data ->
        val month = data.current
        val totals = @Composable {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    FinancialStatCard("Today’s income", currency.format(data.today.income), R.drawable.ic_wallet,
                        emerald, Modifier.weight(1f).fillMaxHeight())
                    FinancialStatCard("Pending payments", currency.format(data.outstanding), R.drawable.ic_clock_3,
                        colors.primary, Modifier.weight(1f).fillMaxHeight())
                }
                GlassCard {
                    Text(today.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = type.titleMedium)
                    Text(currency.format(month.net), style = type.headlineMedium)
                    Text("Monthly net profit", color = colors.onSurfaceVariant, style = type.bodyMedium)
                    HorizontalDivider()
                    AmountLine("Income", currency.format(month.income), emerald)
                    AmountLine("Expenses", currency.format(month.expense), coral)
                    AmountLine("Previous month’s net", currency.format(data.previous.net))
                    AmountLine("Change", currency.formatChange(month.net, data.previous.net))
                }
            }
        }
        val graph = @Composable {
            GlassCard {
                Text("Cash flow", style = type.titleLarge)
                RangeSelector(range) { range = it }
                AnimatedChart(data.report, currency)
                if (export) {
                    HorizontalDivider()
                    FlowRow {
                        listOf(Operation.PDF, Operation.CSV).forEach { format ->
                            TextButton({ documents.launch(Transfer(format, currency, range)) }) {
                                Glyph(R.drawable.ic_file_down, 18.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(format.title)
                            }
                        }
                    }
                }
            }
        }
        Split(graph, totals)
        if (export) {
            GlassCard {
                Text("Revenue by service", style = type.titleLarge)
                if (data.report.revenue.isEmpty()) Text("No collections in this period.")
                data.report.revenue.forEach { (label, amount) ->
                    AmountLine(label, currency.format(amount))
                    LinearProgressIndicator(progress = { (amount.toDouble() / data.report.totals.income).toFloat() },
                        modifier = Modifier.fillMaxWidth(), color = emerald)
                }
                HorizontalDivider()
                Text("Expense distribution", style = type.titleLarge)
                if (data.report.distribution.isEmpty()) Text("No expenses in this period.")
                data.report.distribution.forEach { (label, amount) ->
                    AmountLine(label, currency.format(amount))
                    LinearProgressIndicator(
                        progress = { (amount.toDouble() / data.report.totals.expense).toFloat() },
                        Modifier.fillMaxWidth(), color = coral, trackColor = colors.surfaceVariant)
                }
            }
            ExpandableCard("Monthly comparison", today.month.toString().lowercase().replaceFirstChar { it.uppercase() } + " and previous month") {
                AmountLine("Income · current", currency.format(month.income))
                AmountLine("Income · previous", currency.format(data.previous.income))
                AmountLine("Expenses · current", currency.format(month.expense))
                AmountLine("Expenses · previous", currency.format(data.previous.expense))
            }
        }
    }
}

@Composable
fun AmountLine(label: String, value: String, tint: Color = colors.onSurface) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = type.bodyMedium, color = colors.onSurfaceVariant)
        Text(value, Modifier.weight(1.1f), style = type.labelLarge, color = tint,
            textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
