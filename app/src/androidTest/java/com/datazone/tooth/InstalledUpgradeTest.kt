package com.datazone.tooth

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import com.datazone.tooth.core.VisitReminders
import com.datazone.tooth.data.database.VisitTime
import java.time.LocalDateTime
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.finance.writeReceipt
import com.datazone.tooth.presentation.finance.writeReport
import com.datazone.tooth.presentation.finance.writeInvoice
import java.io.ByteArrayOutputStream
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.database.Visit
import com.datazone.tooth.data.repository.FinanceRepository
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.domain.chart.*
import java.time.LocalDate
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Only for disposable v1, v2 and v3 fictional clinics. Run the two phases as
 * separate instrumentation processes, with an explicit force-stop in between.
 */
@RunWith(AndroidJUnit4::class)
class InstalledUpgradeTest {
    @Test fun upgradeInAirplaneMode() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("fictionalV1")
        val chartPhase = args.getString("fictionalV2")
        val financePhase = args.getString("fictionalV3")
        assumeTrue(listOfNotNull(phase, chartPhase, financePhase).singleOrNull() in listOf("write", "verify"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: SessionViewModel
            scenario.onActivity {
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                vm = ViewModelProvider(it)[SessionViewModel::class.java]
            }
            withTimeout(300_000) { vm.gate.first { it is Gate.Locked } }
            if (args.getString("checkPin") == "yes") {
                scenario.onActivity { vm.login("489271") }
                withTimeout(300_000) { vm.busy.first { !it } }
                assertTrue(vm.gate.value is Gate.Locked)
                assertTrue(vm.message.value?.startsWith("Incorrect PIN") == true)
            }
            scenario.onActivity { vm.login("794261") } // DeviceSecurityTest's synthetic fixture
            val session = withTimeout(300_000) { vm.gate.first { it is Gate.Open } } as Gate.Open
            val repo = session.patients
            check(session.clinic == Clinic("Fictional Dental", "Example Dentist", "2025550100", "Example Road"))
            val v1 = repo.find(1).first()!!
            check(v1.info == PatientInfo("Fictional Patient", "1988-02-29", phone = "2025550104",
                notes = "Fictional note for testing"))
            val sample = PatientInfo("Avery Example", "1986-03-26", Gender.OTHER, "2025550182",
                email = "avery@example.org", address = "Fictional Road", emergencyContact = "Example contact")
            val updated = sample.copy(bloodType = BloodType.A_NEG, allergies = "Sample allergy",
                medications = "Sample medicine", chronicDiseases = "Example condition",
                surgeries = "Example procedure", medicalHistory = "Sample history", notes = "Test clinical note")
            if (phase == "write") {
                check(repo.count().first() == 1L)
                val id = repo.add(sample)
                repo.edit(id, updated)
                repo.setArchived(id, true)
                assertEquals(id, repo.patients(PatientQuery("AVERY@", archived = true)).first().single().id)
                try {
                    repo.add(sample)
                    fail("Expected duplicate review")
                } catch (e: PotentialDuplicates) {
                    assertEquals(id, e.matches.single().patient.id)
                    assertEquals(MatchReason.entries.toSet(), e.matches.single().reasons)
                }
                repo.setArchived(id, false)
            }
            val record = repo.patients(PatientQuery("555-0182")).first().single()
            assertEquals(updated, repo.find(record.id).first()!!.info)
            assertEquals(listOf(record.id, 1L), repo.patients(PatientQuery(order = SortOrder.NAME)).first().map { it.id })
            assertEquals(record.id, repo.recent().first().first().id)
            if (chartPhase != null) {
                check(repo.count().first() == 2L)
                checkDentalUpgrade(session.dental, record.id, chartPhase)
            }
            if (financePhase != null) {
                checkDentalUpgrade(session.dental, record.id, "verify")
                checkFinance(session.finance, record.id, financePhase, session.clinic)
            }
            if (financePhase == "verify" && args.getString("checkReminders") == "yes") {
                val reminders = VisitReminders(context)
                check(!reminders.enabled() && reminders.allowed())
                val soon = LocalDateTime.now().plusMinutes(20)
                val sampleTime = VisitTime(soon.toLocalDate().toString(), soon.hour * 60 + soon.minute)
                val manager = context.getSystemService(NotificationManager::class.java)
                try {
                    reminders.sync(listOf(sampleTime), enable = true)
                    reminders.receive()
                    val posted = withTimeout(10_000) {
                        while (manager.activeNotifications.none { it.id == 8 }) kotlinx.coroutines.delay(100)
                        manager.activeNotifications.single { it.id == 8 }.notification
                    }
                    assertEquals(Notification.VISIBILITY_SECRET, posted.visibility)
                    assertEquals("An appointment is coming up. Open the clinic schedule.",
                        posted.extras.getString(Notification.EXTRA_TEXT))
                } finally { reminders.disable() }
                assertFalse(reminders.enabled())
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(vm.gate.value is Gate.Locked)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertTrue(vm.gate.value is Gate.Locked)
        }
        Unit
    }

    private suspend fun checkDentalUpgrade(repo: DentalRepository, patientId: Long, phase: String) {
        val original = Finding(Condition.CARIES, setOf(Face.M, Face.O), notes = "Synthetic observation", attention = true)
        val revised = original.copy(faces = setOf(Face.D, Face.O))
        val done = Finding(Condition.FILLING, setOf(Face.M), RecordType.COMPLETED)
        if (phase == "write") {
            check(repo.exams(patientId).first().isEmpty())
            val first = repo.create(patientId, LocalDate.now().minusDays(1), Dentition.PERMANENT, "Earlier")
            repo.save(patientId, first, 0, listOf(Change(16, Finding(Condition.HEALTHY))))
            val second = repo.create(patientId, LocalDate.now(), Dentition.MIXED, "Test exam")
            repo.save(patientId, second, 0, listOf(Change(16, original), Change(55, done)))
            val rows = repo.revisions(patientId, second).first()
            repo.save(patientId, second, rows.last().id, listOf(
                Change(16, revised, ChangeKind.CORRECT, rows.first().id, "Test surface correction"),
            ))
        }
        val exams = repo.exams(patientId).first()
        assertEquals(2, exams.size)
        val latest = exams.first()
        assertEquals(2, latest.count)
        assertEquals(listOf(16), latest.attention)
        val rows = repo.revisions(patientId, latest.id).first()
        assertEquals(original, rows.first().finding)
        assertEquals(listOf(done, revised), rows.active().map { it.finding })
        assertEquals(rows.first().id, rows.last().change.previousId)
        assertEquals("Test surface correction", rows.last().change.reason)
        assertEquals(Condition.HEALTHY, repo.revisions(patientId, exams.last().id).first().single().finding?.condition)
        assertTrue(repo.exams(1).first().isEmpty())
        assertTrue(repo.revisions(1, latest.id).first().isEmpty())
    }

    private suspend fun checkFinance(repo: FinanceRepository, patient: Long, phase: String, clinic: Clinic) {
        val completed = repo.procedures(patient).single()
        val day = LocalDate.parse(completed.examDate)
        if (phase == "write") {
            check(repo.invoices(patient, Tender.USD).first().isEmpty())
            repo.save(Entry(kind = EntryKind.CHARGE, currency = Tender.USD, amount = 8000, category = "Filling",
                date = day.toString(), procedureId = completed.changeId, patientId = patient), 4000)
            repo.save(Entry(kind = EntryKind.EXPENSE, currency = Tender.USD, amount = 1200,
                category = expenses.first(), date = day.toString()))
            repo.book(Visit(patientId = patient, date = day.toString(), start = 620, duration = 30, reason = "Example check"))
        }
        val invoice = repo.invoices(patient, Tender.USD).first().single()
        assertEquals(4000L, invoice.remaining)
        assertEquals(completed.changeId, invoice.entry.procedureId)
        val statement = repo.statement(Tender.USD, Period.DAY.range(day))
        assertEquals(2800L, statement.report.totals.net)
        val bytes = ByteArrayOutputStream()
        writeInvoice(invoice, clinic, bytes)
        assertTrue(bytes.toString("ISO-8859-1").startsWith("%PDF"))
        bytes.reset()
        writeReport(statement, clinic, bytes)
        assertTrue(bytes.toString("ISO-8859-1").startsWith("%PDF"))
        bytes.reset()
        writeReceipt(statement.rows.single { it.entry.kind == EntryKind.INCOME }, clinic, bytes)
        assertTrue(bytes.toString("ISO-8859-1").startsWith("%PDF"))
        assertEquals(4000L, repo.debts(Tender.USD).first().single().due)
        assertTrue(repo.invoices(1, Tender.USD).first().isEmpty())
        assertEquals(patient, repo.schedule(day).first().single().visit.patientId)
    }
}
