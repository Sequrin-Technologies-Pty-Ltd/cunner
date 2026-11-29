package com.sequrin.cunner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CyclesTest {
    private val d = { s: String -> LocalDate.parse(s) }

    @Test fun groupsDaysIntoPeriodsAllowingOneMissedDay() {
        val days = listOf("2026-09-01", "2026-09-02", "2026-09-04", "2026-09-05",   // one period, a gap of one day inside
            "2026-09-29", "2026-09-30", "2026-10-01", "2026-10-02", "2026-10-03",
            "2026-10-27", "2026-10-28", "2026-10-29", "2026-10-30").map(d)
        val c = Cycles.from(days, d("2026-11-10"))
        assertEquals(3, c.periods.size)
        assertEquals(Period(d("2026-09-01"), d("2026-09-05")), c.periods[0])
        assertEquals(listOf(28, 28), c.cycleLengths)
        assertEquals(28, c.averageCycle)
        assertEquals(4, c.averagePeriod)   // (5 + 5 + 4) / 3
        assertEquals(15, c.cycleDay)
        assertEquals(d("2026-11-24"), c.nextPeriod)
        assertEquals(14, c.daysToNextPeriod)
        assertEquals(d("2026-11-05")..d("2026-11-11"), c.fertileWindow)
    }

    @Test fun defaultsBeforeAnyData() {
        val c = Cycles.from(emptyList(), d("2026-11-10"))
        assertNull(c.cycleDay); assertNull(c.nextPeriod); assertNull(c.fertileWindow)
        assertEquals(28, c.averageCycle); assertEquals(5, c.averagePeriod)
    }

    @Test fun aLatePeriodStaysDueRatherThanJumpingACycle() {
        val c = Cycles.from(listOf("2026-10-01", "2026-10-02").map(d), d("2026-11-02"))
        assertEquals(d("2026-10-29"), c.nextPeriod)   // four days late: still shown as due
        assertEquals(-4, c.daysToNextPeriod)
        val later = Cycles.from(listOf("2026-10-01", "2026-10-02").map(d), d("2026-11-10"))
        assertEquals(d("2026-11-26"), later.nextPeriod)   // more than a week late: the next predicted cycle
    }

    @Test fun oddCycleLengthsAreIgnoredAndOnlySixCyclesCount() {
        val starts = listOf("2025-10-01", "2025-10-20", "2025-11-18", "2025-12-16", "2026-01-13", "2026-02-10", "2026-03-10", "2026-05-20", "2026-06-17")
        val c = Cycles.from(starts.map(d), d("2026-07-01"))
        // 19 (kept), 29, 28, 28, 28, 28, 71 (dropped), 28: the last six valid are 29,28,28,28,28,28
        assertEquals(listOf(29, 28, 28, 28, 28, 28), c.cycleLengths)
    }

    @Test fun predictedDaysForAMonth() {
        val c = Cycles.from(listOf("2026-10-01", "2026-10-02", "2026-10-03", "2026-10-29", "2026-10-30", "2026-10-31").map(d), d("2026-11-10"))
        val days = c.predictedPeriodDays(d("2026-11-01"), d("2026-11-30"))
        assertEquals(setOf(d("2026-11-26"), d("2026-11-27"), d("2026-11-28")), days)
    }
}
