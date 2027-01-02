package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.database.Visit
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.finance.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CareTest {
    @Test fun latestReviewAndActiveTasksOnly() = runBlocking {
        val repo = ledger.planning
        val patient = patients.find(1).first()!!
        val plan = care.plan(1, exam, 16, Condition.FILLING, emptySet(), "")
        assertTrue(repo.due(day).first().isEmpty())
        care.advance(1, plan, Stage.SCHEDULED, "Start")
        assertEquals(plan, repo.due(day).first().single().reference)
        val review = MedicalReview(patientId = 1, patientVersion = patient.modifiedAt,
            noAllergies = false, severity = Severity.CAUTION, reviewDue = day.toString(), acknowledged = false)
        ledger.clinical.reviewMedical(review, null)
        val current = ledger.clinical.review(1).first()!!
        assertEquals(setOf("PLAN", "REVIEW"), repo.due(day).first().map { it.source }.toSet())
        ledger.clinical.reviewMedical(review.copy(reviewDue = day.plusDays(1).toString()), current.id)
        care.advance(1, care.pending(1).first().single().step.id, Stage.ONGOING, "Visit")
        val callback = repo.recall(1, RecallReason.CARE, day.toString(), "Example")
        repo.recall(1, RecallReason.CARE, day.toString(), "Cancelled", callback, RecallState.CANCELLED)
        assertTrue(repo.due(day).first().isEmpty())
        assertEquals("REVIEW", repo.due(day.plusDays(1)).first().single().source)
        assertEquals(RecallState.CANCELLED, repo.recalls(1, 10).first().first().recall.recallState)
        assertTrue(care.reminders(day).first().isEmpty())
    }
    @Test fun groupEstimatePartialPaymentAndReopen() = runBlocking {
        val file = "fictional-group-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, ToothDatabase::class.java, file).build()
        try {
            open().useDatabase { store ->
                LocalClinicRepository(store).initialize(Clinic("Test Clinic", "Test Dentist", "2025550100", "Example Road"))
                LocalPatientRepository(store).add(info)
                val chart = LocalDentalRepository(store)
                chart.create(1, day, Dentition.PERMANENT, "")
                val target = chart.exams(1).first().single()
                val finance = FinanceRepository(store)
                val plans = finance.planning
                val id = plans.create(target, listOf(PlannedSite(16, estimate = "100.25"),
                    PlannedSite(26, estimate = "80")), Tender.USD, day.toString())
                assertEquals(18025L, plans.estimate(1, id).total)
                assertTrue(finance.invoices(1, Tender.USD).first().isEmpty())
                assertEquals(2, plans.due(day).first().size)
                val first = plans.groups(1).first().single().courses.first()
                finance.care.advance(1, first.id, Stage.COMPLETED, "Example", target)
                val performed = finance.procedures(1).single().changeId
                assertEquals(16, plans.billable(1, performed).first()!!.fdi)
                val bill = Entry(kind = EntryKind.CHARGE, patientId = 1, category = "Filling", currency = Tender.USD,
                    amount = 10025, date = day.toString(), procedureId = performed)
                finance.save(bill, 3000)
                assertNull(plans.billable(1, performed).first())
                assertTrue(runCatching { finance.save(bill, 3000) }.isFailure)
                chart.save(1, target.id, performed, listOf(Change(16,
                    Finding(Condition.FILLING, setOf(Face.O), RecordType.COMPLETED),
                    ChangeKind.CORRECT, performed, "Clarify site")))
                val corrected = finance.procedures(1).single().changeId
                assertTrue(runCatching { finance.save(bill.copy(procedureId = corrected)) }.isFailure)
                assertNull(plans.billable(1, performed).first())
            }
            open().useDatabase { store ->
                val finance = FinanceRepository(store)
                val group = finance.planning.groups(1).first().single()
                assertEquals(1, group.completed)
                assertEquals(Stage.PLANNED, group.courses.single { it.current.fdi == 26 }.current.step.stage)
                assertEquals(16, finance.procedures(1).single().fdi)
                assertEquals(1, finance.planning.due(day).first().size)
                assertEquals(7025L, finance.invoices(1, Tender.USD).first().single().remaining)
            }
        } finally { context.deleteDatabase(file) }
        Unit
    }

    @Test fun recallAndGroupIsolationAndRecovery() = runBlocking {
        val plans = ledger.planning
        val target = dental.exams(1).first().single()
        val sites = listOf(PlannedSite(16), PlannedSite(26), PlannedSite(16, Condition.CROWN))
        assertTrue(runCatching { plans.create(target.copy(patientId = 2), sites, Tender.USD, null) }.isFailure)
        assertTrue(runCatching { plans.create(target, sites + PlannedSite(99), Tender.USD, null) }.isFailure)
        assertTrue(care.pending(1).first().isEmpty())
        val group = plans.create(target, sites, Tender.USD, null)
        assertTrue(runCatching { plans.estimate(2, group) }.isFailure)
        val reason = RecallReason.CHECKUP
        val original = plans.recall(1, reason, day.minusDays(1).toString(), "Test")
        assertEquals(day.minusDays(1).toString(), plans.due(day).first().single().due)
        assertTrue(runCatching { plans.recall(2, reason, day.toString(), "", original) }.isFailure)
        val rescheduled = plans.recall(1, reason, day.toString(), "Moved", original)
        assertTrue(runCatching { plans.recall(1, reason, day.toString(), "", original) }.isFailure)
        assertEquals(rescheduled, plans.due(day).first().single().reference)
        assertEquals(VisitTime(day.toString(), 570), care.reminders(day).first().single())
        val pass = UUID.randomUUID().toString()
        val data = ByteArrayOutputStream().also { ledger.backup.export(pass, it) }.toByteArray()
        val proof = ledger.backup.verify(pass, data.inputStream())
        assertEquals(9, proof.format)
        database().useDatabase { dest ->
            val restored = FinanceRepository(dest)
            restored.backup.restore(pass, data.inputStream(), proof.digest)
            assertEquals(3, restored.planning.groups(1).first().single().courses.size)
            assertTrue(restored.planning.groups(2).first().isEmpty())
            assertTrue(restored.planning.recalls(1, 10).first().last().replaced)
            restored.planning.recall(1, reason, day.toString(), "Done", rescheduled, RecallState.COMPLETED)
            assertTrue(restored.planning.due(day).first().isEmpty())
            assertTrue(restored.care.reminders(day).first().isEmpty())
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun extendedRestorePinsPreviewAndPreservesClinicalRecords() = runBlocking {
        val plan = care.plan(1, exam, 55, Condition.FILLING, emptySet(), "")
        care.advance(1, plan, Stage.SCHEDULED, "Example")
        val member = patients.find(1).first()!!
        val clinic = ledger.clinical
        clinic.reviewMedical(MedicalReview(patientId = 1, patientVersion = member.modifiedAt,
            noAllergies = false, severity = Severity.CRITICAL, reviewDue = day.toString(), acknowledged = true), null)
        val course = clinic.courses(1).first().single()
        clinic.describe(1, course, PlanDetail(planId = plan, priority = Priority.SOON, description = "Example",
            currency = Tender.LBP, estimate = 1234, actual = null, starts = null, expected = null), null)
        clinic.session(1, course, day.toString(), "Reviewed")
        val bmp = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        clinic.photo(1, ClinicalPhoto(0, Phase.AFTER, day.toString(), plan, 55, "Example"), bytes)
        val file = clinic.photos(1, false, plan, 1).first().single().photo.fileId
        clinic.annotate(1, PhotoMark(fileId = file, xPermille = 41, yPermille = 72, notes = "Sample"))
        val rx = clinic.issue(member, "Example", "Test", listOf(Medicine(0, 0, "Example", "Sample", "Test", "Synthetic")))
        val invoice = ledger.itemize(1, Tender.USD, services.first(), day.toString(),
            listOf(InvoiceLine(0, 0, "Sample", 2, 200, 0, 20)), Method.CASH, 0)
        val pay = ledger.convertedPayment(Entry(kind = EntryKind.INCOME, patientId = 1, currency = Tender.USD,
            amount = 0, invoiceId = invoice, category = services.first(), date = day.toString()), 89500, "89500")
        val pass = UUID.randomUUID().toString()
        val archive = ByteArrayOutputStream().also { ledger.backup.export(pass, it) }.toByteArray()
        val proof = ledger.backup.verify(pass, archive.inputStream())
        assertEquals(8, proof.format)
        assertEquals(1L, proof.photos)
        assertEquals(1L, proof.prescriptions)
        database().useDatabase { target ->
            val other = FinanceRepository(target)
            assertTrue(runCatching { other.backup.restore(pass, archive.inputStream(), "wrong") }.isFailure)
            assertEquals(0L, LocalPatientRepository(target).count().first())
            other.backup.restore(pass, archive.inputStream(), proof.digest)
            assertEquals(320L, other.row(invoice)!!.remaining)
            assertEquals("89500", other.exchange(pay).first()!!.lbpPerUsd)
            assertEquals(1, other.invoice(invoice, 1).second.size)
            assertTrue(other.clinical.review(1).first()!!.acknowledged)
            assertEquals("Reviewed", other.clinical.sessions(plan, 1).first().single().notes)
            assertEquals(1234L, other.clinical.detail(plan).first()!!.estimate!!)
            assertEquals("Sample", other.clinical.marks(file).first().single().notes)
            assertArrayEquals(care.read(1, file), other.care.read(1, file))
            assertEquals(clinic.prescription(1, rx), other.clinical.prescription(1, rx))
        }
    }

    @Test fun convertedPaymentUsesOneLedgerAtItsOriginalRate() = runBlocking {
        val invoice = ledger.save(Entry(kind = EntryKind.CHARGE, patientId = 1, currency = Tender.USD, amount = 500,
            category = services.first(), date = day.toString()))
        val pay = Entry(kind = EntryKind.INCOME, patientId = 1, currency = Tender.USD, amount = 0,
            invoiceId = invoice, category = services.first(), date = day.toString())
        val payment = ledger.convertedPayment(pay, 89500, "89500")
        assertEquals(400, ledger.row(invoice)!!.remaining)
        assertEquals("89500", ledger.exchange(payment).first()!!.lbpPerUsd)
        val range = DateRange(day, day)
        assertEquals(100L, ledger.statement(Tender.USD, range).report.revenue.getValue(services.first()))
        assertTrue(ledger.statement(Tender.LBP, range).report.revenue.isEmpty())
        assertTrue(runCatching { ledger.convertedPayment(pay, 89500, "89500") }.isFailure)
        assertTrue(runCatching { ledger.save(ledger.row(payment)!!.entry.copy(amount = 50)) }.isFailure)
    }
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun issuedDocumentsKeepPatientAndFinancialIdentity() = runBlocking {
        val person = patients.find(1).first()!!
        val clinic = ledger.clinical
        val medicine = com.datazone.tooth.data.database.Medicine(medication = "Fictional example", dosage = "Sample",
            frequency = "Test frequency", duration = "Test duration")
        assertTrue(runCatching { clinic.issue(person, "Test", "", listOf(medicine.copy(dosage = ""))) }.isFailure)
        val id = clinic.issue(person, "Test", "Synthetic", listOf(medicine))
        assertTrue(runCatching { clinic.prescription(2, id) }.isFailure)
        assertEquals(medicine.medication, clinic.prescription(1, id).second.single().medication)
        val line = com.datazone.tooth.data.database.InvoiceLine(procedure = "Example", quantity = 2, price = 700,
            discount = 150, tax = 50)
        val bill = ledger.itemize(1, Tender.USD, services.first(), day.toString(), listOf(line, line), Method.CARD, 100)
        val (row, lines, receipts) = ledger.invoice(bill, 1)
        assertEquals(2600L, row.entry.amount)
        assertEquals(2500L, row.remaining)
        assertEquals(100L, receipts.single().amount)
        assertTrue(runCatching { ledger.save(row.entry.copy(amount = 3000)) }.isFailure)
        assertTrue(runCatching { invoiceTotal(listOf(line.copy(discount = 1500))) }.isFailure)
        assertEquals(row.entry.amount, invoiceTotal(lines))
    }
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun photoStoresClinicalCopyAndRetainsArchivedMarks() = runBlocking {
        val bitmap = android.graphics.Bitmap.createBitmap(50, 60, android.graphics.Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val clinic = ledger.clinical
        val plan = care.plan(1, exam, 55, Condition.FILLING, emptySet(), "")
        val row = com.datazone.tooth.data.database.ClinicalPhoto(0, com.datazone.tooth.data.database.Phase.BEFORE,
            day.toString(), plan, 55, "Sample")
        assertTrue(runCatching { clinic.photo(2, row, bytes.clone()) }.isFailure)
        clinic.photo(1, row, bytes)
        val id = clinic.photos(1, false, plan, 5).first().single().photo.fileId
        clinic.annotate(1, com.datazone.tooth.data.database.PhotoMark(fileId = id, xPermille = 100, yPermille = 200, notes = "Sample"))
        care.archive(1, id, true)
        assertTrue(clinic.photos(1, false, plan, 5).first().isEmpty())
        care.archive(1, id, false)
        assertEquals("Sample", clinic.marks(id).first().single().notes)
        assertTrue(clinic.photos(2, false, null, 5).first().isEmpty())
    }

    @Test fun stablePlanAndMedicalReviewIsolation() = runBlocking {
        val root = care.plan(1, exam, 55, Condition.FILLING, emptySet(), "")
        val next = care.advance(1, root, Stage.SCHEDULED, "")
        val hold = care.advance(1, next, Stage.HOLD, "")
        val id = care.advance(1, hold, Stage.ONGOING, "Resume")
        val clinic = ledger.clinical
        val course = clinic.courses(1).first().single()
        assertEquals(root, course.id)
        assertEquals(id, course.current.step.id)
        assertTrue(runCatching { clinic.session(2, course, day.toString(), "Wrong") }.isFailure)
        clinic.session(1, course, day.toString(), "Session")
        assertEquals("Session", clinic.sessions(root, 5).first().single().notes)
        val review = com.datazone.tooth.data.database.MedicalReview(patientId = 1,
            patientVersion = patients.find(1).first()!!.modifiedAt, noAllergies = false,
            severity = com.datazone.tooth.data.database.Severity.CRITICAL, reviewDue = day.toString(), acknowledged = false)
        assertTrue(runCatching { clinic.reviewMedical(review, null) }.isFailure)
        clinic.reviewMedical(review.copy(acknowledged = true), null)
        assertTrue(runCatching { clinic.reviewMedical(review.copy(acknowledged = true), null) }.isFailure)
    }
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun database() = Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build()
    private val db = database()
    private val patients = LocalPatientRepository(db)
    private val dental = LocalDentalRepository(db)
    private val ledger = FinanceRepository(db)
    private val care = ledger.care
    private val day = LocalDate.now()
    private val info = PatientInfo("Taylor Sample", day.minusYears(10).toString(), Gender.FEMALE,
        phone = "2025550119", alerts = "Synthetic alert", dentalHistory = "Sample prior care", allergies = "Sample allergy")
    private var exam = 0L

    @Before fun init() = runBlocking {
        LocalClinicRepository(db).initialize(Clinic("Test Clinic", "Test Dentist", "2025550100", "Example Road"))
        patients.add(info)
        patients.add(PatientInfo("Casey Example", "1991-01-14", phone = "2025550121"))
        exam = dental.create(1, day, Dentition.MIXED, "Example")
    }

    @After fun close() = db.close()

    @Test fun completeOnceAndInvoiceExactlyOnce() = runBlocking {
        val first = care.plan(1, exam, 55, Condition.FILLING, setOf(Face.O), "Sample")
        care.plan(1, exam, 55, Condition.CROWN, emptySet(), "")
        val start = care.advance(1, first, Stage.ONGOING, "")
        assertTrue(runCatching { care.advance(1, first, Stage.ONGOING, "") }.isFailure)
        val target = dental.exams(1).first().single()
        assertTrue(runCatching { care.advance(2, start, Stage.COMPLETED, "", target) }.isFailure)
        care.advance(1, start, Stage.COMPLETED, "Finished", target)
        assertTrue(runCatching { care.advance(1, start, Stage.COMPLETED, "", target) }.isFailure)
        val completed = ledger.procedures(1).single()
        assertEquals(55, completed.fdi)
        assertEquals(setOf(Face.O), dental.revisions(1, exam).first().single().finding!!.faces)
        assertEquals(1, care.pending(1).first().size)
        val stats = care.trends(day).first()
        assertEquals(1L, stats.completed)
        assertEquals(2L, stats.tracked)
        assertEquals(2L, stats.months.last().second)
        assertEquals("Filling" to 1L, stats.procedures.single())
        assertEquals(4, care.timeline(1, 50).first().size)
        assertTrue(care.timeline(2, 50).first().isEmpty())
        val charge = Entry(kind = EntryKind.CHARGE, currency = Tender.USD, amount = 12020, date = day.toString(),
            category = "Filling", procedureId = completed.changeId, patientId = 1)
        ledger.save(charge, 3010)
        assertTrue(runCatching { ledger.save(charge) }.isFailure)
        assertEquals(9010L, ledger.debts(Tender.USD).first().single().due)
        assertEquals(3010L, ledger.statement(Tender.USD, Period.MONTH.range(day)).report.totals.income)
    }

    @Test fun sameDayPlanCannotBeCompletedInAnEarlierExam() = runBlocking {
        val earlier = dental.exams(1).first().single()
        val later = dental.create(1, day, Dentition.MIXED, "Follow-up")
        val plan = care.plan(1, later, 55, Condition.CROWN, emptySet(), "")
        assertTrue(runCatching { care.advance(1, plan, Stage.COMPLETED, "", earlier) }.isFailure)
        assertEquals(plan, care.pending(1).first().single().step.id)
        assertTrue(dental.revisions(1, earlier.id).first().isEmpty())
        assertTrue(ledger.procedures(1).isEmpty())
        val origin = dental.exams(1).first().single { it.id == later }
        care.advance(1, plan, Stage.COMPLETED, "", origin)
        assertTrue(care.pending(1).first().isEmpty())
        assertEquals(55, ledger.procedures(1).single().fdi)
    }

    @Test fun invalidPlanOrIncompatibleCompletionRollsBack() = runBlocking {
        assertTrue(runCatching { care.plan(2, exam, 55, Condition.CROWN, emptySet(), "") }.isFailure)
        assertTrue(runCatching { care.plan(1, exam, 55, Condition.FILLING, setOf(Face.I), "") }.isFailure)
        assertTrue(runCatching { care.plan(1, exam, 59, Condition.CROWN, emptySet(), "") }.isFailure)
        val step = care.plan(1, exam, 55, Condition.FILLING, setOf(Face.O), "")
        dental.save(1, exam, 0, listOf(Change(55, Finding(Condition.MISSING))))
        val target = dental.exams(1).first().single()
        assertTrue(runCatching { care.advance(1, step, Stage.COMPLETED, "", target) }.isFailure)
        assertEquals(step, care.pending(1).first().single().step.id)
        assertEquals(1, dental.exams(1).first().single().count)
        assertTrue(runCatching { care.advance(1, step, Stage.CANCELLED, "") }.isFailure)
        care.advance(1, step, Stage.CANCELLED, "Patient decision")
        assertEquals(0L, care.trends(day).first().tracked)
    }

    @Test fun filtersAuditAndArchive() = runBlocking {
        val query = PatientQuery(filters = RegisterFilters(Gender.FEMALE, true, true, true, true, true))
        assertTrue(patients.patients(query).first().isEmpty())
        val plan = care.plan(1, exam, 11, Condition.CROWN, emptySet(), "")
        assertEquals(1L, patients.patients(query).first().single().id)
        patients.edit(1, info.copy(notes = "Example change", alerts = "Updated alert"))
        assertTrue(care.events(1, 3).first().first().detail.contains("Synthetic alert"))
        patients.setArchived(1, true)
        assertTrue(patients.patients(query).first().isEmpty())
        assertEquals(1L, patients.patients(query.copy(archived = true)).first().single().id)
        assertTrue(runCatching { care.advance(1, plan, Stage.ONGOING, "") }.isFailure)
        patients.setArchived(1, false)
        assertEquals("Restored", care.events(1, 1).first().single().action)
        assertTrue(info.copy(alerts = "a".repeat(501)).errors().containsKey(Field.ALERTS))
    }

    @Test fun appointmentsCheckEndPointsEditsAndStatus() = runBlocking {
        val visit = Visit(patientId = 1, date = day.toString(), start = 480, duration = 30, reason = "Review")
        ledger.book(visit)
        ledger.book(visit.copy(patientId = 2, start = 510))
        val prior = ledger.visits(1).first().single().visit
        assertTrue(runCatching { ledger.book(prior.copy(start = 501)) }.isFailure)
        assertEquals(2, care.calendar(CalendarMode.WEEK.range(day)).first().size)
        assertEquals(2, care.calendar(CalendarMode.MONTH.range(day)).first().size)
        assertEquals(2, care.reminders(day).first().size)
        ledger.book(prior.copy(status = VisitStatus.CANCELLED))
        assertEquals(1, care.reminders(day).first().size)
        assertTrue(runCatching { ledger.book(prior.copy(duration = 10)) }.isFailure)
        assertTrue(care.events(1, 3).first().first().action.contains("Cancelled"))
    }

    @Test fun laterExamCompletionRestoresAndForeignCompletionIsRejected() = runBlocking {
        val plan = care.plan(1, exam, 11, Condition.CROWN, emptySet(), "")
        val later = dental.create(1, day, Dentition.PERMANENT, "Follow-up")
        val followUp = dental.exams(1).first().single { it.id == later }
        val completed = care.advance(1, plan, Stage.COMPLETED, "Recorded on follow-up", followUp)
        val phrase = UUID.randomUUID().toString()
        val archive = ByteArrayOutputStream()
        ledger.backup.export(phrase, archive)
        database().useDatabase { copy ->
            val restored = FinanceRepository(copy)
            restored.backup.restore(phrase, archive.toByteArray().inputStream())
            assertEquals(1L, restored.care.trends(day).first().completed)
            assertEquals(11, restored.procedures(1).single().fdi)
        }

        // Simulate a structurally valid but incorrectly linked legacy import.
        val unrelated = dental.create(2, day, Dentition.PERMANENT, "")
        dental.save(2, unrelated, 0, listOf(Change(11, Finding(Condition.CROWN, emptySet(), RecordType.COMPLETED))))
        val other = ledger.procedures(2).single().changeId
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            db.openHelper.writableDatabase.execSQL("UPDATE treatment_steps SET performedId=? WHERE id=?", arrayOf(other, completed))
        }
        archive.reset()
        ledger.backup.export(phrase, archive)
        database().useDatabase { copy ->
            val restored = FinanceRepository(copy)
            assertTrue(runCatching { restored.backup.restore(phrase, archive.toByteArray().inputStream()) }.isFailure)
            assertEquals(0L, copy.patients().count().first())
        }
    }

    @Test fun legacyEncryptedBackupKeepsChartAndFinancialRecords() = runBlocking {
        val phrase = UUID.randomUUID().toString()
        val output = ByteArrayOutputStream()
        ledger.book(Visit(patientId = 1, date = day.toString(), start = 630, duration = 30, reason = "Review"))
        ledger.save(Entry(kind = EntryKind.CHARGE, currency = Tender.USD, amount = 6500, date = day.toString(),
            category = "Filling", patientId = 1), 2500)
        VersionFourWriter(db).export(phrase, output)
        database().useDatabase { copy ->
            val restored = FinanceRepository(copy)
            restored.backup.restore(phrase, output.toByteArray().inputStream())
            assertEquals(info.copy(alerts = "", dentalHistory = ""), LocalPatientRepository(copy).find(1).first()!!.info)
            assertEquals(exam, LocalDentalRepository(copy).exams(1).first().single().id)
            assertEquals(4000L, restored.debts(Tender.USD).first().single().due)
            assertEquals(630, restored.visits(1).first().single().visit.start)
            assertTrue(restored.care.events(1, 10).first().isEmpty())
        }
    }

    @Test fun positionFindingsSurviveBackupAndCorrectionsWithoutLeakingAcrossPatients() = runBlocking {
        val phrase = UUID.randomUUID().toString()
        val output = ByteArrayOutputStream()
        ledger.backup.export(phrase, output)
        assertEquals("TDZ5", String(output.toByteArray(), 0, 4, Charsets.US_ASCII))
        dental.save(1, exam, 0, listOf(Change(21, Finding(Condition.MESIAL_OUT))))
        val original = dental.revisions(1, exam).first().single()
        val correction = Change(21, Finding(Condition.DISTAL_OUT), ChangeKind.CORRECT, original.id, "Wrong edge")
        dental.save(1, exam, original.id, listOf(correction, Change(55, Finding(Condition.INNER_TILT))))
        val other = dental.create(2, day, Dentition.MIXED, "")
        output.reset()
        ledger.backup.export(phrase, output)
        val bytes = output.toByteArray()
        assertEquals("TDZ6", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals(2L, ledger.backup.verify(phrase, bytes.inputStream()).patients)
        database().useDatabase { copy ->
            FinanceRepository(copy).backup.restore(phrase, bytes.inputStream())
            val restored = LocalDentalRepository(copy)
            val records = restored.revisions(1, exam).first()
            assertEquals(original, records.first())
            assertEquals(listOf(Condition.DISTAL_OUT, Condition.INNER_TILT), records.active().map { it.finding!!.condition })
            assertTrue(restored.revisions(2, exam).first().isEmpty())
            assertTrue(restored.revisions(2, other).first().isEmpty())
        }
        bytes[3] = '5'.code.toByte()
        assertTrue(runCatching { ledger.backup.verify(phrase, bytes.inputStream()) }.isFailure)
    }

    @Test fun fullSizeDocumentReadsAllPartsAndDetectsAMissingMiddlePart() = runBlocking {
        val pdf = ByteArray(CareRepository.MAX_FILE_BYTES) { (it % 241).toByte() }
        "%PDF-1.5".toByteArray().copyInto(pdf)
        val id = care.attach(1, "Synthetic PDF", "application/pdf", pdf)
        assertArrayEquals(pdf, care.read(1, id))
        db.withTransaction {
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM clinical_file_parts WHERE fileId=? AND position=2", arrayOf(id))
        }
        assertTrue(runCatching { care.read(1, id) }.isFailure)
        assertTrue(runCatching { care.read(2, id) }.isFailure)
    }

    @Test fun preUpdateBackupIsVerifiedAndKeptSeparateFromScheduledCopies() = runBlocking {
        val root = File(context.cacheDir, "update-backup-${UUID.randomUUID()}")
        try {
            val backups = BackupSchedule(root, TestDeviceKeys())
            val phrase = UUID.randomUUID().toString()
            val scheduled = backups.enable(ledger.backup, 7, phrase).snapshots.single()
            val first = ledger.planning.recall(1, RecallReason.POST_OP, day.toString(), "Fictional note")
            backups.beforeUpdate(ledger.backup, phrase)
            val copies = backups.disable().snapshots
            assertTrue(scheduled in copies)
            val update = copies.single { it != scheduled }
            val output = ByteArrayOutputStream()
            val digest = backups.copy(update, output)
            val payload = output.toByteArray()
            assertFalse(payload.decodeToString().contains("Fictional note"))
            assertEquals(digest, ledger.backup.verify(phrase, payload.inputStream()).digest)
            assertTrue(runCatching { backups.beforeUpdate(ledger.backup, "short") }.isFailure)
            assertEquals(copies, backups.disable().snapshots)
            database().useDatabase { target ->
                val restored = FinanceRepository(target)
                restored.backup.restore(phrase, payload.inputStream(), digest)
                assertEquals(first, restored.planning.recalls(1, 8).first().single().recall.id)
                assertEquals(info, LocalPatientRepository(target).find(1).first()!!.info)
            }
        } finally {
            root.deleteRecursively()
        }
        Unit
    }

    @Test fun attachmentAndTreatmentSurviveEncryptedRotation() = runBlocking {
        val pdf = "%PDF-1.7\n".toByteArray() + ByteArray(610000) { it.toByte() }
        val id = care.attach(1, "Example document", "application/pdf", pdf)
        assertTrue(runCatching { care.read(2, id) }.isFailure)
        care.archive(1, id, true)
        assertTrue(runCatching { care.read(1, id) }.isFailure)
        care.archive(1, id, false)
        val step = care.plan(1, exam, 55, Condition.SEALANT, setOf(Face.O), "Example")
        val folder = File(context.noBackupFilesDir, UUID.randomUUID().toString())
        val backups = BackupSchedule(folder, TestDeviceKeys())
        val phrase = UUID.randomUUID().toString()
        val created = backups.enable(ledger.backup, 1, phrase).snapshots.single()
        assertEquals(listOf(created), backups.checkDue(ledger.backup, created + 1).snapshots)
        care.advance(1, step, Stage.ONGOING, "Next")
        val copies = backups.checkDue(ledger.backup, created + 86_400_001L).snapshots
        assertEquals(2, copies.size)
        assertEquals(0, backups.disable().days)
        val out = ByteArrayOutputStream()
        backups.copy(copies.first(), out)
        assertFalse(out.toByteArray().decodeToString().contains("Taylor Sample"))
        database().useDatabase { copy ->
            val restore = FinanceRepository(copy)
            val bad = out.toByteArray().also { it[100] = (it[100].toInt() xor 1).toByte() }
            assertTrue(runCatching { restore.backup.restore(phrase, bad.inputStream()) }.isFailure)
            assertEquals(0L, copy.patients().count().first())
            restore.backup.restore(phrase, out.toByteArray().inputStream())
            assertArrayEquals(pdf, restore.care.read(1, id))
            assertEquals(Stage.ONGOING, restore.care.pending(1).first().single().step.stage)
            assertEquals(info, LocalPatientRepository(copy).find(1).first()!!.info)
            assertEquals(4, restore.care.events(1, 10).first().size)
        }
    }
}
