package de.martin.trainingsplan.domain.gtg

import de.martin.trainingsplan.domain.model.GtgSet
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * /PF5320/ Mindestabstand und Abhak-/Rückgängig-Regeln der verteilten Sätze.
 * Abstände werden auf Instant-Basis gerechnet (/PF5920/: 15 Min bleiben 15 echte Minuten).
 * Ein Satz < /LE330/ nach dem letzten Satz derselben Übung zählt, wird aber mit `below_min_gap = 1`
 * markiert und mit Hinweis quittiert (keine Bevormundung). Erfüllt /LF250/, /LF260/, /LE330/.
 */
object MinGapPolicy {

    /** Letzter Satz der Übung vor `now` (über Tagesgrenzen hinweg). */
    fun lastSetAt(sets: List<GtgSet>, exerciseId: String, now: Instant): Instant? =
        sets.filter { it.exerciseId == exerciseId && !it.performedAt.isAfter(now) }.maxOfOrNull { it.performedAt }

    fun isBelowMinGap(lastSetAt: Instant?, now: Instant, minGapMin: Int): Boolean =
        lastSetAt != null && Duration.between(lastSetAt, now) < Duration.ofMinutes(minGapMin.toLong())

    /** Zeitpunkt, ab dem der Mindestabstand erreicht ist (null = sofort bereit). */
    fun readyAt(lastSetAt: Instant?, minGapMin: Int): Instant? = lastSetAt?.plus(Duration.ofMinutes(minGapMin.toLong()))

    /** Restzeit bis „bereit" (Duration.ZERO = bereit). */
    fun remaining(lastSetAt: Instant?, now: Instant, minGapMin: Int): Duration {
        val ready = readyAt(lastSetAt, minGapMin) ?: return Duration.ZERO
        val d = Duration.between(now, ready)
        return if (d.isNegative) Duration.ZERO else d
    }

    /** /PF4170/ Rückgängig = Zeile löschen, nur innerhalb des Tages. */
    fun canUndo(set: GtgSet, today: LocalDate): Boolean = set.date == today
}
