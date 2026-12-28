package com.datazone.tooth.domain

import java.time.LocalDate
import java.time.Period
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

enum class BloodType(val label: String) {
    UNKNOWN("Unknown"), A_POS("A+"), A_NEG("A−"), B_POS("B+"), B_NEG("B−"),
    AB_POS("AB+"), AB_NEG("AB−"), O_POS("O+"), O_NEG("O−"),
}

data class PatientInfo(
    val name: String = "",
    val birthDate: String = "",
    val gender: Gender = Gender.UNSPECIFIED,
    val phone: String = "",
    val address: String = "",
    val emergencyContact: String = "",
    val notes: String = "",
    val email: String = "",
    val bloodType: BloodType = BloodType.UNKNOWN,
    val allergies: String = "",
    val chronicDiseases: String = "",
    val medications: String = "",
    val surgeries: String = "",
    val medicalHistory: String = "",
    val dentalHistory: String = "",
    val alerts: String = "",
) {
    fun normalized() = copy(
        name = name.trim(), birthDate = birthDate.trim(), phone = phone.trim(),
        address = address.trim(), emergencyContact = emergencyContact.trim(),
        notes = notes.trim(), email = email.trim(), allergies = allergies.trim(),
        chronicDiseases = chronicDiseases.trim(), medications = medications.trim(),
        surgeries = surgeries.trim(), medicalHistory = medicalHistory.trim(),
        dentalHistory = dentalHistory.trim(), alerts = alerts.trim(),
    )

    fun ageOn(date: LocalDate): Int? = runCatching {
        val born = LocalDate.parse(birthDate.trim())
        if (born > date) null else Period.between(born, date).years
    }.getOrNull()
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
    val registered: String,
    val modifiedAt: Long,
    val nameKey: String,
)

data class PatientStats(val active: Long, val archived: Long, val thisMonth: Long)

enum class MatchReason(val label: String) {
    IDENTITY("Name and birth date"), PHONE("Phone number"), EMAIL("Email address"),
}

data class DuplicateMatch(val patient: PatientSummary, val reasons: Set<MatchReason>)

// Keep identifying details out of exception messages.
class PotentialDuplicates(val matches: List<DuplicateMatch>) : Exception()
class StalePatient : Exception()
class BirthDateAfterExam : Exception()

enum class SortOrder(val label: String) {
    NEWEST("Newest first"), NAME("Name A–Z"), OLDEST("Oldest first"), UPDATED("Last updated")
}

data class RegisterFilters(
    val gender: Gender? = null,
    val alerts: Boolean = false,
    val allergy: Boolean = false,
    val openPlans: Boolean = false,
    val children: Boolean = false,
    val thisMonth: Boolean = false,
) {
    val count get() = listOf(gender != null, alerts, allergy, openPlans, children, thisMonth).count { it }
}

data class PatientCursor(val key: String, val id: Long)

fun PatientSummary.cursor(order: SortOrder) = PatientCursor(when (order) {
    SortOrder.NEWEST, SortOrder.OLDEST -> registered
    SortOrder.NAME -> nameKey
    SortOrder.UPDATED -> modifiedAt.toString()
}, id)

data class PatientQuery(
    val text: String = "",
    val archived: Boolean = false,
    val order: SortOrder = SortOrder.NEWEST,
    val limit: Int = 50,
    val filters: RegisterFilters = RegisterFilters(),
    val after: PatientCursor? = null,
)

private val spaces = Regex("\\s+")
fun String.searchKey(): String = trim().lowercase(Locale.ROOT)
fun String.nameKey(): String = searchKey().replace(spaces, " ")
fun String.digits(): String = filter { it in '0'..'9' }

interface PatientRepository {
    fun count(): Flow<Long>
    fun stats(month: java.time.YearMonth): Flow<PatientStats>
    fun recent(): Flow<List<PatientSummary>>
    fun patients(query: PatientQuery): Flow<List<PatientSummary>>
    fun find(id: Long): Flow<Patient?>
    suspend fun add(info: PatientInfo, reviewed: Set<Long> = emptySet()): Long
    suspend fun edit(
        id: Long,
        info: PatientInfo,
        reviewed: Set<Long> = emptySet(),
        expectedModifiedAt: Long? = null,
    )
    suspend fun setArchived(id: Long, archived: Boolean, expectedModifiedAt: Long? = null)
}

interface SortPreference {
    suspend fun read(): SortOrder
    suspend fun write(order: SortOrder)
}
