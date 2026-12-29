package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.domain.chart.*
import java.time.LocalDate
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Dispatchers

data class Course(val id: Long, val current: CareItem)

class ClinicalRepository(private val db: ToothDatabase) {
    private val dao = db.clinical()
    fun review(patient: Long) = dao.review(patient)
    fun history(patient: Long, limit: Int) = dao.history(patient, limit)
    fun detail(plan: Long) = dao.detail(plan)
    fun sessions(plan: Long, limit: Int) = dao.sessions(plan, limit)

    fun courses(patient: Long) = db.care().steps(patient).map { steps ->
        val roots = mutableMapOf<Long, Long>()
        val latest = mutableMapOf<Long, Course>()
        for (row in steps) {
            val id = row.step.id
            val root = row.step.previousId?.let(roots::getValue) ?: id
            roots[id] = root
            latest[root] = Course(root, row)
        }
        latest.values.sortedByDescending { it.current.step.id }
    }.flowOn(Dispatchers.Default)

    private suspend fun active(patient: Long) = requireNotNull(db.patients().snapshot(patient)?.takeUnless { it.archived }) {
        "Reopen an active patient."
    }

    private suspend fun validate(patient: Long, course: Course) {
        active(patient)
        require(courses(patient).first().contains(course)) { "Treatment changed. Reopen the plan." }
    }

    private suspend fun audit(patient: Long, action: String, detail: String) =
        db.care().audit(RecordEvent(patientId = patient, action = action, detail = detail))

    suspend fun reviewMedical(row: MedicalReview, previous: Long?) = db.withTransaction {
        val patient = active(row.patientId)
        require(patient.modifiedAt == row.patientVersion && review(patient.id).first()?.id == previous) {
            "Medical information changed. Review the current record."
        }
        require(!row.noAllergies || patient.allergies.isBlank()) { "Review the recorded allergies." }
        require(row.reviewDue.length == 10 && LocalDate.parse(row.reviewDue) >= LocalDate.now()) { "Select today or a later review date." }
        require(row.severity != Severity.CRITICAL || row.acknowledged) { "Acknowledge the critical alert." }
        dao.insert(row)
        audit(patient.id, "Medical review", listOf(row.severity.name, "Next review ${row.reviewDue}",
            if (row.noAllergies) "No known allergies" else patient.allergies.ifBlank { "Allergies unknown" },
            if (row.acknowledged) "Acknowledged" else "").filter(String::isNotEmpty).joinToString(" · "))
    }

    suspend fun describe(patient: Long, plan: Course, row: PlanDetail, previous: Long?) = db.withTransaction {
        validate(patient, plan)
        require(row.planId == plan.id && detail(plan.id).first()?.id == previous) { "Reopen the current details." }
        require(row.description.safeText(true) && row.description.length <= 2000) { "Use up to 2,000 characters." }
        require(listOfNotNull(row.estimate, row.actual).all { it in 0..MAX_AMOUNT })
        require(listOfNotNull(row.starts, row.expected).all { it.length == 10 && LocalDate.parse(it).year in 1..9999 }) {
            "Enter dates as YYYY-MM-DD."
        }
        val start = row.starts?.let(LocalDate::parse) ?: LocalDate.parse(plan.current.examDate)
        require(start >= LocalDate.parse(plan.current.examDate) &&
            (row.expected == null || LocalDate.parse(row.expected) >= start)) { "Check treatment dates against the planning exam." }
        dao.insert(row)
        audit(patient, "Plan #${plan.id} updated", "${row.priority} · ${row.description}")
    }

    suspend fun session(patient: Long, plan: Course, date: String, notes: String) = db.withTransaction {
        validate(patient, plan)
        require(plan.current.step.stage !in listOf(Stage.CANCELLED, Stage.COMPLETED))
        require(date.length == 10 && LocalDate.parse(date) in LocalDate.parse(plan.current.examDate)..LocalDate.now()) { "Check session date." }
        require(notes.isNotBlank() && notes.safeText(true) && notes.length <= 2000) { "Enter session notes up to 2,000 characters." }
        dao.insert(PlanSession(planId = plan.id, date = date, notes = notes.trim()))
        audit(patient, "Session · plan #${plan.id}", date)
    }

