package de.martin.trainingsplan.domain.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * /PF2080/ Einziger Zugriff auf „jetzt". Direkte Aufrufe von System.currentTimeMillis(),
 * LocalDate.now() usw. sind außerhalb der Systemimplementierung verboten.
 * In Tests: FakeClock (testFixtures). Erfüllt /LQ160/, /LQ010/.
 */
interface AppClock {
    fun now(): Instant
    fun zone(): ZoneId
    fun today(): LocalDate = LocalDate.ofInstant(now(), zone())
    fun nowZoned(): ZonedDateTime = ZonedDateTime.ofInstant(now(), zone())

    /** Monotone Zeit in ms seit Boot (Android: SystemClock.elapsedRealtime). */
    fun elapsedRealtime(): Long
}
