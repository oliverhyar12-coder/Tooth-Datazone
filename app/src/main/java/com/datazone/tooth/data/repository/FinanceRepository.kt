package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.domain.safeText
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

data class LedgerFilter(
    val currency: Tender,
    val kind: EntryKind? = null,
    val archive: Boolean = false,
    val patient: Long? = null,
    val range: DateRange? = null,
    val category: String = "",
    val search: String = "",
    val limit: Int = 50,
)

data class Statement(val rows: List<LedgerRow>, val balances: List<Debt>, val report: Report, val currency: Tender)
data class PatientAccount(val cost: Long, val paid: Long, val invoices: List<LedgerRow>)

private const val STALE = "This record changed. Reopen it before continuing."

class FinanceRepository(private val db: ToothDatabase) {
    private val dao = db.finance()
    val currency = dao.currency().map { it ?: Tender.USD }.distinctUntilChanged()
    val categories = dao.categories().map { expenses + it }
    val backup = ClinicBackup(db)
    val care = CareRepository(db)
    val clinical = ClinicalRepository(db)
    val planning = PlanningRepository(db, clinical)
    suspend fun currency(value: Tender) = dao.preference(FinancePreferences(currency = value))
    fun invoices(patient: Long, currency: Tender) = dao.invoices(patient, currency)
    fun account(patient: Long, currency: Tender) = invoices(patient, currency).map { rows ->
        // Do exact arithmetic off the UI thread so any overflow is surfaced by the read error state.
        PatientAccount(
            rows.fold(0L) { total, row -> Math.addExact(total, row.entry.amount) },
            rows.fold(0L) { total, row -> Math.addExact(total, row.paid) },
            rows.sortedBy { it.remaining == 0L },
        )
    }.flowOn(Dispatchers.Default)
    fun outstanding(currency: Tender) = dao.outstanding(currency).distinctUntilChanged()
    fun debts(currency: Tender, limit: Int = -1, offset: Int = 0) = dao.debts(currency, limit, offset)
    fun history(id: Long) = dao.history(id)
    fun recurring(currency: Tender) = dao.recurring(currency)
    fun schedule(day: LocalDate) = dao.schedule(day.toString())
    fun visits(patient: Long) = dao.visits(patient)
    // Only visit counts depend on the clock. Avoid rescanning the entire chart history every minute.
    @OptIn(ExperimentalCoroutinesApi::class)
    fun counts(minutes: Flow<LocalDateTime>): Flow<CalendarCounts> {
        val visits = minutes.flatMapLatest { now ->
            dao.visitCounts(now.toLocalDate().toString(), now.hour * 60 + now.minute)
        }.distinctUntilChanged()
        return combine(visits, dao.completed().distinctUntilChanged()) { visit, completed ->
            CalendarCounts(visit.today, visit.upcoming, completed)
        }
    }
    fun upcoming(now: LocalDateTime, limit: Int) =
        dao.upcoming(now.toLocalDate().toString(), now.hour * 60 + now.minute, limit)
    suspend fun procedures(patient: Long) = dao.procedures(patient)
    suspend fun row(id: Long) = dao.row(id)
    suspend fun image(id: Long) = dao.receipt(id)
    fun rows(filter: LedgerFilter) = with(filter) {
        dao.rows(currency, archive, kind, patient, range?.start?.toString() ?: "0001-01-01",
            range?.end?.toString() ?: "9999-12-31", category, search.trim(), limit)
    }

    fun totals(currency: Tender, range: DateRange) =
        dao.totals(currency, range.start.toString(), range.end.toString())

    suspend fun statement(currency: Tender, range: DateRange) = db.withTransaction {
        val rows = dao.exportRows(currency, range.start.toString(), range.end.toString())
        val records = rows.map { (entry) ->
            Subtotal(entry.date, entry.category, if (entry.kind == EntryKind.INCOME) entry.amount else 0,
                if (entry.kind == EntryKind.EXPENSE) entry.amount else 0)
        }
        Statement(rows, dao.balances(currency), report(range, records), currency)
    }

    suspend fun category(value: String) {
        val name = value.trim()
        require(value.safeText() && name.length in 1..60 && expenses.none { it.equals(name, true) }) { "Choose a new category of up to 60 characters." }
        db.withTransaction {
            val key = name.lowercase(Locale.ROOT)
            require(!dao.categoryKeyExists(key)) { "This category already exists." }
            dao.addCategory(ExpenseCategory(key, name))
        }
    }

    private suspend fun active(id: Long) {
        require(db.patients().snapshot(id)?.archived == false) { "Select an active patient." }
    }

