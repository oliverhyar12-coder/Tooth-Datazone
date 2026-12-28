package com.datazone.tooth.data.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.datazone.tooth.domain.PatientStats
import com.datazone.tooth.domain.PatientSummary
import kotlinx.coroutines.flow.Flow

internal const val SUMMARY = "SELECT id, name, birthDate, phone, archived, registered, modifiedAt, nameKey FROM patients "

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

    @RawQuery(observedEntities = [PatientEntity::class])
    fun register(query: SupportSQLiteQuery): Flow<List<PatientSummary>>

    @RawQuery(observedEntities = [PatientEntity::class, TreatmentStep::class, ExamToothEntity::class, ExamEntity::class])
    fun registerWithPlans(query: SupportSQLiteQuery): Flow<List<PatientSummary>>

    // v1 did not collapse repeated whitespace. Keep those and non-ASCII keys for a
    // full Kotlin comparison, including differences between Android Unicode versions.
    @Query("""
        SELECT id, name, birthDate, phone, archived, registered, modifiedAt, nameKey, phoneDigits, emailKey
        FROM patients
        WHERE id != :excludeId AND (
            phoneDigits = :digits OR emailKey = NULLIF(:email, '') OR
            (birthDate = :dob AND (nameKey = :name OR instr(nameKey,'  ')>0 OR nameKey GLOB '*[^ -~]*'))
        )
        ORDER BY archived, id
    """)
    suspend fun candidates(excludeId: Long, digits: String, email: String, dob: String, name: String): List<Candidate>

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
        WHERE id = :id AND archived != :archive AND (:expected IS NULL OR modifiedAt = :expected)
    """)
    suspend fun setArchived(id: Long, archive: Boolean, now: Long, expected: Long?): Int
}
