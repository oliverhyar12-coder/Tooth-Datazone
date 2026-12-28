package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.repository.LedgerFilter
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate

@Composable
fun PatientFinance(patient: Patient) {
    val vm = LocalFinance.current
    val person = Person(patient.id, patient.info.name)
    key(patient.id) {
        Live(read = { vm.repo.currency }) { currency ->
            GlassCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Billing", Modifier.weight(1f), style = type.titleLarge)
                    CurrencyPicker(currency)
                }
                Live(patient.id, currency, read = { vm.repo.account(patient.id, currency) }) { (cost, paid, invoices) ->
                    AmountLine("Treatment charges", currency.format(cost))
                    AmountLine("Total paid", currency.format(paid), emerald)
                    AmountLine("Remaining balance", currency.format(cost - paid), colors.primary)
                    if (!patient.archived) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ItemisedInvoice(patient, currency)
                        GlassButton("New invoice", { vm.show(Sheet.Editor(EntryKind.CHARGE, person)) }, icon = R.drawable.ic_plus)
                        if (paid < cost) TextButton({ vm.show(Sheet.Editor(EntryKind.INCOME, person)) }) {
                            Text("Record payment")
                        }
                    }
                    if (invoices.isNotEmpty()) {
                        var limit by remember { mutableIntStateOf(4) }
                        HorizontalDivider()
                        Text("Treatment invoices", style = type.titleMedium)
                        invoices.take(limit).forEach { LedgerItem(it) }
                        if (invoices.size > limit) TextButton({ limit += 12 }) { Text("Show more invoices") }
                        if (limit > 4) TextButton({ limit = 4 }) { Text("Show less") }
                    }
                }
            }
            ExpandableCard("Payment history", "Payments and receipts · $currency") {
                var limit by remember { mutableIntStateOf(12) }
                Live(patient.id, currency, limit, read = {
                    vm.repo.rows(LedgerFilter(currency, EntryKind.INCOME, patient = patient.id, limit = limit + 1))
                }) { entries ->
                    if (entries.isEmpty()) Text("No payments recorded.")
                    entries.take(limit).forEach { LedgerItem(it) }
                    if (entries.size > limit) TextButton({ limit += 12 }) { Text("Show more") }
                }
            }
        }
        ExpandableCard("Appointments", "Schedule and visit history") {
            if (!patient.archived) GlassButton("New appointment", { vm.show(Sheet.Book(LocalDate.now(), person)) })
            Live(patient.id, read = { vm.repo.visits(patient.id) }) { bookings ->
                if (bookings.isEmpty()) Text("No appointments recorded.")
                bookings.forEach { BookingRow(it, true) }
            }
        }
    }
}
