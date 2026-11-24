package de.martin.trainingsplan.domain.time

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * /PF5010/ Wochenrechnung mit einstellbarem Wochenbeginn (/LE080/) und Programmstart (/LE090/).
 */
class WeekCalc(val firstDayOfWeek: DayOfWeek) {

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    fun weekDays(weekStart: LocalDate): List<LocalDate> = (0L..6L).map { weekStart.plusDays(it) }

    /** Angezeigte Wochennummer: Montag → ISO-KW, sonst WeekFields(firstDayOfWeek, 4). */
    fun displayWeekNumber(d: LocalDate): Int =
        if (firstDayOfWeek == DayOfWeek.MONDAY) d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        else d.get(WeekFields.of(firstDayOfWeek, 4).weekOfWeekBasedYear())

    /** Programmwoche (1-basiert); vor Programmstart ≤ 0. */
    fun programWeek(d: LocalDate, programStart: LocalDate): Int =
        (ChronoUnit.DAYS.between(weekStart(programStart), weekStart(d)) / 7).toInt() + 1

    /** Wochenanfänge von weekStart(from) bis einschließlich weekStart(until). */
    fun weeksBetween(from: LocalDate, until: LocalDate): List<LocalDate> {
        val start = weekStart(from)
        val end = weekStart(until)
        if (end.isBefore(start)) return emptyList()
        return generateSequence(start) { it.plusWeeks(1) }.takeWhile { !it.isAfter(end) }.toList()
    }
}
