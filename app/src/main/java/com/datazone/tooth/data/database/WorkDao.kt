package com.datazone.tooth.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// The first treatment root is the group identity. Each root belongs to at most one group.
@Entity(tableName = "plan_members", indices = [Index("groupId")], foreignKeys = [
    ForeignKey(TreatmentStep::class, ["id"], ["planId"]),
    ForeignKey(TreatmentStep::class, ["id"], ["groupId"]),
])
data class PlanMember(@PrimaryKey val planId: Long, val groupId: Long)

enum class RecallReason(val label: String) {
    CHECKUP("Checkup"), POST_OP("Post-op review"), CARE("Unfinished care")
}
enum class RecallState { OPEN, COMPLETED, CANCELLED }

@Entity(tableName = "recalls", indices = [
    Index("patientId", "id"), Index("previousId", unique = true), Index("recallState", "due"),
], foreignKeys = [
    ForeignKey(PatientEntity::class, ["id"], ["patientId"]),
    ForeignKey(Recall::class, ["id"], ["previousId"]),
])
data class Recall(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long, val reasonType: RecallReason, val due: String, val notes: String,
    val recallState: RecallState = RecallState.OPEN, val previousId: Long? = null,
    val recordedAt: Long = System.currentTimeMillis(),
)

data class RecallRow(@Embedded val recall: Recall, val replaced: Boolean)
data class DueItem(val patientId: Long, val name: String, val due: String, val source: String, val reference: Long, val label: String)

@Dao
interface WorkDao {
    @Query("""WITH RECURSIVE chain(id) AS (SELECT :performed UNION
        SELECT c.id FROM dental_changes c JOIN chain ON c.previousId=chain.id)
        SELECT c.id AS changeId,t.fdi,f.code,x.examDate FROM chain
        JOIN dental_changes c ON c.id=chain.id JOIN clinical_conditions f ON f.changeId=c.id
        JOIN exam_teeth t ON t.id=c.toothId JOIN dental_exams x ON x.id=t.examId
        WHERE x.patientId=:patient AND f.recordType='COMPLETED'
        AND NOT EXISTS(SELECT 1 FROM dental_changes n WHERE n.previousId=c.id)
        AND NOT EXISTS(SELECT 1 FROM entries e WHERE e.archived=0 AND e.kind='CHARGE'
            AND e.procedureId IN (SELECT id FROM chain))""")
    fun billable(patient: Long, performed: Long): Flow<Procedure?>

    @Insert suspend fun link(rows: List<PlanMember>)
    @Query("""SELECT m.* FROM plan_members m JOIN treatment_steps s ON m.planId=s.id
        JOIN exam_teeth t ON t.id=s.toothId JOIN dental_exams x ON x.id=t.examId
        WHERE x.patientId=:patient ORDER BY m.groupId DESC,m.planId""")
    fun memberships(patient: Long): Flow<List<PlanMember>>

    @Insert suspend fun append(row: Recall): Long
    @Query("""SELECT r.*, EXISTS(SELECT 1 FROM recalls n WHERE n.previousId=r.id) AS replaced
        FROM recalls r WHERE r.patientId=:patient ORDER BY r.id DESC LIMIT :limit""")
    fun history(patient: Long, limit: Int): Flow<List<RecallRow>>

    @Query("""SELECT * FROM recalls r WHERE r.patientId=:patient AND r.id=:id AND r.recallState='OPEN'
        AND NOT EXISTS(SELECT 1 FROM recalls n WHERE n.previousId=r.id)""")
    suspend fun pending(patient: Long, id: Long): Recall?

    @Query("""SELECT * FROM recalls r WHERE r.patientId=:patient AND r.id=:id AND r.recallState='OPEN'
        AND NOT EXISTS(SELECT 1 FROM recalls n WHERE n.previousId=r.id)""")
    fun observePending(patient: Long, id: Long): Flow<Recall?>

    @Query("""WITH RECURSIVE tasks(root,step) AS (
        SELECT s.id,s.id FROM treatment_steps s WHERE s.stage IN ('SCHEDULED','PLANNED')
        AND NOT EXISTS(SELECT 1 FROM treatment_steps n WHERE n.previousId=s.id)
        UNION ALL SELECT s.previousId,tasks.step FROM tasks JOIN treatment_steps s ON s.id=tasks.root
        WHERE s.previousId IS NOT NULL
    ), visits AS (
        SELECT p.id AS patientId,p.name,COALESCE(d.starts,CASE WHEN s.stage='SCHEDULED'
            THEN date(s.recordedAt/1000,'unixepoch','localtime') END) AS due,
            'PLAN' AS source,tasks.root AS reference,'FDI ' || t.fdi || ' · ' || s.code AS label
        FROM tasks JOIN treatment_steps s ON s.id=tasks.step JOIN treatment_steps origin ON origin.id=tasks.root
        JOIN exam_teeth t ON s.toothId=t.id JOIN dental_exams x ON x.id=t.examId JOIN patients p ON p.id=x.patientId
        LEFT JOIN plan_details d ON d.id=(SELECT MAX(id) FROM plan_details WHERE planId=tasks.root)
        WHERE p.archived=0 AND origin.previousId IS NULL
    )
    SELECT * FROM visits WHERE due<=:today
    UNION ALL
    SELECT p.id,p.name,r.due,'RECALL',r.id,r.reasonType FROM recalls r JOIN patients p ON p.id=r.patientId
        WHERE p.archived=0 AND r.recallState='OPEN' AND r.due<=:today
        AND NOT EXISTS(SELECT 1 FROM recalls n WHERE n.previousId=r.id)
    UNION ALL
    SELECT p.id,p.name,v.reviewDue,'REVIEW',v.id,'Medical review' FROM medical_reviews v JOIN patients p ON p.id=v.patientId
        WHERE p.archived=0 AND v.reviewDue<=:today
        AND NOT EXISTS(SELECT 1 FROM medical_reviews n WHERE n.patientId=v.patientId AND n.id>v.id)
    ORDER BY due DESC,patientId,reference""")
    fun due(today: String): Flow<List<DueItem>>
}
