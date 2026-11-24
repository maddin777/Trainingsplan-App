package de.martin.trainingsplan.domain.time

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Halboffenes Zeitintervall [start, end) auf Instant-Basis (/PF5920/: Dauern und Abstände echte Zeit).
 */
data class TimeInterval(val start: Instant, val end: Instant) {
    val isEmpty: Boolean get() = !end.isAfter(start)
    val duration: Duration get() = if (isEmpty) Duration.ZERO else Duration.between(start, end)

    operator fun contains(t: Instant): Boolean = !t.isBefore(start) && t.isBefore(end)

    override fun toString(): String = "[$start, $end)"
}

/**
 * /PF5920/ Lokale Uhrzeiten werden je Datum über `ZonedDateTime.of(date, time, zone)` aufgelöst:
 * nicht existierende Uhrzeit (Frühjahr) → um die Lückenlänge nach vorn, doppelte (Herbst) → frühere Abweichung.
 * /PF4020/ Uhrzeit ohne Datum = Minuten seit Mitternacht (0–1439); 1440 = Mitternacht des Folgetags.
 */
object ZonedIntervals {

    fun at(date: LocalDate, minuteOfDay: Int, zone: ZoneId): Instant {
        val d = date.plusDays((minuteOfDay / 1440).toLong())
        val m = minuteOfDay % 1440
        return ZonedDateTime.of(d, LocalTime.of(m / 60, m % 60), zone).toInstant()
    }

    fun of(date: LocalDate, startMin: Int, endMin: Int, zone: ZoneId): TimeInterval =
        TimeInterval(at(date, startMin, zone), at(date, endMin, zone))

    /** Ganzer lokaler Tag [00:00, 24:00). */
    fun day(date: LocalDate, zone: ZoneId): TimeInterval =
        TimeInterval(date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant())

    /** Sortiert, verschmilzt überlappende/angrenzende Intervalle, entfernt leere. */
    fun normalize(list: List<TimeInterval>): List<TimeInterval> {
        val sorted = list.filter { !it.isEmpty }.sortedBy { it.start }
        val out = mutableListOf<TimeInterval>()
        for (iv in sorted) {
            val last = out.lastOrNull()
            if (last != null && !iv.start.isAfter(last.end)) {
                if (iv.end.isAfter(last.end)) out[out.size - 1] = last.copy(end = iv.end)
            } else {
                out += iv
            }
        }
        return out
    }

    /** Intervall-Differenz `base − cut` (sortiert, disjunkt). */
    fun subtract(base: List<TimeInterval>, cut: List<TimeInterval>): List<TimeInterval> {
        var result = normalize(base)
        for (c in normalize(cut)) {
            result = result.flatMap { b ->
                if (!c.start.isBefore(b.end) || !c.end.isAfter(b.start)) {
                    listOf(b)
                } else {
                    listOfNotNull(
                        TimeInterval(b.start, c.start).takeIf { !it.isEmpty },
                        TimeInterval(c.end, b.end).takeIf { !it.isEmpty },
                    )
                }
            }
        }
        return result
    }

    /** Schneidet alles vor `from` ab. */
    fun clipStart(list: List<TimeInterval>, from: Instant): List<TimeInterval> =
        list.mapNotNull { iv ->
            when {
                !iv.end.isAfter(from) -> null
                iv.start.isBefore(from) -> TimeInterval(from, iv.end)
                else -> iv
            }
        }

    fun total(list: List<TimeInterval>): Duration = list.fold(Duration.ZERO) { acc, iv -> acc.plus(iv.duration) }

    /** Punkt bei `offset` auf der verketteten Zeitachse (Ende des letzten Intervalls, falls zu lang). */
    fun pointAt(list: List<TimeInterval>, offset: Duration): Instant? {
        var rest = offset
        for (iv in list) {
            if (rest <= iv.duration) return iv.start.plus(rest)
            rest = rest.minus(iv.duration)
        }
        return list.lastOrNull()?.end
    }

    /** Erster verfügbarer Zeitpunkt ≥ t (null = keiner). Intervallende zählt nicht als verfügbar. */
    fun firstAvailableAtOrAfter(list: List<TimeInterval>, t: Instant): Instant? {
        for (iv in list) {
            if (t in iv) return t
            if (!iv.start.isBefore(t)) return iv.start
        }
        return null
    }

    fun isAvailable(list: List<TimeInterval>, t: Instant): Boolean = list.any { t in it }
}
