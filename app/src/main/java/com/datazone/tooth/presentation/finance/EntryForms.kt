package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

@Composable
internal fun DateField(label: String, value: String, future: Boolean = false, change: (String) -> Unit) {
    var picker by remember { mutableStateOf(false) }
    GlassTextField(label, value, change, hint = "YYYY-MM-DD", keyboard = KeyboardType.Ascii, trailing = {
        IconButton({ picker = true }) { Glyph(R.drawable.ic_calendar_days, description = "Choose $label") }
    })
    if (picker) ClinicalDatePicker(value, { picker = false }, future) { change(it); picker = false }
}

@Composable
internal fun PatientSelector(person: Person?, select: (Person?) -> Unit) {
    val vm = LocalFinance.current
    var find by remember { mutableStateOf("") }
    if (person != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(person.name + "  ·  " + patientNumber(person.id), Modifier.weight(1f), style = type.titleMedium)
            TextButton({ select(null) }) { Text("Change") }
        }
    } else {
        GlassTextField("Find patient", find, { find = it.take(254) }, icon = R.drawable.ic_search)
        val query = find
        Live(query, read = {
            flow {
                if (query.isNotBlank()) delay(140)
                emitAll(vm.patients.patients(PatientQuery(text = query, limit = 8)))
            }
        }) { matches ->
            if (matches.isEmpty()) Text("No active patients found.", style = type.bodyMedium)
            matches.forEach { item ->
                TextButton({ select(Person(item.id, item.name)) }, Modifier.fillMaxWidth()) {
                    Text(item.name + "  ·  " + patientNumber(item.id), Modifier.weight(1f))
                    Glyph(R.drawable.ic_chevron_right)
                }
            }
        }
    }
}

private fun procedureCategory(item: Procedure) = when (item.code.name) {
    "FILLING" -> "Filling"
    "ROOT_CANAL" -> "Root canal treatment"
    "IMPLANT" -> "Dental implant"
    "EXTRACTED" -> "Tooth extraction"
    else -> "Other services"
}

