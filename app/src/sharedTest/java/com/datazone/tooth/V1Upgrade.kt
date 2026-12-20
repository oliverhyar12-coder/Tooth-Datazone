package com.datazone.tooth

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalClinicRepository
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.domain.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*

const val SCHEMA_V1 = "com.datazone.tooth.data.database.ToothDatabase/1.json"

/** Exercise the same migration with platform SQLite locally and SQLCipher on a device. */
suspend fun verifyV1Upgrade(context: Context, schema: String, factory: SupportSQLiteOpenHelper.Factory) {
    val name = "upgrade-${UUID.randomUUID()}.db"
    val v1 = JSONObject(schema).getJSONObject("database")
    val callback = object : SupportSQLiteOpenHelper.Callback(1) {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val entities = v1.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val table = entities.getJSONObject(i)
                fun execute(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                execute(table.getString("createSql"))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) execute(indices.getJSONObject(j).getString("createSql"))
            }
            val setup = v1.getJSONArray("setupQueries")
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
        }
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Expected v1")
    }
    fun open() = Room.databaseBuilder(context, ToothDatabase::class.java, name)
        .openHelperFactory(factory)
        .addMigrations(*ToothDatabase.migrations)
        .build()
    withContext(Dispatchers.IO) {
        try {
            factory.create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build())
                .use { assertEquals(1, it.writableDatabase.version) }
            val info = PatientInfo(
                "Sample Patient", "1985-04-01", Gender.OTHER, "202-555-0100", "Test Lane", "Test contact", "Original note",
            )
            val complete = info.copy(
                email = "example@example.org", bloodType = BloodType.AB_NEG,
                allergies = "Example allergy", chronicDiseases = "Condition", medications = "Sample medication",
                surgeries = "Sample procedure", medicalHistory = "Previous history", notes = "Updated note",
            )
            open().useDatabase { db ->
                val repo = LocalPatientRepository(db)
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
                assertEquals(2, db.openHelper.readableDatabase.version)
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
