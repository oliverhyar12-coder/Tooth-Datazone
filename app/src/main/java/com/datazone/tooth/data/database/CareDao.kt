package com.datazone.tooth.data.database

import androidx.room.*
import com.datazone.tooth.domain.Stage
import com.datazone.tooth.domain.chart.Condition
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "treatment_steps",
    foreignKeys = [
        ForeignKey(ExamToothEntity::class, ["id"], ["toothId"]),
        ForeignKey(TreatmentStep::class, ["id", "toothId"], ["previousId", "toothId"]),
        ForeignKey(ClinicalConditionEntity::class, ["changeId"], ["performedId"]),
    ],
    indices = [
        Index("toothId", "id"), Index("id", "toothId", unique = true),
        Index("previousId", "toothId"), Index("previousId", unique = true),
        Index("performedId", unique = true), Index("stage"),
    ],
)
data class TreatmentStep(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toothId: Long, val code: Condition, val faces: String,
    val stage: Stage, val notes: String, val recordedAt: Long,
    val previousId: Long? = null, val performedId: Long? = null,
)

@Entity(
    tableName = "record_events",
    foreignKeys = [ForeignKey(PatientEntity::class, ["id"], ["patientId"])],
    indices = [Index("patientId", "id")],
)
data class RecordEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long, val action: String, val detail: String,
    val recordedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "clinical_files",
    foreignKeys = [ForeignKey(PatientEntity::class, ["id"], ["patientId"])],
    indices = [Index("patientId", "archived", "id")],
)
data class ClinicalFile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long, val label: String, val mime: String,
    val size: Int, val recordedAt: Long, val archived: Boolean = false,
)

@Entity(
    tableName = "clinical_file_parts",
    primaryKeys = ["fileId", "position"],
    foreignKeys = [ForeignKey(ClinicalFile::class, ["id"], ["fileId"])],
)
data class FilePart(val fileId: Long, val position: Int, val bytes: ByteArray)

data class CareItem(@Embedded val step: TreatmentStep, val fdi: Int, val examId: Long, val examDate: String) {
    // The exam list uses the generated ID to order visits on the same calendar day.
    fun permitsExam(date: String, id: Long) = date > examDate || (date == examDate && id >= examId)
}
data class TimelineItem(
    val fdi: Int, val code: Condition?, val stage: String, val notes: String,
    val recordedAt: Long, val examId: Long, val examDate: String, val faces: String?,
)
data class CountByLabel(val label: String, val total: Long)
data class VisitTime(val date: String, val start: Int)

// SQLite preserves CROSS JOIN order. Start with one patient's indexed exams even
// before query planner statistics exist, instead of reading every clinic plan by stage.
private const val STEPS = """SELECT s.*, t.fdi, x.id AS examId, x.examDate FROM dental_exams x
    CROSS JOIN exam_teeth t ON t.examId=x.id CROSS JOIN treatment_steps s ON s.toothId=t.id
    LEFT JOIN treatment_steps next ON next.previousId=s.id
    WHERE x.patientId=:patient AND next.id IS NULL """

@Dao
interface CareDao {
    @Query("""SELECT s.*, t.fdi, x.id AS examId, x.examDate FROM dental_exams x
        JOIN exam_teeth t ON t.examId=x.id JOIN treatment_steps s ON s.toothId=t.id
        WHERE x.patientId=:patient ORDER BY s.id""")
    fun steps(patient: Long): Flow<List<CareItem>>

    @Insert suspend fun step(item: TreatmentStep): Long
    @Query(STEPS + "AND (:fdi IS NULL OR t.fdi=:fdi) AND s.stage IN ('PLANNED','SCHEDULED','HOLD','ONGOING') ORDER BY s.id DESC")
    fun pending(patient: Long, fdi: Int?): Flow<List<CareItem>>
    @Query(STEPS + "AND s.id=:id")
    suspend fun current(patient: Long, id: Long): CareItem?

