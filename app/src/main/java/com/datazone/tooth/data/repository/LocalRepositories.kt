package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.AppSettingsEntity
import com.datazone.tooth.data.database.ClinicEntity
import com.datazone.tooth.data.database.PatientEntity
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.ClinicRepository
import com.datazone.tooth.domain.Patient
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.PatientQuery
import com.datazone.tooth.domain.PatientRepository
import com.datazone.tooth.domain.Preferences
import com.datazone.tooth.domain.SortOrder
import com.datazone.tooth.domain.digits
import com.datazone.tooth.domain.errors
import com.datazone.tooth.domain.searchKey
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class LocalClinicRepository(private val database: ToothDatabase) : ClinicRepository {
    private val dao = database.clinic()

    suspend fun initialize(clinic: Clinic) {
        require(clinic.errors().isEmpty())
        val now = System.currentTimeMillis()
        dao.initialize(
            ClinicEntity(profile = clinic.normalized(), createdAt = now, modifiedAt = now),
            AppSettingsEntity(preferences = Preferences(), createdAt = now, modifiedAt = now),
        )
    }

    override fun observeClinic() = dao.clinic().map { checkNotNull(it).profile }

    override fun observePreferences() = dao.settings().map { checkNotNull(it).preferences }

    override suspend fun updateClinic(clinic: Clinic) {
        require(clinic.errors().isEmpty())
        val current = checkNotNull(dao.clinic().first())
        check(dao.save(current.copy(profile = clinic.normalized(), modifiedAt = System.currentTimeMillis())) == 1)
    }

    override suspend fun updatePreferences(preferences: Preferences) {
        val current = checkNotNull(dao.settings().first())
        check(dao.save(current.copy(preferences = preferences, modifiedAt = System.currentTimeMillis())) == 1)
    }
}

class LocalPatientRepository(private val database: ToothDatabase) : PatientRepository {
    private val dao = database.patients()

    override fun count() = dao.count()

    override fun patients(query: PatientQuery) = with(query) {
        require(limit > 0)
        val term = text.searchKey()
        val phone = if (term.all { it in "+0123456789(). -" }) term.digits() else ""
        when (order) {
            SortOrder.NEWEST -> dao.newest(archived, term, phone, limit)
            SortOrder.OLDEST -> dao.oldest(archived, term, phone, limit)
            SortOrder.NAME -> dao.alphabetical(archived, term, phone, limit)
            SortOrder.UPDATED -> dao.updated(archived, term, phone, limit)
        }
    }

    override fun find(id: Long) = dao.find(id).map { row ->
        row?.let { Patient(id, it.info, LocalDate.parse(it.registered), it.archived, it.modifiedAt) }
    }

    override suspend fun add(info: PatientInfo): Long {
        require(info.errors().isEmpty())
        val now = System.currentTimeMillis()
        return dao.add(
            PatientEntity(
                info = info.normalized(), nameKey = info.name.searchKey(), phoneDigits = info.phone.digits(),
                registered = LocalDate.now().toString(), createdAt = now, modifiedAt = now,
            ),
        )
    }

    override suspend fun edit(id: Long, info: PatientInfo) {
        require(info.errors().isEmpty())
        database.withTransaction {
            val current = checkNotNull(dao.snapshot(id))
            check(!current.archived)
            val row = current.copy(
                info = info.normalized(), nameKey = info.name.searchKey(),
                phoneDigits = info.phone.digits(), modifiedAt = System.currentTimeMillis(),
            )
            check(dao.update(row) == 1)
        }
    }

    override suspend fun setArchived(id: Long, archived: Boolean) {
        check(dao.setArchived(id, archived, System.currentTimeMillis()) == 1)
    }
}
