package com.datazone.tooth.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

enum class Stage(val label: String) {
    PLANNED("Planned"), SCHEDULED("Scheduled"), HOLD("On hold"), ONGOING("Ongoing"), COMPLETED("Completed"), CANCELLED("Cancelled");

    fun accepts(next: Stage) = when (this) {
        PLANNED -> next != PLANNED
        SCHEDULED -> next in setOf(ONGOING, HOLD, COMPLETED, CANCELLED)
        HOLD -> next in setOf(SCHEDULED, ONGOING, CANCELLED)
        ONGOING -> next in setOf(HOLD, COMPLETED, CANCELLED)
        else -> false
    }
}

enum class CalendarMode(val label: String) {
    DAY("Day"), WEEK("Week"), MONTH("Month");

    fun range(day: LocalDate): ClosedRange<LocalDate> = when (this) {
        DAY -> day..day
        WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it..it.plusDays(6) }
        MONTH -> day.withDayOfMonth(1)..day.withDayOfMonth(day.lengthOfMonth())
    }

    fun shift(day: LocalDate, delta: Long) = when (this) {
        DAY -> day.plusDays(delta)
        WEEK -> day.plusWeeks(delta)
        MONTH -> day.plusMonths(delta)
    }
}

fun reminderAt(visit: LocalDateTime, now: LocalDateTime): LocalDateTime? {
    if (visit <= now) return null
    // Late bookings get one immediate reminder.
    return maxOf(visit.minusMinutes(30), now)
}
