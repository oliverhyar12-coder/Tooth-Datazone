package com.datazone.tooth.presentation.chart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.datazone.tooth.domain.Patient
import com.datazone.tooth.domain.PatientRepository
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.patients.Load
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class Workstation(
    val patient: Patient,
    val exams: List<Exam>,
    val saved: Chart?,
    val comparison: Chart?,
)

data class DentalState(
    val records: Load<Workstation> = Load.Reading,
    val selection: Selection = Selection(),
    val steps: List<ChartDraft> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
) {
    val data get() = (records as? Load.Ready)?.value
    val draft get() = steps.lastOrNull()
    val chart get() = draft?.shown ?: data?.saved
    val dirty get() = !draft?.pending.isNullOrEmpty()
    val editable get() = !busy && data?.patient?.archived == false && chart != null && data?.comparison == null
}

private data class Request(val exam: Long?, val compare: Long? = null, val generation: Int = 0)

@OptIn(ExperimentalCoroutinesApi::class)
class DentalViewModel(
    private val patientId: Long,
    private val patients: PatientRepository,
    private val dental: DentalRepository,
    initialExam: Long?,
) : ViewModel() {
    private val request = MutableStateFlow(Request(initialExam))
    private val _state = MutableStateFlow(DentalState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            request.flatMapLatest { target ->
                combine(patients.find(patientId), dental.exams(patientId)) { patient, exams ->
                    checkNotNull(patient) to exams
                }.flatMapLatest { (patient, exams) ->
                    val current = target.exam?.let { id -> exams.single { it.id == id } } ?: exams.firstOrNull()
                    val other = target.compare?.let { id -> exams.single { it.id == id } }
                    combine(snapshot(current), snapshot(other)) { chart, comparison ->
                        Load.Ready(Workstation(patient, exams, chart, comparison)) as Load<Workstation>
                    }
                }.catch { emit(Load.Failed) }
            }.collect { records ->
                _state.update { it.copy(records = records) }
            }
        }
    }

    // The aggregate and detail queries can be invalidated in different orders.
    private fun snapshot(exam: Exam?): Flow<Chart?> {
        if (exam == null) return flowOf(null)
        return dental.revisions(patientId, exam.id)
            .filter { (it.lastOrNull()?.id ?: 0L) == exam.version }
            .map { Chart(exam, it) }
    }

    fun history(fdi: Int): Flow<Load<List<DatedRevision>>> = flow<Load<List<DatedRevision>>> {
        dental.toothHistory(patientId, fdi).collect { emit(Load.Ready(it)) }
    }.catch { emit(Load.Failed) }

    fun retry() {
        _state.update { it.copy(records = Load.Reading) }
        request.update { it.copy(generation = it.generation + 1) }
    }

    fun show(examId: Long?, comparison: Long? = null) {
        if (state.value.busy || state.value.dirty) return
        navigate(examId, comparison)
    }

    private fun navigate(examId: Long?, comparison: Long? = null) {
        _state.value = DentalState()
        request.update { Request(examId, comparison, it.generation + 1) }
    }

    fun select(fdi: Int) {
        val s = state.value
        if (s.busy) return
        val dentition = s.chart?.exam?.dentition ?: return
        val selection = if (s.data?.comparison != null) {
            if (!dentition.contains(fdi) && s.data?.comparison?.exam?.dentition?.contains(fdi) != true) return
            Selection(setOf(fdi))
        } else {
            if (!dentition.contains(fdi)) return
            s.selection.tap(fdi, dentition)
        }
        _state.value = s.copy(selection = selection)
    }

    fun toggleMultiple() {
        if (state.value.editable) _state.update { it.copy(selection = it.selection.toggleMultiple()) }
    }

    fun clearSelection() { _state.update { it.copy(selection = Selection()) } }
    fun clearError() { _state.update { it.copy(error = null) } }
    fun discard() { if (!state.value.busy) _state.update { it.copy(steps = emptyList(), error = null) } }
    fun undo() { if (!state.value.busy) _state.update { it.copy(steps = it.steps.dropLast(1), error = null) } }

    /** A form captures its opening version to avoid applying input to a changed selection. */
    fun apply(
        chart: Chart, ids: Set<Int>, original: Revision?, kind: ChangeKind, finding: Finding?, reason: String,
    ): String? {
        val s = state.value
        if (!s.editable || s.chart != chart || (original == null && ids != s.selection.ids)) {
            return "This chart changed. Close the form and review the selection."
        }
        return try {
            val draft = s.draft ?: ChartDraft(chart)
            val next = if (original == null) draft.add(ids, checkNotNull(finding))
                else draft.revise(original.id, kind, finding, reason)
            _state.value = s.copy(steps = s.steps + next, error = null)
            null
        } catch (e: InvalidChart) {
            e.explanation
        } catch (_: ChartConflict) {
            "This finding has changed. Review it before continuing."
        }
    }

    fun create(date: LocalDate, dentition: Dentition, note: String, done: () -> Unit) {
        if (state.value.dirty || state.value.data?.patient?.archived != false) return
        write {
            val id = dental.create(patientId, date, dentition, note)
            done()
            navigate(id)
        }
    }

    fun save() {
        val s = state.value
        val draft = s.draft ?: return
        if (!s.editable || !s.dirty) return
        val exam = draft.base.exam
        write {
            dental.save(patientId, exam.id, exam.version, draft.changes)
            navigate(exam.id)
            _state.update { it.copy(selection = s.selection) }
        }
    }

    private fun write(block: suspend () -> Unit) {
        if (state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidChart) {
                _state.update { it.copy(error = e.explanation) }
            } catch (_: ChartConflict) {
                _state.update { it.copy(error = "The record changed or was archived. Review your edits and reload before saving.") }
            } catch (_: Exception) {
                _state.update { it.copy(error = "Unable to save. Check device storage and try again.") }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
