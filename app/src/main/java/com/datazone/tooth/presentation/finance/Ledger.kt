package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

private enum class Tab(val label: String) { ACTIVITY("Activity"), BALANCES("Balances"), REPEAT("Recurring"), REPORTS("Reports") }

@Composable
fun Finance(viewPatient: (Long, Boolean) -> Unit) {
    val vm = LocalFinance.current
    val today by vm.today.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(Tab.ACTIVITY) }
    Live(read = { vm.repo.currency }) { currency ->
        key(currency) {
            ScrollPage {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Finance", Modifier.weight(1f), style = type.headlineMedium)
                    CurrencyPicker(currency)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EntryKind.entries.forEach { kind ->
                        GlassButton(kind.label, { vm.show(Sheet.Editor(kind)) }, icon = R.drawable.ic_plus)
                    }
                }
                Row(Modifier.widthIn(max = 570.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(colors.surface.copy(.68f)).padding(4.dp)) {
                    Tab.entries.forEach { page ->
                        val active = tab == page
                        Box(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                            .background(if (active) colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(active) { tab = page }.heightIn(min = 48.dp),
                            contentAlignment = Alignment.Center) {
                            Text(page.label, style = type.labelMedium,
                                color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                        }
                    }
                }
                when (tab) {
                    Tab.ACTIVITY -> ActivityList(currency)
                    Tab.REPORTS -> FinancialOverview(currency, today, true)
                    Tab.REPEAT -> RecurringList(currency, today)
                    Tab.BALANCES -> BalanceList(currency, viewPatient)
                }
            }
        }
    }
}

@Composable
private fun BalanceList(currency: Tender, viewPatient: (Long, Boolean) -> Unit) {
    val repo = LocalFinance.current.repo
    val size = 40
    var offset by remember(currency) { mutableIntStateOf(0) }
    GlassCard {
        Live(currency, read = { repo.outstanding(currency) }) { total ->
            AmountLine("Outstanding", currency.format(total))
        }
        Live(currency, offset, read = { repo.debts(currency, size + 1, offset) }) { debts ->
            if (debts.isEmpty()) {
                if (offset == 0) EmptyState("All settled", "Open invoices will appear here.", R.drawable.ic_check)
                else LaunchedEffect(offset) { offset -= size }
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 570.dp)) {
                    items(debts.take(size), key = { it.patientId }) { debt ->
                        TextButton({ viewPatient(debt.patientId, debt.archived) }, Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text(debt.name, style = type.titleMedium)
                                Text(patientNumber(debt.patientId) + if (debt.archived) " · Archived" else "",
                                    style = type.bodySmall, color = colors.onSurfaceVariant)
                            }
                            Text(currency.format(debt.due), Modifier.weight(.8f, fill = false))
                            Glyph(R.drawable.ic_chevron_right)
                        }
                    }
                }
                if (offset > 0 || debts.size > size) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                        TextButton({ offset -= size }, enabled = offset > 0) { Text("Previous") }
                        Text("${offset + 1}–${offset + minOf(size, debts.size)}", Modifier.align(Alignment.CenterVertically))
                        TextButton({ offset += size }, enabled = debts.size > size) { Text("Next") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityList(currency: Tender) {
    val vm = LocalFinance.current
    var filter by remember(currency) { mutableStateOf(LedgerFilter(currency)) }
    var size by remember(filter) { mutableIntStateOf(40) }
    val listState = key(filter) { rememberLazyListState() }
    GlassCard {
        GlassTextField("Search transactions", filter.search, { filter = filter.copy(search = it) }, icon = R.drawable.ic_search)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(null) + EntryKind.entries).forEach { kind ->
                FilterChip(filter.kind == kind, { filter = filter.copy(kind = kind, category = "") },
                    { Text(kind?.label ?: "All") })
            }
            FilterChip(filter.archive, { filter = filter.copy(archive = !filter.archive) }, { Text("Archived") })
        }
        if (filter.kind != null) Live(read = { vm.repo.categories }) { options ->
            val values = if (filter.kind == EntryKind.EXPENSE) options else services
            Options(filter.category, listOf("") + values, { it.ifEmpty { "All categories" } },
                { filter = filter.copy(category = it) })
        }
        FlowRow(verticalArrangement = Arrangement.Center) {
            if (filter.range == null) TextButton({ filter = filter.copy(range = Period.MONTH.range(LocalDate.now())) }) {
                Glyph(R.drawable.ic_calendar_days)
                Spacer(Modifier.width(6.dp))
                Text("Filter dates")
            } else {
                RangeSelector(requireNotNull(filter.range)) { filter = filter.copy(range = it) }
                TextButton({ filter = filter.copy(range = null) }) { Text("All dates") }
            }
            TextButton({ vm.show(Sheet.Category) }) { Text("New expense category") }
        }
    }
    Live(filter, size, read = { vm.repo.rows(filter.copy(limit = size + 1)) }) { rows ->
        GlassCard {
            if (rows.isEmpty()) EmptyState("No matching entries", "Record a transaction or change the filters.", R.drawable.ic_wallet)
            else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 570.dp), state = listState) {
                    items(rows.take(size), key = { it.entry.id }) { row ->
                        LedgerItem(row)
                        HorizontalDivider()
                    }
                    if (rows.size > size) item { TextButton({ size += 40 }) { Text("Load more") } }
                }
            }
        }
    }
}

