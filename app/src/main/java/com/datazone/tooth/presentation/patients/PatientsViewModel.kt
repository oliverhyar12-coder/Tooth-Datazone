package com.datazone.tooth.presentation.patients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.DentalRepository
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Reading : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

data class Overview(val stats: PatientStats, val recent: List<PatientSummary>)

@OptIn(ExperimentalCoroutinesApi::class)
class PatientsViewModel(
    private val patients: PatientRepository,
    private val preference: SortPreference,
    private val dental: DentalRepository,
) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    private val _query = MutableStateFlow(PatientQuery())
    val query = _query.asStateFlow()
    private val _selection = MutableStateFlow<Long?>(null)
    val selection = _selection.asStateFlow()
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _duplicates = MutableStateFlow<List<DuplicateMatch>>(emptyList())
    val duplicates = _duplicates.asStateFlow()
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()
    private val history = mutableListOf<PatientCursor?>()
    private var sortChanged = false

    init {
        viewModelScope.launch {
            try {
                val order = preference.read()
                if (!sortChanged) _query.update { it.copy(order = order) }
            } catch (_: IOException) {
                _notice.value = "Couldn’t load your sort preference. Showing newest first."
            }
        }
    }

    // Keep birthdays and calendar-month totals current during a long clinic session.
    val today = flow {
        while (true) {
            emit(LocalDate.now())
            delay(30_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), LocalDate.now())

    private fun <T> observe(source: () -> Flow<T>): Flow<Load<T>> = refresh.flatMapLatest {
        flow<Load<T>> {
            emit(Load.Reading)
            source().collect { emit(Load.Ready(it)) }
        }.catch { emit(Load.Failed) }
    }

    val dashboard = today.map(YearMonth::from).distinctUntilChanged().flatMapLatest { month ->
        observe { patients.stats(month).combine(patients.recent(), ::Overview) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), Load.Reading)

    val results = query.flatMapLatest { filter ->
        // Only age and registration-date filters need a fresh query at midnight.
        val dates = if (filter.filters.children || filter.filters.thisMonth) today else flowOf(Unit)
        dates.flatMapLatest {
            observe {
                flow {
                    // Cancel obsolete searches before touching the encrypted database.
                    if (filter.text.isNotBlank() && filter.after == null) delay(140)
                    emitAll(patients.patients(filter.copy(limit = filter.limit + 1)).distinctUntilChanged())
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), Load.Reading)

    fun examinations(id: Long) = observe { dental.exams(id) }

    fun preview(id: Long, examId: Long) = observe { dental.preview(id, examId) }

    fun find(id: Long) = observe { patients.find(id) }

    fun filter(value: PatientQuery) {
        val previous = query.value
        if (value == previous) return
        if (value.order != previous.order) {
            sortChanged = true
            viewModelScope.launch {
                try {
                    preference.write(value.order)
                } catch (_: IOException) {
                    _notice.value = "This sort order will only apply to this session."
                }
            }
        }
        history.clear()
        _query.value = value.copy(limit = 50, after = null)
        select(null)
    }

    fun showPatient(id: Long, archived: Boolean = false) {
        filter(PatientQuery(order = query.value.order, archived = archived))
        select(id)
    }

    fun select(id: Long?) {
        _selection.value = id
        clearError()
    }

    fun nextPage(filter: PatientQuery, last: PatientSummary) {
        if (query.value != filter) return
        history.add(filter.after)
        _query.value = filter.copy(after = last.cursor(filter.order))
        select(null)
    }

    fun previousPage(filter: PatientQuery) {
        if (query.value != filter || history.isEmpty()) return
        _query.value = filter.copy(after = history.removeAt(history.lastIndex))
        select(null)
    }
    fun retry() { refresh.update { it + 1 } }
    fun clearNotice() { _notice.value = null }
    fun clearError() {
        _error.value = null
        _duplicates.value = emptyList()
    }

    fun save(patient: Patient?, info: PatientInfo, reviewed: Set<Long>, saved: (Long) -> Unit) = mutate {
        val savedId = if (patient == null) {
            patients.add(info, reviewed)
        } else {
            patients.edit(patient.id, info, reviewed, patient.modifiedAt)
            patient.id
        }
        _notice.value = if (patient == null) "Patient registered" else "Changes saved"
        saved(savedId)
    }

    fun archive(patient: Patient) = mutate {
        patients.setArchived(patient.id, !patient.archived, patient.modifiedAt)
        _notice.value = if (patient.archived) "Patient restored" else "Patient archived"
        if (selection.value == patient.id) select(null)
    }

    private fun mutate(write: suspend () -> Unit) {
        if (_saving.value) return
        _saving.value = true
        clearError()
        viewModelScope.launch {
            try {
                write()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (warning: PotentialDuplicates) {
                _duplicates.value = warning.matches
            } catch (_: BirthDateAfterExam) {
                _error.value = "An examination predates this birth date. Check the date and patient record."
            } catch (_: StalePatient) {
                _error.value = "This record changed. Reopen the patient before making further changes."
            } catch (_: Exception) {
                _error.value = "Couldn’t save this record. Check your entries and local storage, then retry."
            } finally {
                _saving.value = false
            }
        }
    }
}