    fun photos(patient: Long, archived: Boolean, plan: Long?, limit: Int, offset: Int = 0) = dao.photos(patient, archived, plan, limit, offset)
    fun marks(file: Long) = dao.marks(file)

    suspend fun photo(patient: Long, photo: ClinicalPhoto, bytes: ByteArray) {
        require(photo.notes.safeText(true) && photo.notes.length <= 2000)
        require(photo.date.length == 10 && LocalDate.parse(photo.date) <= LocalDate.now())
        require(photo.fdi == null || Tooth.from(photo.fdi) != null)
        val jpeg = kotlinx.coroutines.withContext(Dispatchers.IO) {
            com.datazone.tooth.core.util.clinicalJpeg(bytes)
        }
        try {
            db.withTransaction {
                val person = active(patient)
                require(photo.date >= person.birthDate)
                if (photo.planId != null) {
                    val plan = courses(patient).first().single { it.id == photo.planId }
                    require(photo.fdi == plan.current.fdi)
                }
                val label = "${photo.phase} · ${photo.date}" + (photo.fdi?.let { " · FDI $it" } ?: "")
                val file = CareRepository(db).attach(patient, label, "image/jpeg", jpeg)
                dao.insert(photo.copy(fileId = file))
            }
        } finally {
            jpeg.fill(0)
        }
    }

    suspend fun annotate(patient: Long, mark: PhotoMark) = db.withTransaction {
        active(patient)
        require(db.care().file(patient, mark.fileId)?.archived == false)
        require(mark.xPermille in 0..1000 && mark.yPermille in 0..1000)
        require(mark.notes.isNotBlank() && mark.notes.safeText(true) && mark.notes.length <= 500) {
            "Enter a note up to 500 characters."
        }
        dao.insert(mark)
        audit(patient, "Annotated photo #${mark.fileId}", mark.notes)
    }

    suspend fun issue(patient: Patient, credentials: String, instructions: String, items: List<Medicine>) =
        db.withTransaction {
            val person = active(patient.id)
            require(person.modifiedAt == patient.modifiedAt) { "Reopen the current patient record." }
            val clinic = checkNotNull(db.clinic().clinic().first()).profile
            require(credentials.isNotBlank() && credentials.safeText() && credentials.length <= 160) {
                "Enter professional information up to 160 characters."
            }
            require(instructions.safeText(true) && instructions.length <= 2000) { "Use up to 2,000 characters." }
            require(items.size in 1..20 && items.all { it.valid() }) {
                "Complete medication, dosage, frequency and duration for each item (up to 160 characters each)."
            }
            val rx = Prescription(patientId = person.id, reference = "RX-" + java.util.UUID.randomUUID(),
                date = LocalDate.now().toString(), patientName = person.name, birthDate = person.birthDate,
                clinicName = clinic.name, dentist = clinic.dentist, phone = clinic.phone, address = clinic.address,
                credentials = credentials.trim(), instructions = instructions.trim())
            val id = dao.insert(rx)
            items.forEach { dao.insert(it.copy(id = 0, rxId = id)) }
            audit(person.id, "Prescription #$id", rx.reference)
            id
        }

    suspend fun prescription(patient: Long, id: Long) = db.withTransaction {
        requireNotNull(dao.prescription(patient, id)) to dao.medicines(id)
    }
}

internal fun Medicine.valid() = listOf(medication, dosage, frequency, duration).all {
    it.isNotBlank() && it.length <= 160 && it.safeText()
}

internal fun InvoiceLine.total(): Long {
    require(procedure.isNotBlank() && procedure.safeText() && procedure.length <= 160) { "Enter a procedure." }
    require(quantity in 1..999 && price in 1..MAX_AMOUNT && tax in 0..MAX_AMOUNT) {
        "Check quantity (1–999), price and tax."
    }
    val gross = Math.multiplyExact(price, quantity.toLong())
    require(discount in 0..gross) { "Discount exceeds the line amount." }
    return Math.addExact(gross - discount, tax).also { require(it <= MAX_AMOUNT) { "Line exceeds the limit." } }
}

internal fun invoiceTotal(lines: List<InvoiceLine>): Long {
    require(lines.size in 1..50)
    return lines.fold(0L) { sum, line -> Math.addExact(sum, line.total()) }
        .also { require(it in 1..MAX_AMOUNT) { "Check the invoice total." } }
}