@Composable
private fun RecurringList(currency: Tender, today: LocalDate) {
    val vm = LocalFinance.current
    Live(currency, read = { vm.repo.recurring(currency) }) { rules ->
        if (rules.isEmpty()) EmptyState("No repeating expenses", "Choose a repeat schedule when recording an expense.", R.drawable.ic_repeat_2)
        rules.forEach { rule ->
            val item = rule.entry
            val due = item.cadence.due(LocalDate.parse(item.date), rule.next)
            GlassCard {
                LedgerItem(LedgerRow(item, null, 0))
                Text(item.cadence.label + "  ·  Next due " + due.display())
                if (due <= today) GlassButton("Post expense", { vm.show(Sheet.Repeat(rule)) })
                TextButton({ vm.show(Sheet.Stop(item)) }) { Text("Stop repeating") }
            }
        }
    }
}

@Composable
fun LedgerItem(row: LedgerRow) {
    val vm = LocalFinance.current
    val item = row.entry
    val (icon, color) = when (item.kind) {
        EntryKind.CHARGE -> R.drawable.ic_receipt_text to colors.primary
        EntryKind.INCOME -> R.drawable.ic_arrow_down_left to emerald
        EntryKind.EXPENSE -> R.drawable.ic_arrow_up_right to coral
    }
    Row(Modifier.fillMaxWidth().clickable { vm.show(Sheet.Review(row)) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Glyph(icon, 21.dp, color)
        Column(Modifier.weight(1f)) {
            Text(item.category, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(row.patient, item.supplier.takeIf { it.isNotBlank() }, item.date.displayDate()).joinToString(" · "),
                style = type.bodySmall, color = colors.onSurfaceVariant)
            Text("${item.kind.label} #${item.id}" + if (item.kind == EntryKind.CHARGE) " · " + row.status else "",
                style = type.labelMedium, color = color)
        }
        Column(Modifier.weight(.82f, fill = false), horizontalAlignment = Alignment.End) {
            Text(item.currency.format(item.amount), style = type.labelLarge, color = color)
            if (item.kind == EntryKind.CHARGE && !item.archived) {
                Text(item.currency.format(row.remaining) + " due", style = type.bodySmall)
            }
        }
        Glyph(R.drawable.ic_chevron_right, 16.dp, colors.onSurfaceVariant)
    }
}

@Composable
fun FinanceSheets(vm: FinanceViewModel, clinic: Clinic) {
    val current by vm.sheet.collectAsStateWithLifecycle()
    val close = { vm.show(null) }
    key(current) {
        when (val sheet = current) {
            null -> Unit
            is Sheet.Editor -> {
                val currency = sheet.editing?.entry?.currency ?: sheet.invoice?.entry?.currency
                if (currency == null) Live(read = { vm.repo.currency }) { EntryEditor(sheet, it) }
                else EntryEditor(sheet, currency)
            }
            is Sheet.Book -> BookingEditor(sheet)
            is Sheet.Review -> Review(sheet.row)
            is Sheet.Receipt -> GlassDialog("Expense receipt", close) {
                Live(sheet.imageId, read = {
                    flow {
                        emit(decodePreview(vm.repo.image(sheet.imageId), 1500).asImageBitmap())
                    }.flowOn(Dispatchers.IO)
                }) { bitmap -> Image(bitmap, "Receipt image", Modifier.fillMaxWidth().heightIn(max = 700.dp)) }
            }
            is Sheet.Stop -> GlassDialog("Stop repeating?", close, "Stop", vm.saving, vm.error, confirm = {
                vm.save("Recurring expense stopped") { vm.repo.stopRepeating(sheet.item) }
            }) {
                Text(sheet.item.category + " · " + sheet.item.currency.format(sheet.item.amount))
                Text("This ends the schedule. All recorded expenses stay in your ledger.")
            }
            is Sheet.Repeat -> GlassDialog("Post recurring expense?", close, "Post", vm.saving, vm.error, confirm = {
                vm.save("Expense recorded") { vm.repo.postNext(sheet.rule) }
            }) {
                val item = sheet.rule.entry
                Text(item.category + " · " + item.currency.format(item.amount))
                Text(item.cadence.due(LocalDate.parse(item.date), sheet.rule.next).display())
            }
            is Sheet.Archive -> {
                val item = sheet.row.entry
                val action = if (item.archived) "Restore" else "Archive"
                GlassDialog("$action ${item.kind.label.lowercase()}?", close, action, vm.saving, vm.error, confirm = {
                    vm.save("Entry updated") { vm.repo.archive(item) }
                }) {
                    Text("#${item.id}  ·  ${item.category}  ·  ${item.currency.format(item.amount)}")
                    Text("Archiving removes this entry from totals and preserves its history. Restoring includes it again.")
                    if (item.cadence != Cadence.ONCE) Text("Archiving the first expense also stops future postings.")
                }
            }
            Sheet.Category -> {
                var name by remember { mutableStateOf("") }
                GlassDialog("New expense category", close, "Create", vm.saving, vm.error, confirm = {
                    vm.save("Category created") { vm.repo.category(name) }
                }) { GlassTextField("Category name", name, { name = it }) }
            }
        }
    }
    DocumentConfirmation(clinic)
}

@Composable
private fun Review(row: LedgerRow) {
    val vm = LocalFinance.current
    val documents = LocalDocuments.current
    val item = row.entry
    var audit by remember { mutableStateOf(false) }
    GlassDialog("${item.kind.label} #${item.id}", { vm.show(null) }, busy = vm.saving, error = vm.error) {
        Text(item.currency.format(item.amount), style = type.headlineMedium)
        Text(item.category + "  ·  " + item.date.displayDate())
        row.patient?.let { Text(it + "  ·  " + patientNumber(item.patientId!!)) }
        if (item.kind != EntryKind.CHARGE) Text(item.method.label)
        item.invoiceId?.let { Text("Invoice #$it") }
        if (item.kind == EntryKind.INCOME) Live(item.id, read = { vm.repo.exchange(item.id) }) { exchange ->
            if (exchange != null) Text("Received ${item.currency.other().format(exchange.original)} · ${exchange.lbpPerUsd} LBP per USD")
        }
        item.procedureId?.let { Text("Chart procedure #$it") }
        if (item.description.isNotBlank()) Text(item.description)
        if (item.supplier.isNotBlank()) Text("Supplier  ·  " + item.supplier)
        if (item.archived) Text("Archived", color = colors.error)
        else when (item.kind) {
            EntryKind.CHARGE -> {
                TextButton({ documents.launch(Transfer(Operation.INVOICE, id = item.id, revision = item.revision)) }) {
                    Glyph(R.drawable.ic_file_down)
                    Spacer(Modifier.width(8.dp))
                    Text("Save invoice PDF")
                }
                AmountLine(row.status, item.currency.format(row.remaining) + " due")
                if (row.remaining > 0) GlassButton("Record payment", { vm.show(Sheet.Editor(EntryKind.INCOME, invoice = row)) })
            }
            EntryKind.EXPENSE -> {
                item.imageId?.let { TextButton({ vm.show(Sheet.Receipt(it)) }) { Text("View receipt") } }
                TextButton({ documents.launch(Transfer(Operation.IMAGE, id = item.id, revision = item.revision)) }) {
                    Glyph(R.drawable.ic_image_plus)
                    Spacer(Modifier.width(7.dp))
                    Text(if (item.imageId == null) "Attach receipt" else "Replace receipt")
                }
            }
            EntryKind.INCOME -> FlowRow {
                PrintPayment(row)
                TextButton({ documents.launch(Transfer(Operation.RECEIPT, id = item.id, revision = item.revision)) }) {
                    Text("Save receipt")
                }
            }
        }
        HorizontalDivider()
        FlowRow {
            if (!item.archived) TextButton({ vm.show(Sheet.Editor(item.kind, editing = row)) }) { Text("Edit") }
            TextButton({ vm.show(Sheet.Archive(row)) }) { Text(if (item.archived) "Restore" else "Archive") }
            TextButton({ audit = !audit }) { Text("Audit history") }
        }
        if (audit) Live(item.id, read = { vm.repo.history(item.id) }) { events ->
            events.forEach { event ->
                val saved = event.item
                HorizontalDivider()
                Text("${event.action} · ${event.timestamp.displayTimestamp()}", style = type.labelLarge)
                Text("${saved.date} · ${saved.category} · ${saved.currency.format(saved.amount)}")
                if (saved.kind != EntryKind.CHARGE) Text(saved.method.label)
                if (saved.cadence != Cadence.ONCE) Text(saved.cadence.label)
                if (saved.supplier.isNotEmpty()) Text(saved.supplier)
                if (saved.description.isNotEmpty()) Text(saved.description)
                saved.imageId?.let { TextButton({ vm.show(Sheet.Receipt(it)) }) { Text("Receipt #$it") } }
            }
        }
    }
}
