package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.finance.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RecoveryValidationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clinic = Clinic("Fixture Clinic", "Sample Dentist", "2025550123", "Example street")
    private val day = LocalDate.of(2025, 1, 8)
    private val patient = PatientInfo("Example Patient", "2013-02-18", phone = "2025550105")
    private val phrase = UUID.randomUUID().toString()

    private suspend fun database(block: suspend (ToothDatabase) -> Unit) =
        Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build().useDatabase { block(it) }

    private suspend fun archive(change: suspend (ToothDatabase) -> Unit): ByteArray {
        val output = ByteArrayOutputStream()
        database { db ->
            LocalClinicRepository(db).initialize(clinic)
            LocalPatientRepository(db).add(patient)
            change(db)
            ClinicBackup(db).export(phrase, output)
        }
        return output.toByteArray()
    }

    private suspend fun reject(bytes: ByteArray, invalidFrame: Boolean = false) = database { db ->
        val destination = LocalClinicRepository(db)
        val original = clinic.copy(name = "Destination")
        destination.initialize(original)
        destination.updatePreferences(Preferences(ThemeMode.DARK, 2))
        val ledger = FinanceRepository(db)
        ledger.currency(Tender.LBP)
        val result = runCatching { ledger.backup.verify(phrase, bytes.inputStream()) }
        if (invalidFrame) assertTrue(result.isFailure) else assertTrue(result.isSuccess)
        assertTrue(runCatching { ledger.backup.restore(phrase, bytes.inputStream()) }.isFailure)
        assertEquals(original, destination.observeClinic().first())
        assertEquals(Preferences(ThemeMode.DARK, 2), destination.observePreferences().first())
        assertEquals(Tender.LBP, ledger.currency.first())
        assertEquals(0L, db.patients().count().first())
        assertTrue(ledger.backup.history(10).first().isEmpty())
    }

    @Test fun incompatiblePreferencesAndInvalidDatesFailBeforeCommit() = runBlocking {
        for (sql in listOf(
            "UPDATE app_settings SET timeoutMinutes=180",
            "UPDATE patients SET bloodType='UNRECOGNIZED'",
            "UPDATE patients SET birthDate='2013-02-29'",
        )) {
            val bytes = archive { db -> db.withTransaction { db.openHelper.writableDatabase.execSQL(sql) } }
            reject(bytes, invalidFrame = true)
        }
    }

    @Test fun incorrectSurfacesInEitherTheChartOrTreatmentPlanRollBackTheClinic() = runBlocking {
        for (sql in listOf(
            "UPDATE finding_surfaces SET face='L'",
            "UPDATE treatment_steps SET faces='I'",
            "UPDATE treatment_steps SET stage='ONGOING'",
        )) {
            val bytes = archive { db ->
                val dental = LocalDentalRepository(db)
                val exam = dental.create(1, day, Dentition.MIXED, "")
                dental.save(1, exam, 0, listOf(Change(55, Finding(Condition.CARIES, setOf(Face.O)))))
                CareRepository(db).plan(1, exam, 55, Condition.FILLING, setOf(Face.O), "")
                db.withTransaction { db.openHelper.writableDatabase.execSQL(sql) }
            }
            reject(bytes)
        }
    }

    @Test fun invoiceMustBelongToThePatientWhoHadTheProcedure() = runBlocking {
        val bytes = archive { db ->
            val other = LocalPatientRepository(db).add(patient.copy(name = "Another Sample", phone = "2025550102"))
            val dental = LocalDentalRepository(db)
            val exam = dental.create(1, day, Dentition.MIXED, "")
            dental.save(1, exam, 0, listOf(Change(55, Finding(Condition.CROWN, type = RecordType.COMPLETED))))
            val ledger = FinanceRepository(db)
            ledger.save(Entry(kind = EntryKind.CHARGE, amount = 2000, date = day.toString(),
                category = services.first(), currency = Tender.USD, patientId = 1, procedureId = ledger.procedures(1).single().changeId))
            db.withTransaction {
                db.openHelper.writableDatabase.execSQL("UPDATE entries SET patientId=?", arrayOf(other))
                db.openHelper.writableDatabase.execSQL("UPDATE entry_history SET item_patientId=?", arrayOf(other))
            }
        }
        reject(bytes)
    }

    @Test fun auditMustMatchTheCurrentFinancialRecord() = runBlocking {
        val bytes = archive { db ->
            FinanceRepository(db).save(Entry(kind = EntryKind.CHARGE, amount = 2000, date = day.toString(),
                category = services.first(), currency = Tender.USD, patientId = 1), 1000)
            db.withTransaction { db.openHelper.writableDatabase.execSQL("UPDATE entry_history SET item_amount=100") }
        }
        reject(bytes)
    }

    @Test fun sourceWithoutACurrencyRowRestoresItsDefaultCurrency() = runBlocking {
        val bytes = archive {}
        database { db ->
            val ledger = FinanceRepository(db)
            ledger.currency(Tender.LBP)
            ledger.backup.restore(phrase, bytes.inputStream())
            assertEquals(Tender.USD, ledger.currency.first())
            assertEquals(patient, LocalPatientRepository(db).find(1).first()!!.info)
        }
    }
}
