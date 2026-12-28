package com.datazone.tooth.domain.finance

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class MoneyTest {
    @Test fun conversionsRoundOnceAndRejectZeroRates() {
        assertEquals(100L, Tender.USD.convertFromOther(89500, "89500"))
        assertEquals(895L, Tender.LBP.convertFromOther(1, "89500"))
        assertEquals(1L, Tender.LBP.convertFromOther(1, "50"))
        assertTrue(runCatching { Tender.LBP.convertFromOther(100, "0") }.isFailure)
    }

    @Test fun strictMinorUnits() {
        assertEquals(30L, Tender.USD.parse("0.1") + Tender.USD.parse("0.20"))
        assertEquals("10.50", Tender.USD.decimal(1050))
        assertEquals(123456789012L, Tender.LBP.parse("123456789012"))
        listOf("0", "1e3", "-123", "0.001", "10.001", "1,000", "9999999999999999").forEach {
            assertThrows(IllegalArgumentException::class.java) { Tender.USD.parse(it) }
        }
        assertThrows(IllegalArgumentException::class.java) { Tender.LBP.parse("23.01") }
        assertThrows(ArithmeticException::class.java) { Totals(Long.MAX_VALUE).add(Totals(1)) }
    }

    @Test fun comparingLargeProfitsWithLargeLossesKeepsEveryDigit() {
        assertEquals("$184,467,440,737,095,516.14", Tender.USD.formatChange(Long.MAX_VALUE, -Long.MAX_VALUE))
        assertEquals("LBP -18,446,744,073,709,551,614", Tender.LBP.formatChange(-Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals("$0.01", Tender.USD.formatChange(121, 120))
    }

    @Test fun inclusiveReportingAndProfit() {
        val day = LocalDate.of(2024, 2, 29)
        val dates = Period.MONTH.range(day)
        assertEquals(29L, dates.days)
        assertEquals(366L, Period.YEAR.range(day).days)
        assertEquals(7L, Period.WEEK.range(day).days)
        val rows = listOf(Subtotal("2024-02-01", "A", 504, 200),
            Subtotal("2024-02-29", "A", 0, 106), Subtotal("2024-03-01", "B", 5, 500))
        val result = report(dates, rows)
        assertEquals(result.totals, totalsWithin(dates, rows))
        assertEquals(Totals(0, 106), totalsWithin(Period.DAY.range(day), rows))
        assertEquals(198L, result.totals.net)
        assertEquals(mapOf("A" to 306L), result.distribution)
        assertEquals(day, result.trend.last().range.end)
    }
}
