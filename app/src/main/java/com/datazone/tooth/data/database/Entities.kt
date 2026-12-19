package com.datazone.tooth.data.database

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.Preferences

@Entity(tableName = "clinic")
data class ClinicEntity(
    @PrimaryKey val id: Int = 1,
    @Embedded val profile: Clinic,
    val createdAt: Long,
    val modifiedAt: Long,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    @Embedded val preferences: Preferences,
    val createdAt: Long,
    val modifiedAt: Long,
)

@Entity(
    tableName = "patients",
    indices = [
        Index("archived", "id"),
        Index("archived", "nameKey"),
        Index("archived", "modifiedAt"),
        Index("phoneDigits"),
    ],
)
data class PatientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @Embedded val info: PatientInfo,
    val nameKey: String,
    val phoneDigits: String,
    val registered: String,
    val archived: Boolean = false,
    val createdAt: Long,
    val modifiedAt: Long,
)
