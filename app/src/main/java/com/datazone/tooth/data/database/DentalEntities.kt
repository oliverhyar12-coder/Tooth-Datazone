package com.datazone.tooth.data.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.datazone.tooth.domain.chart.*

@Entity(
    tableName = "dental_exams",
    foreignKeys = [ForeignKey(PatientEntity::class, ["id"], ["patientId"])],
    indices = [Index("patientId", "examDate", "id")],
)
data class ExamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long,
    val examDate: String,
    val dentition: Dentition,
    val createdAt: Long,
    val note: String,
)

@Entity(
    tableName = "exam_teeth",
    foreignKeys = [ForeignKey(ExamEntity::class, ["id"], ["examId"])],
    indices = [Index("examId", "fdi", unique = true)],
)
data class ExamToothEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val examId: Long,
    val fdi: Int,
)

// A previous version can have only one successor and must belong to this exact exam tooth.
@Entity(
    tableName = "dental_changes",
    foreignKeys = [
        ForeignKey(ExamToothEntity::class, ["id"], ["toothId"]),
        ForeignKey(DentalChangeEntity::class, ["id", "toothId"], ["previousId", "toothId"]),
    ],
    indices = [
        Index("toothId", "id"), Index("previousId", unique = true),
        Index("id", "toothId", unique = true), Index("previousId", "toothId"),
    ],
)
data class DentalChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toothId: Long,
    val previousId: Long?,
    val action: ChangeKind,
    val reason: String,
    val recordedAt: Long,
)

@Entity(
    tableName = "clinical_conditions",
    foreignKeys = [ForeignKey(DentalChangeEntity::class, ["id"], ["changeId"])],
)
data class ClinicalConditionEntity(
    @PrimaryKey val changeId: Long,
    val code: Condition,
    val recordType: RecordType,
    val attention: Boolean,
)

@Entity(
    tableName = "finding_surfaces",
    primaryKeys = ["changeId", "face"],
    foreignKeys = [ForeignKey(ClinicalConditionEntity::class, ["changeId"], ["changeId"])],
)
data class SurfaceFindingEntity(val changeId: Long, val face: Face)

@Entity(
    tableName = "dental_notes",
    foreignKeys = [ForeignKey(ClinicalConditionEntity::class, ["changeId"], ["changeId"])],
)
data class DentalNoteEntity(@PrimaryKey val changeId: Long, val body: String)
