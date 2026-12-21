package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.safeText
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class LocalDentalRepository(private val database: ToothDatabase) : DentalRepository {
    private val dao = database.dental()

    override fun exams(patientId: Long) =
        dao.exams(patientId).map { rows -> rows.map { it.toExam() } }.flowOn(Dispatchers.Default)

    override fun preview(patientId: Long, examId: Long) = dao.preview(patientId, examId).map { rows ->
        rows.map { FindingPreview(it.fdi, it.code, it.recordType) }
    }

    override fun revisions(patientId: Long, examId: Long) =
        dao.revisions(patientId, examId).map { rows -> rows.map { it.toRevision() } }.flowOn(Dispatchers.Default)

    override fun toothHistory(patientId: Long, fdi: Int) =
        dao.toothHistory(patientId, Tooth.require(fdi).fdi).map { rows ->
            rows.map { DatedRevision(it.examId, LocalDate.parse(it.examDate), it.toRevision()) }
        }.flowOn(Dispatchers.Default)

    private suspend fun activePatient(patientId: Long): PatientEntity {
        val patient = database.patients().snapshot(patientId) ?: throw ChartConflict()
        if (patient.archived) throw ChartConflict()
        return patient
    }

    override suspend fun create(patientId: Long, date: LocalDate, dentition: Dentition, note: String): Long =
        database.withTransaction {
            val patient = activePatient(patientId)
            examDateError(date, LocalDate.parse(patient.birthDate))?.let { throw InvalidChart(it) }
            if (!note.safeText(true)) throw InvalidChart("Remove control characters from the exam note.")
            if (note.length > 4000) throw InvalidChart("Use up to 4,000 characters for the examination note.")
            val id = dao.create(ExamEntity(
                patientId = patientId, examDate = date.toString(), dentition = dentition,
                createdAt = System.currentTimeMillis(), note = note.trim(),
            ))
            // An empty tooth record identifies a chart position. Only findings assert clinical facts.
            dao.teeth(dentition.teeth.map { ExamToothEntity(examId = id, fdi = it.fdi) })
            id
        }

    override suspend fun save(patientId: Long, examId: Long, version: Long, changes: List<Change>) {
        require(changes.isNotEmpty())
        database.withTransaction {
            activePatient(patientId)
            val exam = dao.exam(patientId, examId)?.toExam() ?: throw ChartConflict()
            if (exam.version != version) throw ChartConflict()
            val chart = Chart(exam, dao.snapshot(patientId, examId).map { it.toRevision() })
            validateChanges(chart, changes)
            val teeth = dao.teeth(patientId, examId).associate { it.fdi to it.id }
            val now = System.currentTimeMillis()
            for (change in changes) {
                val id = dao.append(DentalChangeEntity(
                    toothId = teeth.getValue(change.fdi), previousId = change.previousId,
                    action = change.kind, reason = change.reason.trim(), recordedAt = now,
                ))
                val finding = change.finding ?: continue
                dao.condition(ClinicalConditionEntity(id, finding.condition, finding.type, finding.attention))
                if (finding.faces.isNotEmpty()) dao.surfaces(finding.faces.map { SurfaceFindingEntity(id, it) })
                if (finding.notes.isNotBlank()) dao.note(DentalNoteEntity(id, finding.notes.trim()))
            }
        }
    }
}

private fun ExamRow.toExam() = Exam(
    exam.id, exam.patientId, LocalDate.parse(exam.examDate), exam.dentition, exam.createdAt,
    exam.note, version, findingCount, flaggedTeeth?.split(',')?.map { it.toInt() }?.sorted().orEmpty(),
)

private fun RevisionRow.toRevision(): Revision {
    val finding = condition?.let {
        val surfaceSet = faces?.split(',')?.map { name -> Face.valueOf(name) }?.toSet().orEmpty()
        Finding(it.code, surfaceSet, it.recordType, body.orEmpty(), it.attention)
    }
    check((finding == null) == (change.action == ChangeKind.INVALIDATE))
    return Revision(change.id, Change(fdi, finding, change.action, change.previousId, change.reason), change.recordedAt)
}
