package com.datazone.tooth.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [ClinicEntity::class, PatientEntity::class, AppSettingsEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class ToothDatabase : RoomDatabase() {
    abstract fun clinic(): ClinicDao
    abstract fun patients(): PatientDao

    companion object {
        const val NAME = "tooth.db"
        // Register each reviewed forward migration here and retain the v1 schema.
        val migrations = emptyArray<Migration>()
    }
}
