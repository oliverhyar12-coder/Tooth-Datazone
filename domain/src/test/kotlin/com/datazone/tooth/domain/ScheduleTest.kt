package com.datazone.tooth.domain

import com.datazone.tooth.domain.finance.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    @Test fun leapFebruaryAndMondayBoundaries() {
        val date = LocalDate.of(2024, 2, 29)
        assertEquals(LocalDate.of(2024, 2, 1)..date, CalendarMode.MONTH.range(date))
        assertEquals(LocalDate.of(2024, 2, 26)..LocalDate.of(2024, 3, 3), CalendarMode.WEEK.range(date))
        assertEquals(date, CalendarMode.MONTH.shift(LocalDate.of(2024, 1, 31), 1))
        assertEquals(date..date, CalendarMode.DAY.range(date))
    }

    @Test fun remindersNeverUsePastAppointments() {
        val now = LocalDate.of(2025, 7, 3).atTime(8, 0)
        assertEquals(now.plusMinutes(30), reminderAt(now.plusHours(1), now))
        assertEquals(now, reminderAt(now.plusMinutes(5), now))
        assertNull(reminderAt(now, now))
        assertNull(reminderAt(now.minusHours(1), now))
    }

    @Test fun cashCalculationsUseMinorUnitsAndDateBoundaries() {
        val day = LocalDate.of(2025, 12, 31)
        val sales = listOf(
            Subtotal(day.toString(), "Filling", Tender.USD.parse("0.10"), 0),
            Subtotal(day.toString(), "Filling", Tender.USD.parse("0.20"), 0),
            Subtotal(day.toString(), "Rent", 0, Tender.USD.parse("1")),
            Subtotal(day.plusDays(1).toString(), "Filling", 800, 0),
        )
        assertEquals(-70L, report(Period.MONTH.range(day), sales).totals.net)
        assertEquals(Totals(30, 100), report(Period.DAY.range(day), sales).totals)
        assertEquals(730L, report(DateRange(day, day.plusDays(1)), sales).totals.net)
    }
}