@Composable
internal fun EntryEditor(form: Sheet.Editor, currency: Tender) {
    val vm = LocalFinance.current
    val kind = form.kind
    val old = form.editing?.entry
    val bill = kind == EntryKind.CHARGE
    val cost = kind == EntryKind.EXPENSE
    var linked by remember { mutableStateOf(bill || form.patient != null || form.invoice != null || old?.patientId != null) }
    var person by remember { mutableStateOf(form.patient ?: form.invoice?.let {
        Person(it.entry.patientId!!, it.patient.orEmpty())
    }) }
    var invoice by remember { mutableStateOf(form.invoice) }
    var procedure by remember { mutableStateOf(form.completed) }
    var convert by remember { mutableStateOf(false) }
    var rate by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf(old?.let { currency.decimal(it.amount) }.orEmpty()) }
    var initial by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(old?.date ?: LocalDate.now().toString()) }
    var description by remember { mutableStateOf(old?.description ?: form.completed?.let { "FDI ${it.fdi} · ${it.code.label} · ${it.examDate}" }.orEmpty()) }
    var supplier by remember { mutableStateOf(old?.supplier.orEmpty()) }
    var method by remember { mutableStateOf(old?.method ?: Method.CASH) }
    var category by remember { mutableStateOf(old?.category ?: form.completed?.let(::procedureCategory) ?: if (cost) expenses.first() else services.first()) }
    var cadence by remember { mutableStateOf(old?.cadence ?: Cadence.ONCE) }
    var discard by remember { mutableStateOf(false) }
    var changeLink by remember { mutableStateOf<Boolean?>(null) }

    fun resetBilling(usePatient: Boolean) {
        linked = usePatient
        person = null
        invoice = null
        procedure = null
        category = services.first()
        convert = false
        rate = ""
        amount = ""
        initial = ""
        description = ""
        method = Method.CASH
        date = LocalDate.now().toString()
        changeLink = null
    }
    fun requestChange(usePatient: Boolean) {
        if (procedure != null || invoice != null || description.isNotBlank() || amount.isNotBlank() ||
            initial.isNotBlank() || category != services.first() || method != Method.CASH ||
            date != LocalDate.now().toString()) changeLink = usePatient
        else resetBilling(usePatient)
    }
    val title = when {
        old != null -> "Edit ${kind.label.lowercase()} #${old.id}"
        bill -> "New invoice"
        cost -> "Record expense"
        linked -> "Record payment"
        else -> "Record income"
    }
    GlassDialog(title, { discard = true }, "Save", vm.saving, vm.error, confirm = {
        vm.save(if (old == null) "${kind.label} recorded" else "Changes saved") {
            if (linked && old == null) {
                require(person != null) { "Choose a patient." }
                require(bill || invoice != null) { "Select an open invoice or create one from the patient profile." }
            }
            val base = old ?: Entry(kind = kind, currency = currency, amount = 0, date = date,
                category = category, patientId = if (linked) person?.id else null,
                invoiceId = invoice?.entry?.id, procedureId = procedure?.changeId)
            val payment = if (initial.isBlank()) 0L else currency.parse(initial)
            val draft = base.copy(amount = if (convert) 0L else currency.parse(amount), date = date.trim(), description = description.trim(),
                method = method, category = invoice?.entry?.category ?: category, supplier = supplier.trim(), cadence = cadence)
            if (convert) vm.repo.convertedPayment(draft, currency.other().parse(amount), rate)
            else vm.repo.save(draft, payment)
        }
    }) {
        if (kind == EntryKind.INCOME && old == null && form.invoice == null && form.patient == null) {
            LabeledSwitch("Apply to a patient invoice", linked, ::requestChange)
        }
        if (old != null) {
            form.editing.patient?.let { Text(it + "  ·  " + patientNumber(old.patientId!!)) }
            old.invoiceId?.let { Text("Invoice #$it  ·  ${old.category}") }
        } else if (linked) {
            if (form.patient == null && form.invoice == null) PatientSelector(person) {
                if (it == null) requestChange(true) else person = it
            } else Text(person!!.name + "  ·  " + patientNumber(person!!.id), style = type.titleMedium)
            person?.let { patient ->
                if (form.completed != null) {
                    Text("Completed · FDI ${form.completed.fdi} · ${form.completed.code.label} · ${form.completed.examDate}")
                } else if (bill) {
                    Live(patient.id, read = { flow { emit(vm.repo.procedures(patient.id)) } }) { done ->
                        if (done.isNotEmpty()) {
                            Text("Completed treatment", style = type.labelLarge)
                            Options(procedure, listOf(null) + done, { option ->
                                option?.let { "FDI ${it.fdi} · ${it.code.labelFor(com.datazone.tooth.domain.chart.RecordType.COMPLETED)} · ${it.examDate}" }
                                    ?: "Manual treatment charge"
                            }, {
                                procedure = it
                                if (it != null) {
                                    category = procedureCategory(it)
                                    description = "FDI ${it.fdi} · ${it.code.label} · ${it.examDate}"
                                }
                            })
                        }
                    }
                } else if (form.invoice == null) {
                    Live(patient.id, currency, read = { vm.repo.invoices(patient.id, currency) }) { list ->
                        val open = list.filter { it.remaining > 0 }
                        if (open.isEmpty()) Text("No unpaid $currency invoices. Create an invoice to charge this patient.")
                        else Options(invoice, open, { it?.invoiceLabel() ?: "Choose invoice" }, { invoice = it })
                    }
                }
            }
        }
        if (cost) {
            Text("Expense category", style = type.labelLarge)
            Live(read = { vm.repo.categories }) { choices -> Options(category, choices, { it }, { category = it }) }
            GlassTextField("Supplier (optional)", supplier, { supplier = it })
            if (old == null) {
                Text("Repeat", style = type.labelLarge)
                Options(cadence, Cadence.entries, Cadence::label, { cadence = it }, icon = R.drawable.ic_repeat_2)
                if (cadence != Cadence.ONCE) Text("Confirm each due expense under Recurring before it counts towards expenses.")
            }
        } else if (bill || !linked) {
            Text("Service", style = type.labelLarge)
            Options(category, services, { it }, { category = it })
        }
        invoice?.let { row ->
            Text(row.invoiceLabel(), style = type.bodyMedium)
            LabeledSwitch("Received in ${currency.other()}", convert) {
                convert = it
                amount = ""
                rate = ""
            }
            if (convert) {
                GlassTextField("LBP per USD", rate, { rate = it }, keyboard = KeyboardType.Decimal)
                val credited = runCatching { currency.convertFromOther(currency.other().parse(amount), rate) }.getOrNull()
                Text("Invoice credit · " + (credited?.let(currency::format) ?: "Check amount and rate"))
            } else TextButton({ amount = currency.decimal(row.remaining) }) { Text("Pay full balance") }
        }
        GlassTextField(if (bill) "Treatment cost ($currency)" else if (convert) "Received (${currency.other()})" else "Amount ($currency)",
            amount, { amount = it }, keyboard = KeyboardType.Decimal)
        if (bill && old == null) {
            GlassTextField("Paid now ($currency, optional)", initial, { initial = it }, keyboard = KeyboardType.Decimal)
            TextButton({ initial = amount }) { Text("Mark paid in full") }
        }
        if (!bill || initial.isNotBlank()) {
            Text("Payment method", style = type.labelLarge)
            Options(method, Method.entries, Method::label, { method = it }, icon = R.drawable.ic_credit_card)
        }
        DateField("Transaction date", date) { date = it }
        GlassTextField("Description", description, { description = it }, lines = 2)
        if (cost) Text("Attach a receipt from the saved expense.", style = type.bodySmall)
    }
    if (discard) GlassDialog("Discard changes?", { discard = false }, "Discard", confirm = { vm.show(null) }) {
        Text("Close without saving this entry?")
    }
    changeLink?.let { usePatient ->
        GlassDialog("Clear billing details?", { changeLink = null }, "Clear details",
            confirm = { resetBilling(usePatient) }) {
            Text("Changing the patient or payment link clears the unsaved amounts, service, date and description.")
        }
    }
}

