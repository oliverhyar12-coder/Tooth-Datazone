package com.datazone.tooth.domain

import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.flow.Flow

data class Clinic(
    val name: String = "",
    val dentist: String = "",
    val phone: String = "",
    val address: String = "",
) {
    fun normalized() = Clinic(name.trim(), dentist.trim(), phone.trim(), address.trim())
}

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class Preferences(val theme: ThemeMode = ThemeMode.SYSTEM, val timeoutMinutes: Int = 5) {
    init { require(timeoutMinutes in timeouts) }
    companion object { val timeouts = listOf(1, 2, 5, 10, 15) }
}

interface ClinicRepository {
    fun observeClinic(): Flow<Clinic>
    fun observePreferences(): Flow<Preferences>
    suspend fun updateClinic(clinic: Clinic)
    suspend fun updatePreferences(preferences: Preferences)
}

enum class Gender(val label: String) {
    UNSPECIFIED("Not specified"), FEMALE("Female"), MALE("Male"), OTHER("Other")
}

data class PatientInfo(
    val name: String = "",
    val birthDate: String = "",
    val gender: Gender = Gender.UNSPECIFIED,
    val phone: String = "",
    val address: String = "",
    val emergencyContact: String = "",
    val notes: String = "",
) {
    fun normalized() = PatientInfo(
        name.trim(), birthDate.trim(), gender, phone.trim(), address.trim(),
        emergencyContact.trim(), notes.trim(),
    )
}

data class Patient(
    val id: Long,
    val info: PatientInfo,
    val registered: LocalDate,
    val archived: Boolean,
    val modifiedAt: Long,
)

fun patientNumber(id: Long) = "TD-" + id.toString().padStart(6, '0')

data class PatientSummary(
    val id: Long,
    val name: String,
    val birthDate: String,
    val phone: String,
    val archived: Boolean,
)

enum class SortOrder(val label: String) {
    NEWEST("Newest first"), NAME("Name A–Z"), OLDEST("Oldest first"), UPDATED("Last updated")
}

data class PatientQuery(
    val text: String = "",
    val archived: Boolean = false,
    val order: SortOrder = SortOrder.NEWEST,
    val limit: Int = 50,
)

fun String.searchKey(): String = trim().lowercase(Locale.ROOT)
fun String.digits(): String = filter { it in '0'..'9' }

interface PatientRepository {
    fun count(): Flow<Long>
    fun patients(query: PatientQuery): Flow<List<PatientSummary>>
    fun find(id: Long): Flow<Patient?>
    suspend fun add(info: PatientInfo): Long
    suspend fun edit(id: Long, info: PatientInfo)
    suspend fun setArchived(id: Long, archived: Boolean)
}
