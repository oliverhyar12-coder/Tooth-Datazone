package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalDentalRepository
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.chart.*
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DentalDataTest {
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), ToothDatabase::class.java,
    ).build()
    private val patients = LocalPatientRepository(db)
    private val repo = LocalDentalRepository(db)
    private val today = LocalDate.of(2026, 2, 6)
    private val caries = Finding(Condition.CARIES, setOf(Face.O), notes = "Example finding", attention = true)
    private lateinit var exam: Exam

    @Before fun setup() = runBlocking {
        patients.add(PatientInfo("Test One", "1990-06-03", phone = "2025550101"))
        patients.add(PatientInfo("Test Two", "1995-01-01", phone = "2025550102"))
        repo.create(1, today, Dentition.MIXED, "First exam")
        exam = repo.exams(1).first().single()
    }

    @After fun close() = db.close()

    @Test fun birthDateCorrectionCannotMovePastAnExistingExam() = runBlocking {
        val original = patients.find(1).first()!!
        val error = runCatching {
            patients.edit(1, original.info.copy(birthDate = today.plusDays(1).toString()))
        }.exceptionOrNull()
        assertTrue(error is com.datazone.tooth.domain.BirthDateAfterExam)
        assertEquals(original, patients.find(1).first())
        assertEquals(1, db.care().events(1, 5).first().size)
        patients.edit(1, original.info.copy(birthDate = today.toString()))
        assertEquals(today.toString(), patients.find(1).first()!!.info.birthDate)
        assertEquals(exam, repo.exams(1).first().single())
    }

    @Test fun previousChartsStayIndependentAndSameDayExamsAreOrdered() = runBlocking {
        repo.save(1, exam.id, 0, listOf(Change(55, caries), Change(16, caries)))
        val new = repo.create(1, today, Dentition.PERMANENT, "")
        val oldest = repo.create(1, today.minusDays(1), Dentition.PRIMARY, "")
        repo.save(1, new, 0, listOf(Change(16, Finding(Condition.HEALTHY))))
        val history = repo.exams(1).first()
        assertEquals(listOf(new, exam.id, oldest), history.map { it.id })
        assertEquals(listOf(16,55), history[1].attention)
        assertEquals(listOf(new, exam.id), repo.toothHistory(1, 16).first().map { it.examId })
        assertEquals(2, repo.revisions(1, exam.id).first().size)
        assertEquals(20, db.dental().teeth(1, oldest).size)
        assertEquals(32, db.dental().teeth(1, new).size)
        assertEquals(52, db.dental().teeth(1, exam.id).size)
        assertTrue(runCatching { repo.save(1, new, history.first().version, listOf(Change(55, caries))) }
            .exceptionOrNull() is InvalidChart)
    }

    @Test fun revisionsAreAppendOnlyAndInvalidationRemovesOnlyTheTarget() = runBlocking {
        val filling = Finding(Condition.FILLING, setOf(Face.D), RecordType.COMPLETED)
        repo.save(1, exam.id, 0, listOf(Change(26, caries), Change(26, filling)))
        suspend fun versions() = repo.revisions(1, exam.id).first()
        val original = versions().first()
        val edited = caries.copy(notes = "Revised test note")
        repo.save(1, exam.id, versions().last().id, listOf(Change(26, edited, ChangeKind.EDIT, original.id)))
        val edit = versions().last()
        val corrected = edited.copy(faces = setOf(Face.M))
        repo.save(1, exam.id, edit.id, listOf(Change(26, corrected, ChangeKind.CORRECT, edit.id, "Surface error")))
        val correction = versions().last()
        repo.save(1, exam.id, correction.id, listOf(
            Change(26, null, ChangeKind.INVALIDATE, correction.id, "Example reason"),
        ))
        val saved = versions()
        assertEquals(5, saved.size)
        assertEquals(caries, saved.first().finding)
        assertEquals("Surface error", saved[3].change.reason)
        assertEquals(filling, saved.active().single().finding)
        assertTrue(saved.all { it.recordedAt > 0 })
        val summary = repo.exams(1).first().single()
        assertEquals(1, summary.count)
        assertTrue(summary.attention.isEmpty())
        assertEquals(listOf(FindingPreview(26, Condition.FILLING, RecordType.COMPLETED)),
            repo.preview(1, exam.id).first())
    }

    @Test fun wrongPatientArchiveAndCrossExamReferencesFailClosed() = runBlocking {
        repo.save(1, exam.id, 0, listOf(Change(16, caries)))
        val rev = repo.revisions(1, exam.id).first().single()
        val other = repo.create(2, today, Dentition.PERMANENT, "")
        val cancel = Change(16, null, ChangeKind.INVALIDATE, rev.id, "Test error")
        assertTrue(repo.preview(2, exam.id).first().isEmpty())
        assertTrue(repo.revisions(2, exam.id).first().isEmpty())
        assertTrue(repo.toothHistory(2, 16).first().isEmpty())
        assertTrue(runCatching { repo.save(2, exam.id, rev.id, listOf(cancel)) }.exceptionOrNull() is ChartConflict)
        assertTrue(runCatching { repo.save(2, other, 0, listOf(cancel)) }.exceptionOrNull() is ChartConflict)
        assertTrue(runCatching { repo.save(1, exam.id, rev.id, listOf(cancel.copy(fdi = 17))) }
            .exceptionOrNull() is ChartConflict)
        patients.setArchived(1, true)
        assertTrue(runCatching { repo.save(1, exam.id, rev.id, listOf(cancel)) }.exceptionOrNull() is ChartConflict)
        assertTrue(runCatching { repo.create(1, today, Dentition.PRIMARY, "") }.exceptionOrNull() is ChartConflict)
        assertEquals(rev, repo.revisions(1, exam.id).first().single())
        assertTrue(repo.revisions(2, other).first().isEmpty())
    }

    @Test fun invalidBatchIsAtomicAndRacingWritersCannotOverwriteAnotherSnapshot() = runBlocking {
        val invalid = listOf(Change(16, caries), Change(11, caries))
        assertTrue(runCatching { repo.save(1, exam.id, 0, invalid) }.exceptionOrNull() is InvalidChart)
        assertTrue(repo.revisions(1, exam.id).first().isEmpty())
        val writes = listOf(16,26).map { async { runCatching { repo.save(1, exam.id, 0, listOf(Change(it, caries))) } } }
        val outcomes = writes.awaitAll()
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(1, outcomes.count { it.exceptionOrNull() is ChartConflict })
        assertEquals(1, repo.exams(1).first().single().count)
    }
}
