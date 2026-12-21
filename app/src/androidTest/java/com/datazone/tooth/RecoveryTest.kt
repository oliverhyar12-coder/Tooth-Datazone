package com.datazone.tooth

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.core.security.ProtectedDocument
import com.datazone.tooth.presentation.finance.writeInvoice
import net.lingala.zip4j.io.inputstream.ZipInputStream
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.database.Visit
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.Stage
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.finance.*
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecoveryTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun temporaryClinic(work: suspend (ToothDatabase) -> Unit) {
        val name = "recovery-${UUID.randomUUID()}.db"
        val secret = ByteArray(32).also(SecureRandom()::nextBytes)
        try {
            Room.databaseBuilder(context, ToothDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(secret)).build().useDatabase { work(it) }
        } finally {
            context.deleteDatabase(name)
            secret.fill(0)
        }
    }

    @Test fun encryptedTransferAcrossDifferentDatabaseKeys() = runBlocking {
        System.loadLibrary("sqlcipher")
        val day = LocalDate.of(2025, 3, 6)
        val phrase = UUID.randomUUID().toString()
        val bytes = ByteArrayOutputStream()
        val attachment = ByteArray(42_000).also(SecureRandom()::nextBytes)
        temporaryClinic { db ->
            LocalClinicRepository(db).initialize(Clinic("Example Clinic", "Test Dentist", "2025550198", "Test Road"))
            val id = LocalPatientRepository(db).add(PatientInfo("Fictional Example", "1990-01-03", phone = "2025550181"))
            val dental = LocalDentalRepository(db)
            val exam = dental.create(id, day, Dentition.PERMANENT, "Sample exam")
            dental.save(id, exam, 0, listOf(Change(16, Finding(Condition.FILLING, setOf(Face.O), RecordType.COMPLETED))))
            val repo = FinanceRepository(db)
            repo.save(Entry(kind = EntryKind.CHARGE, amount = 1250, category = "Filling", currency = Tender.USD,
                date = day.toString(), patientId = id, procedureId = repo.procedures(id).single().changeId), 450)
            val expense = repo.save(Entry(kind = EntryKind.EXPENSE, amount = 100, category = expenses.first(),
                currency = Tender.USD, date = day.toString()))
            repo.attach(expense, 1, attachment)
            repo.book(Visit(patientId = id, date = day.toString(), start = 640, duration = 35, reason = "Example"))
            val plan = repo.care.plan(id, exam, 26, Condition.CROWN, emptySet(), "Sample plan")
            repo.care.advance(id, plan, Stage.ONGOING, "In progress")
            repo.care.attach(id, "Sample file", "application/pdf", "%PDF-1.7".toByteArray() + attachment)
            repo.backup.export(phrase, bytes)
        }
        temporaryClinic { db ->
            val repo = FinanceRepository(db)
            repo.backup.restore(phrase, bytes.toByteArray().inputStream())
            assertEquals(1, LocalDentalRepository(db).exams(1).first().single().count)
            assertEquals(16, repo.procedures(1).single().fdi)
            assertEquals(800L, repo.debts(Tender.USD).first().single().due)
            val invoice = repo.invoices(1, Tender.USD).first().single()
            val clinic = LocalClinicRepository(db).observeClinic().first()!!
            val output = ByteArrayOutputStream()
            ProtectedDocument.write(output, "invoice.pdf", phrase) { writeInvoice(invoice, clinic, it) }
            ZipInputStream(output.toByteArray().inputStream(), phrase.toCharArray()).use { zip ->
                assertTrue(zip.nextEntry.isEncrypted)
                assertEquals("%PDF-", zip.readBytes().take(5).toByteArray().decodeToString())
            }
            assertEquals(350L, repo.statement(Tender.USD, Period.DAY.range(day)).report.totals.net)
            assertEquals("Fictional Example", repo.schedule(day).first().single().name)
            assertEquals(2, repo.history(3).first().size)
            assertArrayEquals(attachment, repo.image(1))
            assertEquals(Stage.ONGOING, repo.care.pending(1).first().single().step.stage)
            assertArrayEquals("%PDF-1.7".toByteArray() + attachment, repo.care.read(1, 1))
            assertEquals(3, repo.care.events(1, 10).first().size)
        }
    }
}