    // A charge establishes a receivable. Only the separate linked payment enters income.
    suspend fun itemize(patient: Long, currency: Tender, category: String, date: String,
        lines: List<InvoiceLine>, method: Method, payment: Long): Long = db.withTransaction {
        val bill = Entry(kind = EntryKind.CHARGE, currency = currency, amount = invoiceTotal(lines),
            patientId = patient, date = date, method = method, category = category,
            description = "Itemised · " + lines.joinToString(", ") { it.procedure }.take(440))
        val id = save(bill, payment)
        lines.forEach { db.clinical().insert(it.copy(id = 0, invoiceId = id)) }
        id
    }

    suspend fun invoice(id: Long, revision: Int) = db.withTransaction {
        val row = requireNotNull(dao.row(id))
        require(row.entry.kind == EntryKind.CHARGE && row.entry.revision == revision && !row.entry.archived)
        Triple(row, db.clinical().lines(id), db.clinical().payments(id))
    }

    fun exchange(id: Long) = db.clinical().exchange(id)

    suspend fun convertedPayment(payment: Entry, original: Long, rate: String) = db.withTransaction {
        require(payment.id == 0L && payment.kind == EntryKind.INCOME && payment.invoiceId != null)
        val id = save(payment.copy(amount = payment.currency.convertFromOther(original, rate)))
        db.clinical().insert(PaymentExchange(id, original, rate))
        id
    }

    suspend fun save(item: Entry, initialPayment: Long = 0): Long = db.withTransaction {
        require(item.description.safeText(true) && item.supplier.safeText() && item.category.safeText()) {
            "Remove control characters from the entry."
        }
        require(item.amount in 1..MAX_AMOUNT && item.description.length <= 500 && item.supplier.length <= 120) {
            "Check the amount, description (500 characters) and supplier (120 characters)."
        }
        val date = LocalDate.parse(item.date)
        require(date.year in 1..9999 && date <= LocalDate.now()) { "Use a transaction date up to today." }
        val before = if (item.id == 0L) null else dao.row(item.id) ?: throw IllegalArgumentException(STALE)
        val old = before?.entry
        require(!item.archived && item.revision == (old?.revision ?: 1) && old?.archived != true) { STALE }
        require(item.imageId == old?.imageId && item.seriesId == old?.seriesId && item.occurrence == (old?.occurrence ?: 0L))
        if (old != null) {
            if (old.kind == EntryKind.INCOME && exchange(old.id).first() != null) {
                require(item.amount == old.amount && item.date == old.date) {
                    "Archive the converted payment before correcting its amount or date."
                }
            }
            if (old.kind == EntryKind.CHARGE && db.clinical().lines(old.id).isNotEmpty()) {
                require(old.amount == item.amount) { "Itemised totals are fixed. Reverse payments before archiving a mistaken bill." }
            }
            require(item.patientId == old.patientId && item.invoiceId == old.invoiceId && item.procedureId == old.procedureId &&
                item.kind == old.kind && item.currency == old.currency && item.cadence == old.cadence) { STALE }
            if (old.cadence != Cadence.ONCE) require(item.date == old.date) { "The start date anchors this series." }
        }
        require(initialPayment in 0..item.amount && (initialPayment == 0L || old == null && item.kind == EntryKind.CHARGE)) {
            "The initial payment must be within the invoice amount."
        }
        item.patientId?.let { active(it) }
        if (item.kind != EntryKind.CHARGE) require(item.procedureId == null)
        if (item.kind != EntryKind.EXPENSE) require(item.cadence == Cadence.ONCE && item.supplier.isEmpty() && item.category in services)
        when (item.kind) {
            EntryKind.CHARGE -> {
                val patient = requireNotNull(item.patientId) { "Choose a patient." }
                require(item.invoiceId == null && item.amount >= (before?.paid ?: 0L)) { "This charge is below payments already received." }
                if (before != null && before.paid > 0) require(item.date == old?.date && item.category == old.category) {
                    "An invoice with payments keeps its original date and category."
                }
                item.procedureId?.let { id ->
                    require(!dao.billed(id, item.id)) { "This procedure has an active invoice." }
                    if (old == null) require(dao.activeProcedure(patient, id)) { "Review the completed procedure." }
                }
            }
            EntryKind.INCOME -> {
                require((item.patientId == null) == (item.invoiceId == null)) { "Select the patient’s invoice." }
                if (item.invoiceId != null) {
                    checkPayment(item, old?.amount ?: 0L)
                    if (old == null || item.amount != old.amount || item.date != old.date ||
                        item.method != old.method || item.description != old.description) {
                        checkDuplicatePayment(item)
                    }
                }
            }
            EntryKind.EXPENSE -> {
                require(item.invoiceId == null && item.patientId == null)
                require(item.category in expenses || dao.knownCategory(item.category)) { "Choose an expense category." }
            }
        }
        val saved = if (old == null) insert(item) else update(item, "Edited")
        if (initialPayment > 0) {
            insert(Entry(kind = EntryKind.INCOME, currency = item.currency, amount = initialPayment,
                date = item.date, category = item.category, method = item.method, description = item.description,
                patientId = item.patientId, invoiceId = saved.id))
        }
        saved.id
    }