internal fun LedgerRow.invoiceLabel() = "#${entry.id} · ${entry.category} · ${entry.currency.format(remaining)} due"

@Composable
internal fun BookingEditor(form: Sheet.Book) {
    val vm = LocalFinance.current
    val prior = form.previous?.visit
    var person by remember { mutableStateOf(form.person) }
    var date by remember { mutableStateOf(prior?.date ?: form.date.toString()) }
    var time by remember { mutableStateOf(prior?.let { timeLabel(it.start) } ?: "09:00") }
    var duration by remember { mutableStateOf((prior?.duration ?: 30).toString()) }
    var reason by remember { mutableStateOf(prior?.reason.orEmpty()) }
    var status by remember { mutableStateOf(prior?.status ?: VisitStatus.BOOKED) }
    var changePatient by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    fun close() {
        val changed = person != form.person || date != (prior?.date ?: form.date.toString()) ||
            time != (prior?.let { timeLabel(it.start) } ?: "09:00") || duration != (prior?.duration ?: 30).toString() ||
            reason != prior?.reason.orEmpty() || status != (prior?.status ?: VisitStatus.BOOKED)
        if (changed) discard = true else vm.show(null)
    }
    GlassDialog(if (prior == null) "New appointment" else "Edit appointment", ::close,
        if (status == VisitStatus.CANCELLED) "Cancel visit" else "Save", vm.saving, vm.error, confirm = {
            vm.save("Schedule updated") {
                val id = requireNotNull(prior?.patientId ?: person?.id) { "Choose an active patient." }
                require(time.matches(Regex("[0-9]{2}:[0-9]{2}"))) { "Use 24-hour time, for example 09:30." }
                val start = LocalTime.parse(time)
                vm.repo.book(Visit(prior?.id ?: 0, id, date.trim(), start.hour * 60 + start.minute,
                    duration.toIntOrNull() ?: 0, reason.trim(), status, prior?.revision ?: 1))
            }
        }) {
        if (prior != null) Text(form.previous.name + "  ·  " + patientNumber(prior.patientId))
        else if (form.person != null) Text(form.person.name + "  ·  " + patientNumber(form.person.id))
        else PatientSelector(person) {
            if (it == null && (reason.isNotBlank() || status != VisitStatus.BOOKED)) changePatient = true
            else person = it
        }
        DateField("Appointment date", date, true) { date = it }
        Paired({ GlassTextField("Start time", time, { time = it }, hint = "HH:mm") },
            { GlassTextField("Minutes", duration, { duration = it }, keyboard = KeyboardType.Number) })
        GlassTextField("Reason", reason, { reason = it })
        Options(status, VisitStatus.entries, VisitStatus::label, { status = it })
    }
    if (changePatient) GlassDialog("Change patient?", { changePatient = false }, "Clear details", confirm = {
        reason = ""
        person = null
        status = VisitStatus.BOOKED
        changePatient = false
    }) {
        Text("Keep the time slot and clear the previous patient’s reason and visit status.")
    }
    if (discard) GlassDialog("Discard changes?", { discard = false }, "Discard", confirm = { vm.show(null) }) {
        Text("Close without saving this appointment?")
    }
}

fun timeLabel(minutes: Int): String = LocalTime.of(minutes / 60, minutes % 60).toString()
