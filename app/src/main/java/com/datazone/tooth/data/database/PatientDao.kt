package com.datazone.tooth.data.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.datazone.tooth.domain.PatientStats
import com.datazone.tooth.domain.PatientSummary
import kotlinx.coroutines.flow.Flow

private const val SUMMARY = "SELECT id, name, birthDate, phone, archived, registered FROM patients "

// Values are bound parameters. SQL wildcards in user input are literal characters.
private const val LIST = SUMMARY + """
    WHERE archived = :archived AND (
        :term = '' OR instr(nameKey, :term) > 0 OR instr(emailKey, :term) > 0 OR
        instr(printf('td-%06d', id), :term) > 0 OR
        (:digits != '' AND instr(phoneDigits, :digits) > 0)
    ) ORDER BY """

data class Candidate(
    @Embedded val summary: PatientSummary,
    val phoneDigits: String,
    val emailKey: String,
)

@Dao
interface PatientDao {
    @Query("SELECT COUNT(*) FROM patients")
    fun count(): Flow<Long>

    @Query("""
        SELECT
            (SELECT COUNT(*) FROM patients WHERE archived = 0) AS active,
            (SELECT COUNT(*) FROM patients WHERE archived = 1) AS archived,
            (SELECT COUNT(*) FROM patients WHERE registered >= :start AND registered < :end) AS thisMonth
    """)
    fun stats(start: String, end: String): Flow<PatientStats>

    @Query(SUMMARY + "ORDER BY registered DESC, id DESC LIMIT 5")
    fun recent(): Flow<List<PatientSummary>>

    @Query(LIST + "registered DESC, id DESC LIMIT :limit")
    fun newest(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query(LIST + "registered ASC, id ASC LIMIT :limit")
    fun oldest(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query(LIST + "nameKey, id LIMIT :limit")
    fun alphabetical(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query(LIST + "modifiedAt DESC, id DESC LIMIT :limit")
    fun updated(archived: Boolean, term: String, digits: String, limit: Int): Flow<List<PatientSummary>>

    @Query("""
        SELECT id, name, birthDate, phone, archived, registered, phoneDigits, emailKey
        FROM patients
        WHERE id != :excludeId AND (
            phoneDigits = :digits OR emailKey = NULLIF(:email, '') OR birthDate = :dob
        )
        ORDER BY archived, id
    """)
    suspend fun candidates(excludeId: Long, digits: String, email: String, dob: String): List<Candidate>

    @Query("SELECT * FROM patients WHERE id = :id")
    fun find(id: Long): Flow<PatientEntity?>

    @Query("SELECT * FROM patients WHERE id = :id")
    suspend fun snapshot(id: Long): PatientEntity?

    @Insert
    suspend fun add(entity: PatientEntity): Long

    @Update
    suspend fun update(entity: PatientEntity): Int

    @Query("""
        UPDATE patients SET archived = :archive, modifiedAt = MAX(modifiedAt + 1, :now)
        WHERE id = :id AND archived != :archive
    """)
    suspend fun setArchived(id: Long, archive: Boolean, now: Long): Int
}
