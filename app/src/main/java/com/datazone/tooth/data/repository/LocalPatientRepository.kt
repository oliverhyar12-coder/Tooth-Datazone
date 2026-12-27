package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.PatientEntity
import com.datazone.tooth.data.database.registerPage
import com.datazone.tooth.data.database.RecordEvent
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.domain.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.map

class LocalPatientRepository(private val database: ToothDatabase) : PatientRepository {
    private val dao = database.patients()

    override fun count() = dao.count()

    override fun stats(month: YearMonth) =
        dao.stats(month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString())

    override fun recent() = dao.recent()

    override fun patients(query: PatientQuery) = registerPage(query, LocalDate.now()).let { page ->
        if (query.filters.openPlans) dao.registerWithPlans(page) else dao.register(page)
    }

    override fun find(id: Long) = dao.find(id).map { it?.toPatient() }

    override suspend fun add(info: PatientInfo, reviewed: Set<Long>): Long {
        require(info.errors().isEmpty())
        return database.withTransaction {
            val row = info.normalized().toRow()
            checkDuplicates(row, reviewed)
            dao.add(row).also { database.care().audit(RecordEvent(patientId = it, action = "Registered", detail = "")) }
        }
    }

    override suspend fun edit(
        id: Long,
        info: PatientInfo,
        reviewed: Set<Long>,
        expectedModifiedAt: Long?,
    ) {
        require(info.errors().isEmpty())
        database.withTransaction {
            val existing = dao.snapshot(id) ?: throw StalePatient()
            if (existing.archived || (expectedModifiedAt != null && expectedModifiedAt != existing.modifiedAt)) {
                throw StalePatient()
            }
            val row = info.normalized().toRow(existing)
            if (existing.birthDate != row.birthDate && database.dental().hasExamBefore(id, row.birthDate)) {
                throw BirthDateAfterExam()
            }
            if (existing.nameKey != row.nameKey || existing.birthDate != row.birthDate ||
                existing.emailKey != row.emailKey || existing.phoneDigits != row.phoneDigits
            ) {
                checkDuplicates(row, reviewed)
            }
            check(dao.update(row) == 1)
            val before = existing.toPatient().info.fields()
            val after = row.toPatient().info.fields()
            val changed = before.keys.filter { before[it] != after[it] }
            if (changed.isNotEmpty()) database.care().audit(RecordEvent(patientId = id, action = "Profile updated",
                detail = changed.joinToString("\n\n") { "$it\nBefore · ${before[it].orEmpty().ifBlank { "Unknown" }}\nAfter · ${after[it].orEmpty().ifBlank { "Unknown" }}" }))
        }
    }

    // Always recheck within the write transaction. A newly matching ID needs a new review.
    private suspend fun checkDuplicates(row: PatientEntity, reviewed: Set<Long>) {
        val candidates = dao.candidates(row.id, row.phoneDigits, row.emailKey, row.birthDate, row.nameKey)
        val matches = candidates.mapNotNull { candidate ->
            val summary = candidate.summary
            val reasons = buildSet {
                if (summary.birthDate == row.birthDate && summary.name.nameKey() == row.nameKey) {
                    add(MatchReason.IDENTITY)
                }
                if (candidate.phoneDigits == row.phoneDigits) add(MatchReason.PHONE)
                if (row.emailKey.isNotEmpty() && candidate.emailKey == row.emailKey) add(MatchReason.EMAIL)
            }
            if (reasons.isEmpty()) null else DuplicateMatch(summary, reasons)
        }
        if (matches.any { it.patient.id !in reviewed }) throw PotentialDuplicates(matches)
    }

    override suspend fun setArchived(id: Long, archived: Boolean, expectedModifiedAt: Long?) {
        database.withTransaction {
            if (dao.setArchived(id, archived, System.currentTimeMillis(), expectedModifiedAt) != 1) throw StalePatient()
            database.care().audit(RecordEvent(patientId = id, action = if (archived) "Archived" else "Restored", detail = ""))
        }
    }
}

private fun PatientEntity.toPatient() = Patient(
    id = id, registered = LocalDate.parse(registered), archived = archived, modifiedAt = modifiedAt,
    info = PatientInfo(
        name = name, birthDate = birthDate, gender = gender, phone = phone, email = email,
        address = address, emergencyContact = emergencyContact, notes = notes,
        bloodType = bloodType, allergies = allergies, chronicDiseases = chronicDiseases,
        medications = medications, surgeries = surgeries, medicalHistory = medicalHistory,
        dentalHistory = dentalHistory, alerts = alerts,
    ),
)

private fun PatientInfo.toRow(existing: PatientEntity? = null): PatientEntity {
    val now = System.currentTimeMillis()
    return PatientEntity(
        id = existing?.id ?: 0,
        name = name, nameKey = name.nameKey(), birthDate = birthDate, gender = gender,
        phone = phone, phoneDigits = phone.digits(), email = email, emailKey = email.searchKey(),
        address = address, emergencyContact = emergencyContact, notes = notes,
        bloodType = bloodType, allergies = allergies, chronicDiseases = chronicDiseases,
        medications = medications, surgeries = surgeries, medicalHistory = medicalHistory,
        dentalHistory = dentalHistory, alerts = alerts,
        registered = existing?.registered ?: LocalDate.now().toString(),
        archived = existing?.archived ?: false, createdAt = existing?.createdAt ?: now,
        modifiedAt = if (existing == null) now else maxOf(now, existing.modifiedAt + 1),
    )
}

private fun PatientInfo.fields() = linkedMapOf(
    "Name" to name, "Birth date" to birthDate, "Gender" to gender.label, "Phone" to phone, "Address" to address,
    "Emergency contact" to emergencyContact, "Email" to email, "Blood type" to bloodType.label,
    "Allergies" to allergies, "Chronic diseases" to chronicDiseases, "Medications" to medications,
    "Surgeries" to surgeries, "Medical history" to medicalHistory, "Dental history" to dentalHistory,
    "Medical alerts" to alerts, "Clinical notes" to notes,
)
