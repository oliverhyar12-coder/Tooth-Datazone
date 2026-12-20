package com.datazone.tooth.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Keep row IDs, registration dates, timestamps, archive flags and v1 notes untouched. */
internal object Migration1To2 : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val optionalFields = listOf(
            "email", "emailKey", "allergies", "chronicDiseases", "medications", "surgeries", "medicalHistory",
        )
        optionalFields.forEach { column ->
            db.execSQL("ALTER TABLE patients ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
        }
        db.execSQL("ALTER TABLE patients ADD COLUMN bloodType TEXT NOT NULL DEFAULT 'UNKNOWN'")
        db.execSQL("CREATE INDEX index_patients_emailKey ON patients(emailKey)")
        db.execSQL("CREATE INDEX index_patients_birthDate ON patients(birthDate)")
        db.execSQL("CREATE INDEX index_patients_registered_id ON patients(registered, id)")
        db.execSQL("CREATE INDEX index_patients_archived_registered_id ON patients(archived, registered, id)")
    }
}
