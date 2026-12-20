package com.datazone.tooth.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [ClinicEntity::class, PatientEntity::class, AppSettingsEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class ToothDatabase : RoomDatabase() {
    abstract fun clinic(): ClinicDao
    abstract fun patients(): PatientDao

    companion object {
        const val NAME = "tooth.db"
        val migrations = arrayOf<Migration>(Migration1To2)
    }
}
