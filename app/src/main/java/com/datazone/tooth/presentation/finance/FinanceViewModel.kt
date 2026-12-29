package com.datazone.tooth.presentation.finance

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.patients.Load
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Person(val id: Long, val name: String)
sealed interface Sheet {
    data class Editor(
        val kind: EntryKind, val patient: Person? = null, val invoice: LedgerRow? = null,
        val editing: LedgerRow? = null, val completed: Procedure? = null,
    ) : Sheet
    data class Review(val row: LedgerRow) : Sheet
    data class Archive(val row: LedgerRow) : Sheet
    data class Book(val date: LocalDate, val person: Person? = null, val previous: Booking? = null) : Sheet
    data class Stop(val item: com.datazone.tooth.data.database.Entry) : Sheet
    data class Repeat(val rule: Recurring) : Sheet
    data class Receipt(val imageId: Long) : Sheet
    data object Category : Sheet
}

data class OverviewFigures(
    val current: Totals, val previous: Totals, val today: Totals,
    val report: Report, val outstanding: Long,
)

val LocalFinance = staticCompositionLocalOf<FinanceViewModel> { error("Missing clinic session") }

class FinanceViewModel(val repo: FinanceRepository, val patients: PatientRepository) : ViewModel() {
    private val _sheet = MutableStateFlow<Sheet?>(null)
    val sheet = _sheet.asStateFlow()
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
    // Share one lifecycle-bound tick for visits, birthdays, reports, and reminder scheduling.
    // Date-only screens do not need to recompose at every minute boundary.
    private val clock = flow {
        while (true) {
            val now = LocalDateTime.now()
            emit(now.truncatedTo(ChronoUnit.MINUTES))
            delay(60_000L - now.second * 1000L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES))
    val today = clock.map { it.toLocalDate() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), LocalDate.now())
    val counts = repo.counts(clock)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun upcoming(limit: Int) = clock.flatMapLatest { now -> repo.upcoming(now, limit) }.distinctUntilChanged()

    fun figures(currency: Tender, today: LocalDate, range: DateRange): Flow<OverviewFigures> {
        val current = Period.MONTH.range(today)
        val previous = Period.MONTH.range(today.minusMonths(1))
        val span = DateRange(minOf(previous.start, range.start), maxOf(current.end, range.end))
        return combine(repo.totals(currency, span), repo.outstanding(currency)) { sums, outstanding ->
            OverviewFigures(
                totalsWithin(current, sums), totalsWithin(previous, sums),
                totalsWithin(Period.DAY.range(today), sums), report(range, sums), outstanding,
            )
        }.flowOn(Dispatchers.Default)
    }

    fun show(next: Sheet?) {
        if (!saving) {
            error = null
            _sheet.value = next
        }
    }

    fun save(message: String, work: suspend () -> Unit) {
        if (saving) return
        saving = true
        error = null
        viewModelScope.launch {
            try {
                work()
                _sheet.value = null
                notice = message
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                val explanation = when (failure) {
                    is DateTimeParseException -> "Enter a valid date (YYYY-MM-DD) or time (HH:mm)."
                    is IllegalArgumentException -> if (failure.javaClass == IllegalArgumentException::class.java)
                        failure.message else null
                    else -> null
                } ?: "Couldn’t complete this operation. Check storage and try again."
                if (_sheet.value != null) error = explanation else notice = explanation
            } finally {
                saving = false
            }
        }
    }
}

// A new key disposes the previous collector and its value together, including during a patient switch.
@Composable
fun <T> Live(vararg keys: Any?, read: () -> Flow<T>, content: @Composable (T) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    key(keys.toList(), attempt) {
        val flow = remember {
            flow<Load<T>> { read().collect { emit(Load.Ready(it)) } }.catch { emit(Load.Failed) }
        }
        val result by flow.collectAsStateWithLifecycle(Load.Reading)
        when (val data = result) {
            Load.Reading -> LoadingSkeleton()
            Load.Failed -> ReadError { attempt++ }
            is Load.Ready -> content(data.value)
        }
    }
}
