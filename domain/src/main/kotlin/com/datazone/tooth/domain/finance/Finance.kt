package com.datazone.tooth.domain.finance

import java.math.BigDecimal
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

const val MAX_AMOUNT = 999_999_999_999_999L

enum class Tender(val digits: Int) {
    USD(2), LBP(0);

    fun parse(text: String): Long {
        val value = text.trim()
        require(value.matches(Regex("[0-9]{1,15}(\\.[0-9]{1,2})?"))) { "Enter a positive amount without separators." }
        require(value.substringAfter('.', "").length <= digits) { "Use whole Lebanese pounds." }
        val minor = BigDecimal(value).movePointRight(digits)
        require(minor.signum() > 0 && minor <= BigDecimal.valueOf(MAX_AMOUNT)) { "Check the amount and its size." }
        return minor.longValueExact()
    }

    fun decimal(amount: Long): String = BigDecimal.valueOf(amount, digits).toPlainString()

    // Reuse formatters on dashboard redraws and PDF rows. NumberFormat is mutable.
    private val numbers = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }
    }

    private fun display(amount: BigDecimal): String =
        (if (this == USD) "$" else "LBP ") + numbers.get()!!.format(amount)

    fun format(amount: Long): String = display(BigDecimal.valueOf(amount, digits))

    // Two representable monthly results can have a difference wider than Long.
    fun formatChange(current: Long, previous: Long): String =
        display(BigDecimal.valueOf(current, digits).subtract(BigDecimal.valueOf(previous, digits)))
}

enum class EntryKind(val label: String) { INCOME("Income"), EXPENSE("Expense"), CHARGE("Invoice") }
// A clinic supplies LBP per USD for one payment. Round only once, at the ledger boundary.
fun Tender.other() = if (this == Tender.USD) Tender.LBP else Tender.USD

fun Tender.convertFromOther(original: Long, lbpPerUsd: String): Long {
    require(original in 1..MAX_AMOUNT && lbpPerUsd.matches(Regex("[0-9]{1,12}([.][0-9]{1,6})?"))) {
        "Enter LBP per USD with up to six decimal places."
    }
    val rate = BigDecimal(lbpPerUsd)
    require(rate.signum() > 0) { "Exchange rate must be positive." }
    val value = BigDecimal.valueOf(original, other().digits)
    val converted = if (this == Tender.USD) value.divide(rate, digits, java.math.RoundingMode.HALF_UP)
        else value.multiply(rate).setScale(digits, java.math.RoundingMode.HALF_UP)
    return parse(converted.toPlainString())
}

enum class Method(val label: String) { CASH("Cash"), CARD("Card"), TRANSFER("Bank transfer"), MOBILE("Mobile wallet"), OTHER("Other") }
enum class Cadence(val label: String) {
    ONCE("Once"), WEEKLY("Weekly"), MONTHLY("Monthly"), YEARLY("Yearly");

    fun due(start: LocalDate, index: Long): LocalDate = when (this) {
        ONCE -> start
        WEEKLY -> start.plusWeeks(index)
        MONTHLY -> start.plusMonths(index)
        YEARLY -> start.plusYears(index)
    }
}

val services = listOf("Dental consultation", "Dental cleaning", "Filling", "Root canal treatment",
    "Orthodontics", "Dental implant", "Tooth extraction", "Cosmetic dentistry", "Other services")
val expenses = listOf("Dental equipment", "Medical supplies", "Medication", "Laboratory costs",
    "Employee salaries", "Electricity", "Internet", "Rent", "Maintenance", "Transportation", "Other expenses")

enum class Period(val label: String) {
    DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), CUSTOM("Custom");

    fun range(anchor: LocalDate): DateRange = when (this) {
        DAY, CUSTOM -> DateRange(anchor, anchor)
        WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { DateRange(it, it.plusDays(6)) }
        MONTH -> DateRange(anchor.withDayOfMonth(1), anchor.withDayOfMonth(anchor.lengthOfMonth()))
        YEAR -> DateRange(anchor.withDayOfYear(1), anchor.withDayOfYear(anchor.lengthOfYear()))
    }
}

data class DateRange(val start: LocalDate, val end: LocalDate) {
    init {
        require(!start.isAfter(end) && start.year in 1..9999 && end.year in 1..9999) { "Check the date range." }
    }
    val days: Long get() = ChronoUnit.DAYS.between(start, end) + 1
}

data class Totals(val income: Long = 0, val expense: Long = 0) {
    val net: Long get() = Math.subtractExact(income, expense)
    fun add(other: Totals) = Totals(Math.addExact(income, other.income), Math.addExact(expense, other.expense))
}

data class Subtotal(val date: String, val category: String, val income: Long, val expense: Long)
data class Interval(val range: DateRange, val totals: Totals)
data class Report(val range: DateRange, val totals: Totals, val trend: List<Interval>, val distribution: Map<String, Long>,
    val revenue: Map<String, Long> = emptyMap())

fun totalsWithin(range: DateRange, records: List<Subtotal>): Totals {
    val start = range.start.toString()
    val end = range.end.toString()
    return records.fold(Totals()) { totals, item ->
        if (item.date >= start && item.date <= end) totals.add(Totals(item.income, item.expense)) else totals
    }
}

fun report(range: DateRange, records: List<Subtotal>): Report {
    val width = when {
        range.days <= 10 -> 1L
        range.days <= 31 -> 7L
        else -> (range.days + 11L) / 12L
    }
    val slots = MutableList(((range.days + width - 1) / width).toInt()) { Totals() }
    val revenue = mutableMapOf<String, Long>()
    val costs = mutableMapOf<String, Long>()
    records.forEach { item ->
        val day = LocalDate.parse(item.date)
        if (day !in range.start..range.end) return@forEach
        val slot = (ChronoUnit.DAYS.between(range.start, day) / width).toInt()
        slots[slot] = slots[slot].add(Totals(item.income, item.expense))
        if (item.income > 0) revenue[item.category] = Math.addExact(revenue[item.category] ?: 0L, item.income)
        if (item.expense > 0) costs[item.category] = Math.addExact(costs[item.category] ?: 0L, item.expense)
    }
    val trend = slots.mapIndexed { i, totals ->
        val day = range.start.plusDays(i * width)
        Interval(DateRange(day, minOf(range.end, day.plusDays(width - 1))), totals)
    }
    return Report(range, slots.fold(Totals(), Totals::add), trend, costs.toList().sortedByDescending { it.second }.toMap(),
        revenue.toList().sortedByDescending { it.second }.toMap())
}

enum class VisitStatus(val label: String) {
    BOOKED("Booked"), ATTENDED("Attended"), CANCELLED("Cancelled"), MISSED("Missed")
}
