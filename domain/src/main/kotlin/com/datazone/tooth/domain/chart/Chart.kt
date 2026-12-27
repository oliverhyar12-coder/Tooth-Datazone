package com.datazone.tooth.domain.chart

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Qualitative observations only. No measured angle or scan is inferred. */
enum class OrientationAxis { MESIODISTAL, FACIOLINGUAL, ROTATION }

enum class Condition(
    val label: String,
    val code: String,
    val supportsFaces: Boolean = false,
    val canRecordProcedure: Boolean = false,
    val axis: OrientationAxis? = null,
) {
    HEALTHY("Healthy tooth", "H"),
    CARIES("Dental caries", "Ca", true),
    MISSING("Missing tooth", "M"),
    FRACTURE("Fractured tooth", "Fr", true),
    IMPACTED("Impacted tooth", "Im"),
    MOBILITY("Mobility", "Mo"),
    FILLING("Existing filling", "F", true, true),
    CROWN("Crown", "Cr", canRecordProcedure = true),
    IMPLANT("Dental implant", "DI", canRecordProcedure = true),
    ROOT_CANAL("Root canal treatment", "RC", canRecordProcedure = true),
    BRIDGE("Bridge", "Br", canRecordProcedure = true),
    SEALANT("Sealant", "S", true, true),
    RETAINED_ROOT("Retained root", "RR"),
    UNERUPTED("Unerupted tooth", "U"),
    EXTRACTED("Extracted tooth", "Ex", canRecordProcedure = true),
    OTHER("Other clinical finding", "+", true),
    MESIAL_TILT("Mesial crown tilt", "Mt", axis = OrientationAxis.MESIODISTAL),
    DISTAL_TILT("Distal crown tilt", "Dt", axis = OrientationAxis.MESIODISTAL),
    FACIAL_TILT("Facial crown tilt", "Ft", axis = OrientationAxis.FACIOLINGUAL),
    INNER_TILT("Lingual or palatal crown tilt", "Lt", axis = OrientationAxis.FACIOLINGUAL),
    MESIAL_OUT("Rotation · mesial edge facial", "Mr", axis = OrientationAxis.ROTATION),
    DISTAL_OUT("Rotation · distal edge facial", "Dr", axis = OrientationAxis.ROTATION);

    fun labelFor(type: RecordType) =
        if (this == FILLING && type == RecordType.COMPLETED) "Filling" else label
}

enum class RecordType(val label: String) {
    OBSERVED("Observed"), COMPLETED("Completed procedure")
}

data class Finding(
    val condition: Condition,
    val faces: Set<Face> = emptySet(),
    val type: RecordType = RecordType.OBSERVED,
    val notes: String = "",
    val attention: Boolean = false,
) {
    val label get() = condition.labelFor(type)
    val site get() = if (faces.isEmpty()) "Whole tooth" else Face.entries.filter { it in faces }.joinToString(" · ")
}

enum class ChangeKind(val label: String) {
    ADD("Added"), EDIT("Edited"), CORRECT("Corrected"), INVALIDATE("Invalidated")
}

/** A replacement links to the previous version. An invalidation has no new finding. */
data class Change(
    val fdi: Int,
    val finding: Finding?,
    val kind: ChangeKind = ChangeKind.ADD,
    val previousId: Long? = null,
    val reason: String = "",
)

data class Revision(val id: Long, val change: Change, val recordedAt: Long) {
    val fdi get() = change.fdi
    val finding get() = change.finding
}

data class Exam(
    val id: Long,
    val patientId: Long,
    val date: LocalDate,
    val dentition: Dentition,
    val createdAt: Long,
    val note: String,
    val version: Long,
    val count: Int,
    val attention: List<Int>,
) {
    fun isBefore(other: Exam) = date < other.date || (date == other.date && id < other.id)
}

data class FindingPreview(val fdi: Int, val condition: Condition, val type: RecordType)

data class DatedRevision(val examId: Long, val date: LocalDate, val revision: Revision)

data class Chart(val exam: Exam, val revisions: List<Revision>) {
    val current = revisions.active()
    val byTooth = current.groupBy { it.fdi }
}

fun List<Revision>.active(): List<Revision> {
    val superseded = mapNotNullTo(mutableSetOf()) { it.change.previousId }
    return filter { it.finding != null && it.id !in superseded }
}

fun examDateError(date: LocalDate, birth: LocalDate, today: LocalDate = LocalDate.now()): String? = when {
    date < birth -> "The examination predates the patient’s birth."
    date > today -> "The examination date is in the future."
    else -> null
}

interface DentalRepository {
    fun exams(patientId: Long): Flow<List<Exam>>
    fun preview(patientId: Long, examId: Long): Flow<List<FindingPreview>>
    fun revisions(patientId: Long, examId: Long): Flow<List<Revision>>
    fun toothHistory(patientId: Long, fdi: Int): Flow<List<DatedRevision>>
    suspend fun create(patientId: Long, date: LocalDate, dentition: Dentition, note: String): Long
    suspend fun save(patientId: Long, examId: Long, version: Long, changes: List<Change>)
}

class ChartConflict : Exception()
class InvalidChart(val explanation: String) : Exception()
