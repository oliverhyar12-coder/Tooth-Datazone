package com.datazone.tooth.data.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        ClinicEntity::class, PatientEntity::class, AppSettingsEntity::class,
        Entry::class, EntryVersion::class, ReceiptImage::class, FinancePreferences::class,
        ExpenseCategory::class, Visit::class,
        ExamEntity::class, ExamToothEntity::class, DentalChangeEntity::class,
        ClinicalConditionEntity::class, SurfaceFindingEntity::class, DentalNoteEntity::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
    exportSchema = true,
)
abstract class ToothDatabase : RoomDatabase() {
    abstract fun finance(): FinanceDao
    abstract fun dental(): DentalDao
    abstract fun clinic(): ClinicDao
    abstract fun patients(): PatientDao

    companion object {
        const val NAME = "tooth.db"
        val migrations = arrayOf<Migration>(Migration1To2)
    }
}
