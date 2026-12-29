package com.datazone.tooth

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalClinicRepository
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.data.repository.LocalDentalRepository
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*

const val SCHEMA_V5 = "com.datazone.tooth.data.database.ToothDatabase/5.json"
const val SCHEMA_V6 = "com.datazone.tooth.data.database.ToothDatabase/6.json"
const val SCHEMA_V7 = "com.datazone.tooth.data.database.ToothDatabase/7.json"
const val SCHEMA_V8 = "com.datazone.tooth.data.database.ToothDatabase/8.json"
const val SCHEMA_V4 = "com.datazone.tooth.data.database.ToothDatabase/4.json"
const val SCHEMA_V3 = "com.datazone.tooth.data.database.ToothDatabase/3.json"
const val SCHEMA_V2 = "com.datazone.tooth.data.database.ToothDatabase/2.json"
const val SCHEMA_V1 = "com.datazone.tooth.data.database.ToothDatabase/1.json"

/** Exercise the same migration with platform SQLite locally and SQLCipher on a device. */
suspend fun verifyUpgrade(context: Context, schema: String, factory: SupportSQLiteOpenHelper.Factory) {
    val name = "upgrade-${UUID.randomUUID()}.db"
    val source = JSONObject(schema).getJSONObject("database")
    val version = source.getInt("version")
    val callback = object : SupportSQLiteOpenHelper.Callback(version) {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val entities = source.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val table = entities.getJSONObject(i)
                fun execute(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                execute(table.getString("createSql"))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) execute(indices.getJSONObject(j).getString("createSql"))
            }
            val setup = source.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO clinic VALUES (1,1,2,'Sample Dental','Test Dentist','2025550198','Sample Street')")
            db.execSQL("INSERT INTO app_settings VALUES (1,1,2,'DARK',10)")
            db.execSQL("""
                INSERT INTO patients
                    (id, nameKey, phoneDigits, registered, archived, createdAt, modifiedAt,
                     name, birthDate, gender, phone, address, emergencyContact, notes)
                VALUES
                    (7,'sample patient','2025550100','2024-12-31',1,123,456,
                     'Sample Patient','1985-04-01','OTHER','202-555-0100','Test Lane','Test contact','Original note'),
                    (15,'test two','2025550101','2025-01-01',0,100,200,
                     'Test Two','1980-02-01','UNSPECIFIED','2025550101','','','')
            """)
            if (version >= 3) {
                db.execSQL("INSERT INTO dental_exams(id,patientId,examDate,dentition,createdAt,note) VALUES (1,7,'2025-01-10','PERMANENT',1,'Earlier exam')")
                db.execSQL("INSERT INTO exam_teeth(id,examId,fdi) VALUES (1,1,16)")
                db.execSQL("INSERT INTO dental_changes(id,toothId,action,reason,recordedAt) VALUES (1,1,'ADD','',1)")
                db.execSQL("INSERT INTO clinical_conditions VALUES (1,'CROWN','COMPLETED',0)")
            }
            if (version >= 5) {
                db.execSQL("UPDATE patients SET alerts='Sample alert', dentalHistory='Earlier visit' WHERE id=15")
                db.execSQL("INSERT INTO record_events VALUES(1,7,'Archived','',100)")
                db.execSQL("INSERT INTO treatment_steps VALUES(1,1,'FILLING','O','PLANNED','Example plan',123,NULL,NULL)")
                db.execSQL("INSERT INTO clinical_files VALUES(1,7,'Example','application/pdf',5,321,0)")
                db.execSQL("INSERT INTO clinical_file_parts VALUES(1,0,X'255044462D')")
            }
            if (version >= 4) {
                db.execSQL("INSERT INTO appointments VALUES(9,15,'2025-02-11',540,30,'Sample visit','BOOKED',1)")
                db.execSQL("INSERT INTO finance_preferences VALUES(1,'LBP')")
                db.execSQL("""INSERT INTO entries (id,kind,currency,amount,date,category,method,description,supplier,cadence,occurrence,archived,revision)
                    VALUES (9,'EXPENSE','LBP',450000,'2025-01-06','Rent','CASH','','','ONCE',0,0,1)""")
            }
            if (version >= 2) {
                db.execSQL("UPDATE patients SET allergies='Test allergy', bloodType='B_POS' WHERE id=15")
            }
        }
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unexpected source version")
    }
    fun open() = Room.databaseBuilder(context, ToothDatabase::class.java, name)
        .openHelperFactory(factory)
        .addMigrations(*ToothDatabase.migrations)
        .build()
    withContext(Dispatchers.IO) {
        try {
            factory.create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build())
                .use { assertEquals(version, it.writableDatabase.version) }
            val info = PatientInfo(
                "Sample Patient", "1985-04-01", Gender.OTHER, "202-555-0100", "Test Lane", "Test contact", "Original note",
            )
            val complete = info.copy(
                email = "example@example.org", bloodType = BloodType.AB_NEG,
                allergies = "Example allergy", chronicDiseases = "Condition", medications = "Sample medication",
                surgeries = "Sample procedure", medicalHistory = "Previous history", notes = "Updated note",
                dentalHistory = "Sample prior care", alerts = "Sample alert",
            )
            val sample = Finding(Condition.CARIES, setOf(Face.O, Face.P), notes = "Test note", attention = true)
            open().useDatabase { db ->
                val repo = LocalPatientRepository(db)
                val dental = LocalDentalRepository(db)
                assertTrue(dental.exams(15).first().isEmpty())
                val examId = dental.create(15, LocalDate.of(2025, 2, 10), Dentition.MIXED, "Sample exam")
                dental.save(15, examId, 0, listOf(Change(26, sample), Change(55, Finding(Condition.CROWN))))
                val finance = com.datazone.tooth.data.repository.FinanceRepository(db)
                finance.save(com.datazone.tooth.data.database.Entry(kind = com.datazone.tooth.domain.finance.EntryKind.CHARGE,
                    currency = com.datazone.tooth.domain.finance.Tender.USD, amount = 12345, date = "2025-02-10",
                    category = "Filling", patientId = 15), 5000)
                finance.care.plan(15, examId, 26, Condition.FILLING, setOf(Face.O), "Example plan")
                val clinic = LocalClinicRepository(db)
                assertEquals(2L, repo.count().first())
                assertEquals("Sample Dental", clinic.observeClinic().first().name)
                assertEquals(Preferences(ThemeMode.DARK, 10), clinic.observePreferences().first())
                val archived = repo.find(7).first()!!
                assertEquals(Patient(7, info, LocalDate.parse("2024-12-31"), true, 456), archived)
                assertEquals(123L, db.patients().snapshot(7)!!.createdAt)
                assertEquals(PatientStats(1, 1, 1), repo.stats(YearMonth.of(2025, 1)).first())
                assertEquals(1L, repo.stats(YearMonth.of(2024, 12)).first().thisMonth)
                repo.setArchived(7, false)
                repo.edit(7, complete)
                val id = repo.add(PatientInfo("Sample Three", "1995-05-01", phone = "2025550102"))
                assertTrue(id > 15)
                assertEquals(listOf(id, 15L, 7L), repo.recent().first().map { it.id })
            }
            open().useDatabase { db ->
                val repo = LocalPatientRepository(db)
                assertEquals(complete, repo.find(7).first()!!.info)
                assertEquals(3L, repo.count().first())
                assertEquals(7L, repo.patients(PatientQuery("EXAMPLE@")).first().single().id)
                assertEquals(7L, repo.patients(PatientQuery(order = SortOrder.OLDEST)).first().first().id)
                val dental = LocalDentalRepository(db)
                val saved = dental.exams(15).first().single()
                assertEquals("Sample exam", saved.note)
                assertEquals(2, saved.count)
                assertEquals(listOf(26), saved.attention)
                assertEquals(sample, dental.revisions(15, saved.id).first().first().finding)
                val finance = com.datazone.tooth.data.repository.FinanceRepository(db)
                assertEquals(7345L, finance.invoices(15, com.datazone.tooth.domain.finance.Tender.USD).first().single().remaining)
                assertEquals(26, finance.care.pending(15).first().single().fdi)
                if (version >= 4) {
                    assertEquals(450000L, finance.row(9)!!.entry.amount)
                    assertEquals("Sample visit", db.finance().visit(9)!!.reason)
                    assertEquals(com.datazone.tooth.domain.finance.Tender.LBP, finance.currency.first())
                }
                if (version >= 3) {
                    assertEquals("Earlier exam", dental.exams(7).first().single().note)
                    assertEquals(Condition.CROWN, dental.revisions(7, 1).first().single().finding!!.condition)
                } else assertTrue(dental.exams(7).first().isEmpty())
                if (version >= 2) {
                    assertEquals("Test allergy", repo.find(15).first()!!.info.allergies)
                    assertEquals(BloodType.B_POS, repo.find(15).first()!!.info.bloodType)
                }
                if (version >= 5) {
                    assertEquals("Sample alert", repo.find(15).first()!!.info.alerts)
                    assertEquals("Earlier visit", repo.find(15).first()!!.info.dentalHistory)
                    assertEquals(16, finance.care.pending(7).first().single().fdi)
                    assertArrayEquals("%PDF-".toByteArray(), finance.care.read(7, 1))
                }
                assertTrue(finance.backup.history(5).first().isEmpty())
                assertEquals(9, db.openHelper.readableDatabase.version)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

inline fun ToothDatabase.useDatabase(block: (ToothDatabase) -> Unit) {
    try {
        block(this)
    } finally {
        close()
    }
}
