package com.datazone.tooth.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ClinicDao {
    @Query("SELECT * FROM clinic WHERE id = 1")
    fun clinic(): Flow<ClinicEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun settings(): Flow<AppSettingsEntity?>

    @Insert
    suspend fun insertClinic(clinic: ClinicEntity)

    @Insert
    suspend fun insertSettings(settings: AppSettingsEntity)

    @Transaction
    suspend fun initialize(clinic: ClinicEntity, settings: AppSettingsEntity) {
        insertClinic(clinic)
        insertSettings(settings)
    }

    @Update
    suspend fun save(clinic: ClinicEntity): Int

    @Update
    suspend fun save(settings: AppSettingsEntity): Int
}
