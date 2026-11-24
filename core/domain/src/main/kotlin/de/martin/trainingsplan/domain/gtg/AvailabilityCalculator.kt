package de.martin.trainingsplan.domain.gtg

import de.martin.trainingsplan.domain.model.ActivityBlock
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.DayScope
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.settings.WindowMode
import de.martin.trainingsplan.domain.time.TimeInterval
import de.martin.trainingsplan.domain.time.ZonedIntervals
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Eingaben des [AvailabilityCalculator] (Tabellen /PF4250/, /PF4130/, /PF4320/). */
data class AvailabilityInput(
    val windows: List<ReminderWindow>,
    val windowMode: WindowMode,
    val quietPeriods: List<QuietPeriod>,
    val appointments: List<FixedAppointment>,
    val exceptions: List<AppointmentException>,
    val activities: List<ActivityBlock> = emptyList(),
)

/**
 * /PF5330/ Verfügbare Zeit für Datum `d` ab `now`:
 * Zeitfenster (Auswahl nach /LE942/) − Ruhezeiten (/LE944/, /LE946/, inkl. Nachtruhe vom Vortag über Mitternacht)
 * − Sperrintervalle fester Fremdtermine `[Beginn − Puffer vor, Ende + Puffer nach]` (nach Ausnahmen)
 * − Sperrintervalle flexibler Fremdeinheiten `[Beginn − Puffer vor, Beginn + Dauer + Puffer nach]`
 * (PLANNED/RUNNING/DONE; RUNNING ohne Dauer: Ende = now + typische Dauer; ohne Uhrzeit: keine Sperre),
 * zugeschnitten auf ≥ now. Erfüllt /LF270/, /LF130/, /LF522/, /LZ030/.
 */
object AvailabilityCalculator {

    fun available(d: LocalDate, now: Instant, zone: ZoneId, input: AvailabilityInput): List<TimeInterval> {
        val windows = windowsFor(d, input.windows, input.windowMode).map { ZonedIntervals.of(d, it.startMin, it.endMin, zone) }
        val quiet = quietIntervals(d, zone, input.quietPeriods)
        val blocked = appointmentBlocks(d, zone, input.appointments, input.exceptions) +
            input.activities.mapNotNull { activityBlock(it, now) }
        return ZonedIntervals.clipStart(ZonedIntervals.subtract(windows, quiet + blocked), now)
    }

    /** Ruhe- und Sperrzeiten des Tages (für „Später" und feste Uhrzeiten). */
    fun blocked(d: LocalDate, now: Instant, zone: ZoneId, input: AvailabilityInput): List<TimeInterval> =
        ZonedIntervals.normalize(
            quietIntervals(d, zone, input.quietPeriods) +
                appointmentBlocks(d, zone, input.appointments, input.exceptions) +
                input.activities.mapNotNull { activityBlock(it, now) },
        )

    /**
     * /LE942/ Fenster des Tages nach Modus: SAME → ALL; WEEKDAY_WEEKEND → WEEKDAY/WEEKEND; PER_DAY → MON…SUN.
     * Fehlen Fenster für den spezifischen Bereich, gelten die ALL-Fenster (Rückfall).
     */
    fun windowsFor(d: LocalDate, windows: List<ReminderWindow>, mode: WindowMode): List<ReminderWindow> {
        val valid = windows.filter { it.endMin > it.startMin }
        val all = valid.filter { it.dayScope == DayScope.ALL }
        val specific = when (mode) {
            WindowMode.SAME -> return all.sortedBy { it.startMin }
            WindowMode.WEEKDAY_WEEKEND -> valid.filter {
                (it.dayScope == DayScope.WEEKDAY || it.dayScope == DayScope.WEEKEND) && it.dayScope.matches(d.dayOfWeek)
            }
            WindowMode.PER_DAY -> valid.filter { it.dayScope == DayScope.of(d.dayOfWeek) }
        }
        return (specific.ifEmpty { all }).sortedBy { it.startMin }
    }

    /** Ruhezeiten, die Datum `d` berühren – inkl. solcher, die am Vortag beginnen und über Mitternacht gehen. */
    fun quietIntervals(d: LocalDate, zone: ZoneId, periods: List<QuietPeriod>): List<TimeInterval> =
        periods.flatMap { q ->
            listOf(d.minusDays(1), d).mapNotNull { start ->
                if (!q.startsOn(start.dayOfWeek)) return@mapNotNull null
                val end = if (q.crossesMidnight) q.endMin + 1440 else q.endMin
                ZonedIntervals.of(start, q.startMin, end, zone).takeIf { q.crossesMidnight || start == d }
            }
        }

    /** Sperrintervalle der festen Termine an `d` nach Ausnahmen (SUSPENDED entfällt, MOVED am Zieldatum). */
    fun appointmentBlocks(
        d: LocalDate,
        zone: ZoneId,
        appointments: List<FixedAppointment>,
        exceptions: List<AppointmentException>,
    ): List<TimeInterval> = occurrences(d, appointments, exceptions).map { (a, start, end) ->
        ZonedIntervals.of(d, start - a.bufferBeforeMin, end + a.bufferAfterMin, zone)
    }

    /** Stattfindende Termine an `d`: (Termin, Beginn, Ende) in Minuten. */
    fun occurrences(
        d: LocalDate,
        appointments: List<FixedAppointment>,
        exceptions: List<AppointmentException>,
    ): List<Triple<FixedAppointment, Int, Int>> {
        val regular = appointments.filter { a ->
            a.occursOn(d.dayOfWeek) && exceptions.none { it.appointmentId == a.id && it.date == d }
        }.map { Triple(it, it.startMin, it.endMin) }
        val moved = exceptions.filter { it.kind == AppointmentExceptionKind.MOVED && it.newDate == d }.mapNotNull { e ->
            val a = appointments.firstOrNull { it.id == e.appointmentId && it.active } ?: return@mapNotNull null
            Triple(a, e.newStartMin ?: a.startMin, e.newEndMin ?: a.endMin)
        }
        return (regular + moved).sortedBy { it.second }
    }

    fun activityBlock(a: ActivityBlock, now: Instant): TimeInterval? {
        if (a.status == ActivityStatus.NOT_HAPPENED) return null
        val start = a.startAt ?: return null
        val end = when {
            a.durationMin != null -> start.plus(Duration.ofMinutes(a.durationMin.toLong()))
            a.status == ActivityStatus.RUNNING -> maxOf(now, start).plus(Duration.ofMinutes(a.typicalDurationMin.toLong()))
            else -> start.plus(Duration.ofMinutes(a.typicalDurationMin.toLong()))
        }
        return TimeInterval(
            start.minus(Duration.ofMinutes(a.bufferBeforeMin.toLong())),
            end.plus(Duration.ofMinutes(a.bufferAfterMin.toLong())),
        )
    }
}
