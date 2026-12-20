package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.AppSettingsEntity
import com.datazone.tooth.data.database.ClinicEntity
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.ClinicRepository
import com.datazone.tooth.domain.Preferences
import com.datazone.tooth.domain.errors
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
