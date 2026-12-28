package com.datazone.tooth.data.database

import androidx.room.ColumnInfo
import com.datazone.tooth.domain.BloodType
import com.datazone.tooth.domain.Gender
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.datazone.tooth.domain.Clinic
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
        Index("emailKey"),
        Index("birthDate"),
        Index("registered", "id"),
        Index("archived", "registered", "id"),
    ],
)
data class PatientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val birthDate: String,
    val gender: Gender,
    val phone: String,
    val address: String,
    val emergencyContact: String,
    val notes: String,
    @ColumnInfo(defaultValue = "''") val email: String,
    @ColumnInfo(defaultValue = "''") val emailKey: String,
    @ColumnInfo(defaultValue = "'UNKNOWN'") val bloodType: BloodType,
    @ColumnInfo(defaultValue = "''") val allergies: String,
    @ColumnInfo(defaultValue = "''") val chronicDiseases: String,
    @ColumnInfo(defaultValue = "''") val medications: String,
    @ColumnInfo(defaultValue = "''") val surgeries: String,
    @ColumnInfo(defaultValue = "''") val medicalHistory: String,
    @ColumnInfo(defaultValue = "''") val alerts: String = "",
    @ColumnInfo(defaultValue = "''") val dentalHistory: String = "",
    val nameKey: String,
    val phoneDigits: String,
    val registered: String,
    val archived: Boolean = false,
    val createdAt: Long,
    val modifiedAt: Long,
)
