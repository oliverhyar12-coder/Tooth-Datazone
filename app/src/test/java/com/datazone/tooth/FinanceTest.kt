package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.finance.writeCsv
import com.datazone.tooth.domain.finance.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FinanceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun database() = Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build()
    private val db = database()
    private val repo = FinanceRepository(db)
    private val day = LocalDate.of(2024, 1, 31)
    private val invoice = Entry(kind = EntryKind.CHARGE, amount = 1050, patientId = 1,
        category = services.first(), date = day.toString(), currency = Tender.USD)
    private val expense = Entry(kind = EntryKind.EXPENSE, amount = 130, supplier = "Fixture",
        category = expenses.first(), date = day.toString(), currency = Tender.USD)

    @Before fun setup() = runBlocking {
        LocalClinicRepository(db).initialize(Clinic("Sample Dental", "Test Dentist", "2025550100", "Example Street"))
        LocalPatientRepository(db).add(PatientInfo("Casey Sample", "1986-05-01", phone = "2025550111"))
        Unit
    }
    @After fun close() = db.close()

    @Test fun currencyIsolationAuditAndReversal() = runBlocking {
        val id = repo.save(invoice, 400)
        repo.save(expense)
        repo.save(expense.copy(currency = Tender.LBP, amount = 400000))
        val report = repo.statement(Tender.USD, Period.MONTH.range(day))
        assertEquals(270L, report.report.totals.net)
        assertEquals(650L, report.balances.single().due)
        assertEquals(-400000L, repo.statement(Tender.LBP, Period.DAY.range(day)).report.totals.net)
        val payment = report.rows.single { it.entry.invoiceId == id }.entry
        assertTrue(runCatching { repo.archive(repo.row(id)!!.entry) }.isFailure)
        repo.save(payment.copy(amount = 1050))
        assertTrue(runCatching { repo.save(payment.copy(amount = 100)) }.isFailure)
        assertTrue(repo.debts(Tender.USD).first().isEmpty())
        repo.archive(repo.row(payment.id)!!.entry)
        assertEquals(1050L, repo.debts(Tender.USD).first().single().due)
        repo.archive(repo.row(payment.id)!!.entry)
        assertEquals(listOf("Restored", "Archived", "Edited", "Recorded"), repo.history(payment.id).first().map { it.action })
        assertEquals(1, repo.rows(LedgerFilter(Tender.USD, search = "fixture")).first().size)
    }

    @Test fun dashboardTotalsAndPagesAgreeWithStatementsIncludingArchivedPatients() = runBlocking {
        val patients = LocalPatientRepository(db)
        val second = patients.add(PatientInfo("Casey Sample", "1986-05-02", phone = "2025550165"))
        suspend fun assertOutstanding(currency: Tender, expected: Long) {
            assertEquals(expected, repo.outstanding(currency).first())
            val statement = repo.statement(currency, Period.DAY.range(day))
            assertEquals(expected, statement.balances.sumOf { it.due })
            val pages = (0..2).flatMap { repo.debts(currency, limit = 1, offset = it).first() }
            assertEquals(statement.balances, pages)
        }
        assertOutstanding(Tender.USD, 0)
        val bill = repo.save(invoice, 500)
        repo.save(invoice.copy(patientId = second, amount = 550))
        repo.save(invoice.copy(currency = Tender.LBP, amount = 75000), 50000)
        repo.save(expense)
        repo.save(invoice.copy(kind = EntryKind.INCOME, patientId = null))
        repo.save(invoice, 1050)
        patients.setArchived(second, true)
        assertOutstanding(Tender.USD, 1100)
        assertOutstanding(Tender.LBP, 25000)
        val debts = repo.debts(Tender.USD).first()
        assertEquals(listOf(1L, second), debts.map { it.patientId })
        assertTrue(debts.last().archived)
        val account = repo.account(1, Tender.USD).first()
        assertEquals(2100L, account.cost)
        assertEquals(1550L, account.paid)
        assertEquals(bill, account.invoices.first().entry.id)
        val payment = repo.rows(LedgerFilter(Tender.USD)).first().single { it.entry.invoiceId == bill }.entry
        repo.archive(payment)
        assertOutstanding(Tender.USD, 1600)
        repo.archive(repo.row(bill)!!.entry)
        assertOutstanding(Tender.USD, 550)
        repo.archive(repo.row(bill)!!.entry)
        repo.archive(repo.row(payment.id)!!.entry)
        assertOutstanding(Tender.USD, 1100)
    }

    @Test fun competingPaymentsCannotOverpayOrCrossCurrencies() = runBlocking {
        val id = repo.save(invoice)
        val payment = invoice.copy(kind = EntryKind.INCOME, invoiceId = id)
        assertTrue(runCatching { repo.save(payment.copy(currency = Tender.LBP)) }.isFailure)
        assertTrue(runCatching { repo.save(payment.copy(patientId = 99)) }.isFailure)
        val results = List(2) { async { runCatching { repo.save(payment) } } }.awaitAll()
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(0L, repo.row(id)!!.remaining)
        assertEquals(1050L, repo.statement(Tender.USD, Period.WEEK.range(day)).report.totals.income)
    }

    @Test fun repeatedPartialPaymentRequiresADistinctReference() = runBlocking {
        val id = repo.save(invoice)
        val payment = invoice.copy(kind = EntryKind.INCOME, invoiceId = id, amount = 250)
        val results = List(2) { async { runCatching { repo.save(payment) } } }.awaitAll()
        val recorded = results.single { it.isSuccess }.getOrThrow()
        assertTrue(results.single { it.isFailure }.exceptionOrNull()!!.message!!.contains("Payment #$recorded"))
        assertEquals(800L, repo.row(id)!!.remaining)
        repo.save(payment.copy(description = "Sample receipt 2"))
        assertEquals(550L, repo.row(id)!!.remaining)
        assertEquals(500L, repo.statement(Tender.USD, Period.DAY.range(day)).report.totals.income)
    }

    @Test fun editsAndRestoresCannotReintroduceADuplicatePayment() = runBlocking {
        val id = repo.save(invoice)
        val payment = invoice.copy(kind = EntryKind.INCOME, invoiceId = id, amount = 250)
        val first = repo.save(payment)
        val second = repo.save(payment.copy(description = "Second receipt"))
        val distinct = repo.row(second)!!.entry
        val conflict = runCatching { repo.save(distinct.copy(description = "")) }.exceptionOrNull()
        assertTrue(conflict?.message.orEmpty().contains("Payment #$first"))
        assertEquals(distinct, repo.row(second)!!.entry)
        assertEquals(1, repo.history(second).first().size)
        repo.archive(repo.row(first)!!.entry)
        repo.save(distinct.copy(description = ""))
        val archived = repo.row(first)!!.entry
        val restore = runCatching { repo.archive(archived) }.exceptionOrNull()
        assertTrue(restore?.message.orEmpty().contains("Payment #$second"))
        assertEquals(archived, repo.row(first)!!.entry)
        assertEquals(listOf("Archived", "Recorded"), repo.history(first).first().map { it.action })
        assertEquals(800L, repo.row(id)!!.remaining)
        assertEquals(250L, repo.statement(Tender.USD, Period.DAY.range(day)).report.totals.income)
    }

    @Test fun duplicateExpenseCategoryUsesConsistentFeedback() = runBlocking {
        repo.category("Fixture insurance")
        val duplicate = runCatching { repo.category("FIXTURE INSURANCE") }.exceptionOrNull()
        assertEquals("This category already exists.", duplicate?.message)
        assertEquals(1, repo.categories.first().count { it.equals("Fixture insurance", ignoreCase = true) })
    }

    @Test fun recurringChargesAnchorToMonthEndAndCannotDoublePost() = runBlocking {
        repo.save(expense.copy(cadence = Cadence.MONTHLY))
        val series = repo.recurring(Tender.USD).first().single()
        assertEquals("2024-02-29", repo.postNext(series).date)
        assertTrue(runCatching { repo.postNext(series) }.isFailure)
        assertEquals("2024-03-31", repo.postNext(repo.recurring(Tender.USD).first().single()).date)
        val current = repo.recurring(Tender.USD).first().single()
        repo.stopRepeating(current.entry)
        assertTrue(repo.recurring(Tender.USD).first().isEmpty())
        assertTrue(runCatching { repo.postNext(current) }.isFailure)
        assertEquals(390L, repo.statement(Tender.USD, Period.YEAR.range(day)).report.totals.expense)
        assertEquals("Recurrence stopped", repo.history(current.entry.id).first().first().action)
    }

    @Test fun calendarChecksOverlapAndCancellation() = runBlocking {
        val slot = Visit(patientId = 1, date = day.toString(), start = 540, duration = 45, reason = "Review")
        assertTrue(runCatching { repo.book(slot.copy(revision = 2)) }.isFailure)
        repo.book(slot)
        assertTrue(runCatching { repo.book(slot.copy(start = 555)) }.isFailure)
        val visit = repo.schedule(day).first().single().visit
        repo.book(visit.copy(status = VisitStatus.CANCELLED))
        assertEquals(listOf("Visit #${visit.id} · Cancelled", "Visit #${visit.id} · Booked", "Registered"),
            repo.care.events(1, 10).first().map { it.action })
        repo.book(slot)
        assertEquals(1, repo.counts(flowOf(day.atStartOfDay())).first().today)
    }

    @Test fun encryptedBackupIsAtomicAndRestorable() = runBlocking {
        val password = java.util.UUID.randomUUID().toString()
        val id = repo.save(expense)
        repo.attach(id, 1, byteArrayOf(3, 4, 5))
        repo.save(invoice, 50)
        val output = ByteArrayOutputStream()
        repo.backup.export(password, output)
        val bytes = output.toByteArray()
        assertFalse(bytes.decodeToString().contains("Casey Sample"))
        database().useDatabase { copy ->
            val target = FinanceRepository(copy)
            assertTrue(runCatching { target.backup.restore(password, bytes.copyOf(bytes.size - 1).inputStream()) }.isFailure)
            assertEquals(0L, copy.patients().count().first())
            target.backup.restore(password, bytes.inputStream())
            assertEquals("Casey Sample", copy.patients().find(1).first()!!.name)
            assertEquals(1000L, target.debts(Tender.USD).first().single().due)
            assertArrayEquals(byteArrayOf(3, 4, 5), target.image(1))
            assertTrue(runCatching { target.backup.restore(password, bytes.inputStream()) }.isFailure)
        }
    }

    @Test fun authenticatedBackupWithInvalidPaymentRollsBackRestore() = runBlocking {
        val id = repo.save(invoice)
        // Simulate an inconsistent legacy snapshot without going through the current write validation.
        db.finance().insert(invoice.copy(kind = EntryKind.INCOME, invoiceId = id, amount = 200,
            date = day.minusDays(1).toString()))
        val password = java.util.UUID.randomUUID().toString()
        val output = ByteArrayOutputStream()
        val digest = repo.backup.export(password, output)
        val bytes = output.toByteArray()
        database().useDatabase { target ->
            LocalClinicRepository(target).initialize(Clinic("Recovery Test", "Test Dentist", "2025550100", "Example Road"))
            val recovery = FinanceRepository(target)
            assertEquals(digest, recovery.backup.verify(password, bytes.inputStream()).digest)
            assertTrue(runCatching { recovery.backup.restore(password, bytes.inputStream()) }.isFailure)
            assertEquals(0L, target.patients().count().first())
            assertTrue(recovery.statement(Tender.USD, Period.YEAR.range(day)).rows.isEmpty())
            assertTrue(recovery.backup.history(10).first().isEmpty())
        }
    }

    @Test fun restoreKeepsArchivedPaymentHistoryAfterInvoiceCategoryCorrection() = runBlocking {
        val id = repo.save(invoice, 100)
        val payment = repo.statement(Tender.USD, Period.DAY.range(day)).rows.single { it.entry.invoiceId == id }.entry
        repo.archive(payment)
        repo.save(repo.row(id)!!.entry.copy(category = "Filling"))
        val password = java.util.UUID.randomUUID().toString()
        val output = ByteArrayOutputStream()
        repo.backup.export(password, output)
        database().useDatabase { target ->
            val recovery = FinanceRepository(target)
            recovery.backup.restore(password, output.toByteArray().inputStream())
            assertEquals("Filling", recovery.row(id)!!.entry.category)
            assertTrue(recovery.row(payment.id)!!.entry.archived)
            assertEquals(1050L, recovery.row(id)!!.remaining)
        }
    }

    @Test fun completedProcedureBelongsToExactlyOneActiveInvoice() = runBlocking {
        val dental = LocalDentalRepository(db)
        val exam = dental.create(1, day, Dentition.PERMANENT, "")
        dental.save(1, exam, 0, listOf(Change(16, Finding(Condition.FILLING, type = RecordType.COMPLETED))))
        val completed = repo.procedures(1).single()
        assertEquals(1, repo.counts(flowOf(day.atStartOfDay())).first().completed)
        val charge = invoice.copy(procedureId = completed.changeId, category = "Filling")
        val original = repo.save(charge)
        assertTrue(runCatching { repo.save(charge) }.isFailure)
        assertTrue(repo.procedures(2).isEmpty())
        val corrected = Finding(Condition.FILLING, setOf(Face.O), RecordType.COMPLETED)
        dental.save(1, exam, completed.changeId, listOf(
            Change(16, corrected, ChangeKind.CORRECT, completed.changeId, "Clarify site")))
        val intermediate = repo.procedures(1).single().changeId
        dental.save(1, exam, intermediate, listOf(
            Change(16, corrected.copy(notes = "Example"), ChangeKind.EDIT, intermediate)))
        val latest = charge.copy(procedureId = repo.procedures(1).single().changeId)
        assertTrue(runCatching { repo.save(latest) }.isFailure)
        repo.archive(repo.row(original)!!.entry)
        assertTrue(runCatching { repo.save(charge) }.isFailure)
        val replacement = repo.save(latest)
        assertTrue(runCatching { repo.archive(repo.row(original)!!.entry) }.isFailure)
        assertEquals(replacement, repo.invoices(1, Tender.USD).first().single().entry.id)
        assertEquals(1050L, repo.debts(Tender.USD).first().single().due)
    }

    @Test fun csvPreservesExactAmountsAndProtectsSpreadsheetCells() = runBlocking {
        repo.save(invoice, 500)
        repo.save(expense.copy(description = "=2+3, \"sample\""))
        val data = repo.statement(Tender.USD, Period.MONTH.range(day))
        val bytes = ByteArrayOutputStream()
        writeCsv(data, bytes)
        val csv = bytes.toString("UTF-8")
        assertTrue(csv.contains("\"USD\",\"5.00\""))
        assertTrue(csv.contains("'=2+3, \"\"sample\"\""))
    }
}
