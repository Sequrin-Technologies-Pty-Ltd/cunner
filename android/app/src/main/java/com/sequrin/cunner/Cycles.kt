package com.sequrin.cunner

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One period: the first and last day logged as bleeding, with no gap of more than one day inside it. */
data class Period(val start: LocalDate, val end: LocalDate) {
    val length: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1
}

/** What the tracker knows from the logged days: past periods, typical lengths, and the next predictions.
 *  Pure arithmetic over dates; nothing here touches storage. */
data class Cycles(val periods: List<Period>, val today: LocalDate) {
    /** Cycle lengths between consecutive period starts, oldest first, over the last six cycles at most. */
    val cycleLengths: List<Int> = periods.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.start, b.start).toInt() }
        .filter { it in 15..60 }.takeLast(6)

    val averageCycle: Int = if (cycleLengths.isEmpty()) DEFAULT_CYCLE else cycleLengths.average().toInt()
    val averagePeriod: Int = periods.takeLast(6).map { it.length }.let { if (it.isEmpty()) DEFAULT_PERIOD else it.average().toInt().coerceAtLeast(1) }

    val lastPeriod: Period? = periods.lastOrNull()

    /** Day of the current cycle, counting the first day of the last period as day 1; null before any period. */
    val cycleDay: Int? = lastPeriod?.let { ChronoUnit.DAYS.between(it.start, today).toInt() + 1 }

    /** The predicted first day of the next period: the last start plus the average cycle, moved forward by whole
     *  cycles if that date has already passed (a late period is shown as "due", not projected into the past). */
    val nextPeriod: LocalDate? = lastPeriod?.let { last ->
        var d = last.start.plusDays(averageCycle.toLong())
        while (d.isBefore(today.minusDays(7))) d = d.plusDays(averageCycle.toLong())
        d
    }

    val daysToNextPeriod: Int? = nextPeriod?.let { ChronoUnit.DAYS.between(today, it).toInt() }

    /** The estimated fertile window around the next cycle's ovulation (fourteen days before the predicted period,
     *  five days before that to one day after). An estimate from averages, shown with that caveat. */
    val fertileWindow: ClosedRange<LocalDate>? = nextPeriod?.let { val ov = it.minusDays(14); ov.minusDays(5)..ov.plusDays(1) }

    /** Predicted period days for a month view: the next three predicted periods, each of the average length. */
    fun predictedPeriodDays(from: LocalDate, to: LocalDate): Set<LocalDate> {
        val next = nextPeriod ?: return emptySet()
        val out = mutableSetOf<LocalDate>()
        var start = next
        repeat(3) {
            for (i in 0 until averagePeriod) {
                val d = start.plusDays(i.toLong())
                if (!d.isBefore(from) && !d.isAfter(to)) out += d
            }
            start = start.plusDays(averageCycle.toLong())
        }
        return out
    }

    companion object {
        const val DEFAULT_CYCLE = 28
        const val DEFAULT_PERIOD = 5

        /** Groups logged period days into periods: consecutive days, allowing a single missed day inside one. */
        fun from(periodDays: Collection<LocalDate>, today: LocalDate): Cycles {
            val days = periodDays.filter { !it.isAfter(today) }.sorted()
            val periods = mutableListOf<Period>()
            var start: LocalDate? = null
            var prev: LocalDate? = null
            for (d in days) {
                if (start == null) { start = d; prev = d; continue }
                if (ChronoUnit.DAYS.between(prev!!, d) <= 2) { prev = d; continue }
                periods += Period(start, prev)
                start = d; prev = d
            }
            if (start != null) periods += Period(start, prev!!)
            return Cycles(periods, today)
        }
    }
}
