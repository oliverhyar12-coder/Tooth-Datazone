package com.datazone.tooth.presentation.patients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.datazone.tooth.domain.*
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

data class Overview(val total: Long, val recent: List<PatientSummary>)

@OptIn(ExperimentalCoroutinesApi::class)
class PatientsViewModel(private val patients: PatientRepository) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    private val _query = MutableStateFlow(PatientQuery())
    val query = _query.asStateFlow()
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private fun <T> observe(source: () -> Flow<T>): Flow<Load<T>> = refresh.flatMapLatest {
        flow<Load<T>> {
            emit(Load.Reading)
            source().collect { emit(Load.Ready(it)) }
        }.catch { emit(Load.Failed) }
    }

    val dashboard = observe {
        val recent = patients.patients(PatientQuery(order = SortOrder.UPDATED, limit = 5))
        patients.count().combine(recent, ::Overview)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), Load.Reading)

    val results = query.flatMapLatest { filter ->
        observe {
            flow {
                if (filter.text.isNotEmpty()) delay(180)
                // A single extra row tells us whether to offer another page.
                emitAll(patients.patients(filter.copy(limit = filter.limit + 1)))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), Load.Reading)

    fun find(id: Long) = observe { patients.find(id) }

    fun filter(value: PatientQuery) { _query.value = value.copy(limit = 50) }
    fun more() { _query.update { it.copy(limit = it.limit + 50) } }
    fun retry() { refresh.update { it + 1 } }
    fun clearError() { _error.value = null }

    fun save(id: Long?, info: PatientInfo, saved: (Long) -> Unit) = mutate {
        val savedId = if (id == null) patients.add(info) else {
            patients.edit(id, info)
            id
        }
        saved(savedId)
    }

    fun archive(patient: Patient) = mutate {
        patients.setArchived(patient.id, !patient.archived)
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
            } catch (_: Exception) {
                _error.value = "Couldn’t save this record. Check your entries and local storage, then retry."
            } finally {
                _saving.value = false
            }
        }
    }
}