    @Query("""SELECT t.fdi,s.code,s.stage AS stage,s.notes,s.recordedAt,x.id AS examId,x.examDate,s.faces
        FROM treatment_steps s JOIN exam_teeth t ON s.toothId=t.id JOIN dental_exams x ON t.examId=x.id
        WHERE x.patientId=:patient AND s.performedId IS NULL
        UNION ALL
        SELECT t.fdi,f.code,CASE WHEN c.action='INVALIDATE' THEN 'INVALIDATED'
          WHEN c.action!='ADD' THEN c.action || ' · ' || f.recordType ELSE f.recordType END,
          TRIM(IFNULL(n.body,'') || ' ' || c.reason),c.recordedAt,x.id,x.examDate,
          (SELECT GROUP_CONCAT(face) FROM finding_surfaces WHERE changeId=c.id)
        FROM dental_changes c JOIN exam_teeth t ON t.id=c.toothId JOIN dental_exams x ON x.id=t.examId
        LEFT JOIN clinical_conditions f ON f.changeId=c.id LEFT JOIN dental_notes n ON n.changeId=c.id
        WHERE x.patientId=:patient ORDER BY recordedAt DESC LIMIT :limit""")
    fun timeline(patient: Long, limit: Int): Flow<List<TimelineItem>>

    @Insert suspend fun audit(event: RecordEvent)
    @Query("SELECT * FROM record_events WHERE patientId=:patient ORDER BY id DESC LIMIT :limit")
    fun events(patient: Long, limit: Int): Flow<List<RecordEvent>>

    @Insert suspend fun addFile(file: ClinicalFile): Long
    @Insert suspend fun part(item: FilePart)
    @Query("SELECT * FROM clinical_files WHERE patientId=:patient AND archived=:archived ORDER BY id DESC LIMIT :limit")
    fun files(patient: Long, archived: Boolean, limit: Int): Flow<List<ClinicalFile>>
    @Query("SELECT * FROM clinical_files WHERE patientId=:patient AND id=:id")
    suspend fun file(patient: Long, id: Long): ClinicalFile?
    @Query("SELECT position,bytes FROM clinical_file_parts WHERE fileId=:id ORDER BY position")
    fun chunks(id: Long): android.database.Cursor
    @Query("UPDATE clinical_files SET archived=:archive WHERE patientId=:patient AND id=:id AND archived!=:archive")
    suspend fun archive(patient: Long, id: Long, archive: Boolean): Int

    @Query("""SELECT substr(registered,1,7) AS label, COUNT(*) AS total FROM patients
        WHERE registered BETWEEN :start AND :end GROUP BY label ORDER BY label""")
    fun registrations(start: String, end: String): Flow<List<CountByLabel>>
    @Query("""SELECT f.code AS label, COUNT(*) AS total FROM clinical_conditions f
        LEFT JOIN dental_changes next ON next.previousId=f.changeId
        WHERE next.id IS NULL AND f.recordType='COMPLETED' GROUP BY f.code ORDER BY total DESC, label LIMIT 5""")
    fun common(): Flow<List<CountByLabel>>
    @Query("""SELECT s.stage AS label, COUNT(*) AS total FROM treatment_steps s
        LEFT JOIN treatment_steps next ON next.previousId=s.id
        WHERE next.id IS NULL GROUP BY s.stage""")
    fun progress(): Flow<List<CountByLabel>>

    @Query("""SELECT a.*,p.name,p.archived FROM appointments a JOIN patients p ON p.id=a.patientId
        WHERE a.date BETWEEN :start AND :end ORDER BY a.date,a.start,a.id""")
    fun calendar(start: String, end: String): Flow<List<Booking>>
    @Query("""SELECT DISTINCT date,start FROM appointments WHERE status='BOOKED' AND date>=:today
        UNION SELECT r.due AS date,570 AS start FROM recalls r JOIN patients p ON p.id=r.patientId
        WHERE p.archived=0 AND r.recallState='OPEN' AND r.due>=:today
        AND NOT EXISTS(SELECT 1 FROM recalls n WHERE n.previousId=r.id) ORDER BY date,start""")
    fun reminders(today: String): Flow<List<VisitTime>>
}
