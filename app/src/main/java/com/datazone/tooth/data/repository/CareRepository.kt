package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.combine

data class PracticeTrends(
    val months: List<Pair<YearMonth, Long>>,
    val procedures: List<Pair<String, Long>>,
    val progress: Map<Stage, Long>,
) {
    val completed = progress[Stage.COMPLETED] ?: 0
    val tracked = progress.filterKeys { it != Stage.CANCELLED }.values.sum()
}

class CareRepository(private val db: ToothDatabase) {
    private val dao = db.care()
    fun pending(patient: Long, fdi: Int? = null) = dao.pending(patient, fdi)
    fun timeline(patient: Long, limit: Int) = dao.timeline(patient, limit)
    fun events(patient: Long, limit: Int) = dao.events(patient, limit)
    fun files(patient: Long, archived: Boolean, limit: Int) = dao.files(patient, archived, limit)
    fun calendar(range: ClosedRange<LocalDate>) = dao.calendar(range.start.toString(), range.endInclusive.toString())
    fun reminders(today: LocalDate) = dao.reminders(today.toString())

    fun trends(today: LocalDate) = combine(
        dao.registrations(today.withDayOfMonth(1).minusMonths(5).toString(), today.toString()),
        dao.common(), dao.progress(),
    ) { registrations, common, progress ->
        val grouped = registrations.associate { it.label to it.total }
        PracticeTrends((5 downTo 0).map { offset ->
            val month = YearMonth.from(today).minusMonths(offset.toLong())
            month to (grouped[month.toString()] ?: 0L)
        }, common.map { Condition.valueOf(it.label).labelFor(RecordType.COMPLETED) to it.total },
            progress.associate { Stage.valueOf(it.label) to it.total })
    }

    private suspend fun active(patient: Long) {
        require(db.patients().snapshot(patient)?.archived == false) { "Select an active patient." }
    }

    suspend fun plan(patient: Long, exam: Long, fdi: Int, code: Condition, faces: Set<Face>, notes: String) =
        db.withTransaction {
            active(patient)
            val tooth = Tooth.require(fdi)
            val site = db.dental().teeth(patient, exam).singleOrNull { it.fdi == fdi }
            requireNotNull(site) { "This tooth is not in this examination." }
            require(code.canRecordProcedure && (faces.isEmpty() || code.supportsFaces) &&
                tooth.faces.containsAll(faces)) { "Check the treatment and tooth surfaces." }
            require(notes.safeText(true) && notes.length <= 4000) { "Use up to 4,000 characters." }
            dao.step(TreatmentStep(toothId = site.id, code = code, faces = faces.sorted().joinToString(","),
                stage = Stage.PLANNED, notes = notes.trim(), recordedAt = System.currentTimeMillis()))
        }

    // A completed plan and its single billable chart procedure must commit or roll back together.
    suspend fun advance(patient: Long, step: Long, next: Stage, note: String, target: Exam? = null) =
        db.withTransaction {
            active(patient)
            val item = requireNotNull(dao.current(patient, step)) { "Treatment changed. Review the latest status." }
            val before = item.step
            require(before.stage.accepts(next)) { "This status change is unavailable." }
            require(note.safeText(true) && note.length <= 4000 && (next != Stage.CANCELLED || note.isNotBlank())) {
                "Enter a cancellation reason. Notes allow up to 4,000 characters."
            }
            val notes = note.trim().ifBlank { before.notes }
            val performed = if (next == Stage.COMPLETED) {
                val exam = requireNotNull(target) { "Open the examination in which treatment was performed." }
                val current = db.dental().exam(patient, exam.id)
                require(current != null && current.version == exam.version &&
                    item.permitsExam(current.exam.examDate, current.exam.id) &&
                    current.exam.dentition.contains(item.fdi)) { "Choose a current, compatible examination." }
                val faces = before.faces.split(",").filter { it.isNotEmpty() }.map(Face::valueOf).toSet()
                val finding = Finding(before.code, faces, RecordType.COMPLETED, notes)
                try {
                    LocalDentalRepository(db).save(patient, exam.id, exam.version, listOf(Change(item.fdi, finding)))
                } catch (e: InvalidChart) {
                    throw IllegalArgumentException(e.explanation)
                }
                checkNotNull(db.dental().exam(patient, exam.id)).version
            } else null
            dao.step(before.copy(id = 0, stage = next, notes = notes, recordedAt = System.currentTimeMillis(),
                previousId = step, performedId = performed))
        }

    suspend fun attach(patient: Long, label: String, mime: String, content: ByteArray) = db.withTransaction {
        active(patient)
        val name = label.trim()
        require(label.safeText() && name.length in 1..100 && content.size in 1..MAX_FILE_BYTES)
        require(when (mime) {
            "application/pdf" -> content.take(5).toByteArray().decodeToString() == "%PDF-"
            "image/png" -> content.take(8).toByteArray().contentEquals(
                byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 13, 10, 26, 10))
            "image/jpeg" -> content.size > 2 && content[0] == 0xff.toByte() && content[1] == 0xd8.toByte()
            else -> false
        }) { "Choose a PDF or an image." }
        val id = dao.addFile(ClinicalFile(patientId = patient, label = name, mime = mime,
            size = content.size, recordedAt = System.currentTimeMillis()))
        // Smaller than an Android CursorWindow and an authenticated backup frame.
        val chunk = FILE_CHUNK_BYTES
        for (start in content.indices step chunk) {
            val part = content.copyOfRange(start, minOf(start + chunk, content.size))
            try {
                dao.part(FilePart(id, start / chunk, part))
            } finally {
                part.fill(0)
            }
        }
        dao.audit(RecordEvent(patientId = patient, action = "Attached file #$id", detail = name))
        id
    }

    suspend fun read(patient: Long, id: Long): ByteArray = db.withTransaction {
        val file = requireNotNull(dao.file(patient, id))
        require(!file.archived && file.size in 1..MAX_FILE_BYTES)
        val result = ByteArray(file.size)
        // Stream one part at a time on the Room transaction thread. An 8 MiB
        // attachment must not also materialize as another 8 MiB list of blobs.
        try {
            var offset = 0
            dao.chunks(id).use { cursor ->
                while (cursor.moveToNext()) {
                    check(cursor.getLong(0) == cursor.position.toLong())
                    val bytes = cursor.getBlob(1)
                    try {
                        check(bytes.size in 1..minOf(FILE_CHUNK_BYTES, file.size - offset))
                        bytes.copyInto(result, offset)
                        offset += bytes.size
                    } finally {
                        bytes.fill(0)
                    }
                }
            }
            check(offset == file.size)
            result
        } catch (failure: Throwable) {
            result.fill(0)
            throw failure
        }
    }

    suspend fun archive(patient: Long, id: Long, archive: Boolean) = db.withTransaction {
        active(patient)
        require(dao.archive(patient, id, archive) == 1) { "Review the latest attachment." }
        dao.audit(RecordEvent(patientId = patient, action = if (archive) "Archived file" else "Restored file", detail = "#$id"))
    }

    companion object {
        const val MAX_FILE_BYTES = 8 * 1024 * 1024
        internal const val FILE_CHUNK_BYTES = 256 * 1024
    }
}
