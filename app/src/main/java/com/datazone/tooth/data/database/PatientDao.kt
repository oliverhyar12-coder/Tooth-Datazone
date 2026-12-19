package com.datazone.tooth.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.datazone.tooth.domain.PatientSummary
import kotlinx.coroutines.flow.Flow

// Bind every search input. instr treats SQL wildcards literally.
private const val LIST = """
    SELECT id, name, birthDate, phone, archived FROM patients
    WHERE archived = :archived AND (
        :term = '' OR instr(nameKey, :term) > 0 OR
        instr(printf('td-%06d', id), :term) > 0 OR
        (:digits != '' AND instr(phoneDigits, :digits) > 0)
    ) ORDER BY """

@Dao
interface PatientDao {
    @Query("SELECT COUNT(*) FROM patients")
    fun count(): Flow<Long>

    @Query(LIST + "id DESC LIMIT :limit")
    fun newest(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query(LIST + "id ASC LIMIT :limit")
    fun oldest(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query(LIST + "nameKey, id LIMIT :limit")
    fun alphabetical(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query(LIST + "modifiedAt DESC, id DESC LIMIT :limit")
    fun updated(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query("SELECT * FROM patients WHERE id = :id")
    fun find(id: Long): Flow<PatientEntity?>

    @Query("SELECT * FROM patients WHERE id = :id")
    suspend fun snapshot(id: Long): PatientEntity?

    @Insert
    suspend fun add(entity: PatientEntity): Long

    @Update
    suspend fun update(entity: PatientEntity): Int

    @Query("UPDATE patients SET archived = :archive, modifiedAt = :now WHERE id = :id")
    suspend fun setArchived(id: Long, archive: Boolean, now: Long): Int
}
