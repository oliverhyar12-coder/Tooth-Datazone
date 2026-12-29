package com.datazone.tooth.data.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        Recall::class, PlanMember::class, PaymentExchange::class, MedicalReview::class, PlanDetail::class, PlanSession::class, ClinicalPhoto::class,
        PhotoMark::class, Prescription::class, Medicine::class, InvoiceLine::class,
        BackupEvent::class, ClinicEntity::class, PatientEntity::class, AppSettingsEntity::class,
        TreatmentStep::class, RecordEvent::class, ClinicalFile::class, FilePart::class,
        Entry::class, EntryVersion::class, ReceiptImage::class, FinancePreferences::class,
        ExpenseCategory::class, Visit::class,
        ExamEntity::class, ExamToothEntity::class, DentalChangeEntity::class,
        ClinicalConditionEntity::class, SurfaceFindingEntity::class, DentalNoteEntity::class,
    ],
    version = 9,
    autoMigrations = [AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9)],
    exportSchema = true,
)
abstract class ToothDatabase : RoomDatabase() {
    abstract fun work(): WorkDao
    abstract fun clinical(): ClinicalDao
    abstract fun backups(): BackupDao
    abstract fun care(): CareDao
    abstract fun finance(): FinanceDao
    abstract fun dental(): DentalDao
    abstract fun clinic(): ClinicDao
    abstract fun patients(): PatientDao

    companion object {
        const val NAME = "tooth.db"
        val migrations = arrayOf<Migration>(Migration1To2)
    }
}
