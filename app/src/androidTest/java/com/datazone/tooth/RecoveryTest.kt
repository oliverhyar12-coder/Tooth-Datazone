package com.datazone.tooth

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.core.security.ProtectedDocument
import com.datazone.tooth.presentation.finance.writeInvoice
import com.datazone.tooth.presentation.chart.model3d.*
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
import com.datazone.tooth.data.database.encryptedStorage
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
                .openHelperFactory(encryptedStorage(secret)).build().useDatabase { work(it) }
        } finally {
            context.deleteDatabase(name)
            secret.fill(0)
        }
    }

    @Test fun openingWithAnUnrelatedKeyDoesNotResetTheEncryptedClinic() = runBlocking {
        val name = "preservation-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        check(!file.exists())
        val original = ByteArray(32).also(SecureRandom()::nextBytes)
        val other = ByteArray(32).also(SecureRandom()::nextBytes)
        fun open(key: ByteArray) = Room.databaseBuilder(context, ToothDatabase::class.java, name)
            .openHelperFactory(encryptedStorage(key)).build()
        val sample = PatientInfo("Fictional Example", "1990-01-03", phone = "2025550181")
        try {
            open(original).useDatabase { LocalPatientRepository(it).add(sample) }
            val before = file.readBytes()
            assertTrue(before.isNotEmpty())
            val failed = runCatching { open(other).useDatabase { it.patients().count().first() } }
            assertTrue(failed.isFailure)
            assertTrue(file.exists() && before.contentEquals(file.readBytes()))
            open(original).useDatabase {
                assertEquals(sample, LocalPatientRepository(it).find(1).first()!!.info)
            }
        } finally {
            context.deleteDatabase(name)
            original.fill(0)
            other.fill(0)
        }
    }

    @Test fun patientModelsAfterEncryptedReopen() = runBlocking {
        val name = "model-${UUID.randomUUID()}.db"
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        fun open() = Room.databaseBuilder(context, ToothDatabase::class.java, name)
            .openHelperFactory(encryptedStorage(key.copyOf())).build()
        try {
            open().useDatabase { db ->
                val patients = LocalPatientRepository(db)
                val repo = LocalDentalRepository(db)
                val day = LocalDate.of(2025, 3, 6)
                val first = patients.add(PatientInfo("Fictional One", "2017-02-01", phone = "2025550181"))
                val second = patients.add(PatientInfo("Fictional Two", "2016-04-11", phone = "2025550182"))
                val exam = repo.create(first, day, Dentition.MIXED, "")
                repo.save(first, exam, 0, listOf(Change(55, Finding(Condition.INNER_TILT)),
                    Change(11, Finding(Condition.MISSING))))
                repo.create(second, day, Dentition.MIXED, "")
            }
            open().useDatabase { db ->
                val repo = LocalDentalRepository(db)
                for (patientId in listOf(1L, 2L)) {
                    val exam = repo.exams(patientId).first().single()
                    val chart = Chart(exam, repo.revisions(patientId, exam.id).first())
                    for (primary in listOf(false, true)) {
                        val sites = chart.sites(primary, ViewMode.BOTH, null)
                        val renderer = DentalRenderer(model(sites, ViewMode.BOTH))
                        val image = renderer.render(Camera(), 360, 400, emptySet())
                        if (primary) {
                            assertEquals(patientId == 1L, sites.single { it.tooth.fdi == 55 }.has(Condition.INNER_TILT))
                            val p = image.centers.getValue(55)
                            assertEquals(55, image.pick(p.x, p.y))
                        } else {
                            assertEquals(patientId == 2L, 11.toByte() in image.ids)
                        }
                    }
                }
            }
        } finally {
            context.deleteDatabase(name)
            key.fill(0)
        }
    }

    @Test fun encryptedTransferAcrossDifferentDatabaseKeys() = runBlocking {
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
            val photo = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
            val sample = ByteArrayOutputStream().also { photo.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            repo.clinical.photo(id, com.datazone.tooth.data.database.ClinicalPhoto(0,
                com.datazone.tooth.data.database.Phase.BEFORE, day.toString(), plan, 26, "Synthetic"), sample.toByteArray())
            val patient = LocalPatientRepository(db).find(id).first()!!
            repo.clinical.issue(patient, "Test", "Sample", listOf(
                com.datazone.tooth.data.database.Medicine(0, 0, "Sample", "Synthetic", "Test", "Test")))
            repo.backup.export(phrase, bytes)
        }
        temporaryClinic { db ->
            val repo = FinanceRepository(db)
            val proof = repo.backup.verify(phrase, bytes.toByteArray().inputStream())
            assertEquals(1L, proof.patients)
            assertEquals(3L, proof.entries)
            assertEquals(0L, db.patients().count().first())
            val truncated = bytes.toByteArray().copyOf(bytes.size() - 1)
            assertTrue(runCatching { repo.backup.restore(phrase, truncated.inputStream()) }.isFailure)
            assertEquals(0L, db.patients().count().first())
            assertTrue(repo.backup.history(1).first().isEmpty())
            repo.backup.restore(phrase, bytes.toByteArray().inputStream())
            assertEquals(1, LocalDentalRepository(db).exams(1).first().single().count)
            assertEquals(16, repo.procedures(1).single().fdi)
            assertEquals(800L, repo.debts(Tender.USD).first().single().due)
            assertEquals(800L, repo.outstanding(Tender.USD).first())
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
            assertEquals(5, repo.care.events(1, 10).first().size)
            assertEquals(8, proof.format)
            assertEquals(1L, proof.photos)
            assertEquals(1L, proof.prescriptions)
            assertEquals("Sample", repo.clinical.prescription(1, 1).second.single().medication)
            val file = repo.clinical.photos(1, false, 1, 5).first().single().photo
            assertEquals(26, file.fdi)
            assertEquals("image/jpeg", com.datazone.tooth.core.util.clinicalMime(repo.care.read(1, file.fileId)))
        }
    }
}
