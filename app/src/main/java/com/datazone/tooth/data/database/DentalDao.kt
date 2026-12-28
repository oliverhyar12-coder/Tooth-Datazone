package com.datazone.tooth.data.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import com.datazone.tooth.domain.chart.Condition
import com.datazone.tooth.domain.chart.RecordType
import kotlinx.coroutines.flow.Flow

data class ExamRow(
    @Embedded val exam: ExamEntity,
    val version: Long,
    val findingCount: Int,
    val flaggedTeeth: String?,
)

data class PreviewRow(val fdi: Int, val code: Condition, val recordType: RecordType)

data class RevisionRow(
    val examId: Long,
    val examDate: String,
    val fdi: Int,
    @Embedded val change: DentalChangeEntity,
    @Embedded val condition: ClinicalConditionEntity?,
    val faces: String?,
    val body: String?,
)

// Counts use only the last revision of each finding. Invalidation has no condition row.
private const val SUMMARIES = """
    SELECT e.*, COALESCE(MAX(c.id), 0) AS version,
        COUNT(CASE WHEN successor.id IS NULL THEN f.changeId END) AS findingCount,
        GROUP_CONCAT(DISTINCT CASE WHEN successor.id IS NULL AND f.attention THEN t.fdi END) AS flaggedTeeth
    FROM dental_exams e
    JOIN exam_teeth t ON t.examId = e.id
    LEFT JOIN dental_changes c ON c.toothId = t.id
    LEFT JOIN dental_changes successor ON successor.previousId = c.id
    LEFT JOIN clinical_conditions f ON f.changeId = c.id
    WHERE e.patientId = :patientId
"""

private const val CHANGES = """
    SELECT e.id AS examId, e.examDate, t.fdi, c.*, f.*, n.body,
        (SELECT GROUP_CONCAT(s.face) FROM finding_surfaces s WHERE s.changeId = c.id) AS faces
    FROM dental_exams e
    JOIN exam_teeth t ON t.examId = e.id
    JOIN dental_changes c ON c.toothId = t.id
    LEFT JOIN clinical_conditions f ON f.changeId = c.id
    LEFT JOIN dental_notes n ON n.changeId = c.id
    WHERE e.patientId = :patientId
"""
private const val FOR_EXAM = CHANGES + " AND e.id = :examId ORDER BY c.id"

@Dao
interface DentalDao {
    @Query("SELECT EXISTS(SELECT 1 FROM dental_exams WHERE patientId=:patientId AND examDate<:date)")
    suspend fun hasExamBefore(patientId: Long, date: String): Boolean

    @Query(SUMMARIES + " GROUP BY e.id ORDER BY e.examDate DESC, e.id DESC")
    fun exams(patientId: Long): Flow<List<ExamRow>>

    @Query(SUMMARIES + " AND e.id = :examId GROUP BY e.id")
    suspend fun exam(patientId: Long, examId: Long): ExamRow?

    // Only active findings, without bringing notes or the entire change log into the profile.
    @Query("""
        SELECT t.fdi, f.code, f.recordType
        FROM dental_exams e
        JOIN exam_teeth t ON t.examId = e.id
        JOIN dental_changes c ON c.toothId = t.id
        JOIN clinical_conditions f ON f.changeId = c.id
        LEFT JOIN dental_changes successor ON successor.previousId = c.id
        WHERE e.patientId = :patientId AND e.id = :examId AND successor.id IS NULL
        ORDER BY f.attention DESC, c.id DESC LIMIT 3
    """)
    fun preview(patientId: Long, examId: Long): Flow<List<PreviewRow>>

    @Query(FOR_EXAM)
    fun revisions(patientId: Long, examId: Long): Flow<List<RevisionRow>>

    @Query(FOR_EXAM)
    suspend fun snapshot(patientId: Long, examId: Long): List<RevisionRow>

    @Query(CHANGES + " AND t.fdi = :fdi ORDER BY e.examDate DESC, e.id DESC, c.id DESC")
    fun toothHistory(patientId: Long, fdi: Int): Flow<List<RevisionRow>>

    @Query("""
        SELECT t.* FROM exam_teeth t JOIN dental_exams e ON e.id = t.examId
        WHERE t.examId = :examId AND e.patientId = :patientId
    """)
    suspend fun teeth(patientId: Long, examId: Long): List<ExamToothEntity>

    @Insert suspend fun create(exam: ExamEntity): Long
    @Insert suspend fun teeth(rows: List<ExamToothEntity>)
    @Insert suspend fun append(change: DentalChangeEntity): Long
    @Insert suspend fun condition(row: ClinicalConditionEntity)
    @Insert suspend fun surfaces(rows: List<SurfaceFindingEntity>)
    @Insert suspend fun note(row: DentalNoteEntity)
}