    private suspend fun checkPayment(item: Entry, previous: Long) {
        val invoice = dao.row(requireNotNull(item.invoiceId)) ?: throw IllegalArgumentException(STALE)
        val charge = invoice.entry
        require(!charge.archived && charge.kind == EntryKind.CHARGE && item.patientId == charge.patientId &&
            item.currency == charge.currency && item.category == charge.category) { "Review this patient’s invoice." }
        require(item.date >= charge.date) { "Payment predates the invoice." }
        require(item.amount <= invoice.remaining + previous) { "Payment exceeds the outstanding balance." }
    }

    private suspend fun checkDuplicatePayment(item: Entry) {
        val match = dao.matchingPayment(checkNotNull(item.invoiceId), item.id, item.amount,
            item.date, item.method, item.description)
        require(match == null) {
            "Payment #$match already matches. Review the invoice. For a separate payment, add its receipt reference in Description."
        }
    }

    private suspend fun insert(item: Entry): Entry {
        val added = item.copy(id = dao.insert(item))
        dao.log(EntryVersion(added, "Recorded", System.currentTimeMillis()))
        return added
    }

    private suspend fun update(item: Entry, action: String): Entry {
        val updated = item.copy(revision = item.revision + 1)
        check(dao.update(updated) == 1)
        dao.log(EntryVersion(updated, action, System.currentTimeMillis()))
        return updated
    }

    suspend fun archive(item: Entry) = db.withTransaction {
        val current = dao.row(item.id)
        require(current?.entry == item) { STALE }
        require(current!!.paid == 0L) { "Archive the linked payments first." }
        item.patientId?.let { active(it) }
        if (item.archived) {
            if (item.invoiceId != null) {
                checkPayment(item, 0L)
                checkDuplicatePayment(item)
            }
            if (item.procedureId != null) require(!dao.billed(item.procedureId, item.id)) { "This procedure is already billed." }
        }
        update(item.copy(archived = !item.archived), if (item.archived) "Restored" else "Archived")
    }

    suspend fun attach(id: Long, revision: Int, jpeg: ByteArray) = db.withTransaction {
        require(jpeg.size in 1..700_000) { "Choose a smaller receipt." }
        val item = requireNotNull(dao.row(id)).entry
        require(item.kind == EntryKind.EXPENSE && !item.archived && item.revision == revision) { STALE }
        val imageId = dao.attach(ReceiptImage(jpeg = jpeg))
        update(item.copy(imageId = imageId), "Receipt attached")
    }

    suspend fun stopRepeating(item: Entry) = db.withTransaction {
        require(dao.row(item.id)?.entry == item && !item.archived && item.cadence != Cadence.ONCE &&
            item.kind == EntryKind.EXPENSE) { STALE }
        update(item.copy(cadence = Cadence.ONCE), "Recurrence stopped")
        Unit
    }

    suspend fun postNext(series: Recurring) = db.withTransaction {
        val item = series.entry
        require(dao.row(item.id)?.entry == item && !item.archived && item.cadence != Cadence.ONCE &&
            item.kind == EntryKind.EXPENSE && dao.nextIndex(item.id) == series.next) { STALE }
        val due = item.cadence.due(LocalDate.parse(item.date), series.next)
        require(due <= LocalDate.now()) { "This expense is not due yet." }
        insert(item.copy(id = 0, revision = 1, seriesId = item.id, occurrence = series.next,
            date = due.toString(), imageId = null, cadence = Cadence.ONCE))
    }

    suspend fun book(visit: Visit) = db.withTransaction {
        val date = LocalDate.parse(visit.date)
        require(date.year in 1..9999 && visit.start in 0..1439 && visit.duration in 5..720 &&
            visit.start + visit.duration <= 1440 && visit.reason.length in 1..240 && visit.reason.isNotBlank() && visit.reason.safeText(true)) {
            "Check the time, duration and reason (up to 240 characters)."
        }
        if (visit.status != VisitStatus.CANCELLED) active(visit.patientId)
        if (visit.status == VisitStatus.BOOKED || visit.status == VisitStatus.ATTENDED) {
            require(!dao.overlaps(visit.id, visit.date, visit.start, visit.start + visit.duration)) {
                "Another appointment overlaps this time."
            }
        }
        val id = if (visit.id == 0L) {
            require(visit.revision == 1) { STALE }
            dao.book(visit)
        } else {
            val old = dao.visit(visit.id)
            require(old?.revision == visit.revision && old.patientId == visit.patientId) { STALE }
            check(dao.reschedule(visit.copy(revision = visit.revision + 1)) == 1)
            visit.id
        }
        db.care().audit(RecordEvent(patientId = visit.patientId, action = "Visit #$id · ${visit.status.label}",
            detail = "${visit.date} · ${java.time.LocalTime.ofSecondOfDay(visit.start * 60L)} · ${visit.duration} min\n${visit.reason}"))
    }
}
