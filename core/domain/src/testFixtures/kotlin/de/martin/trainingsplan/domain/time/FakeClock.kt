package de.martin.trainingsplan.domain.time

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * /PF8030/ Testuhr: setNow, advanceBy, setZone, simuliertes elapsedRealtime inkl. Neustart
 * (Reset + Boot-Zähler +1).
 */
class FakeClock(
    private var now: Instant = Instant.parse("2026-11-16T08:00:00Z"),
    private var zone: ZoneId = ZoneId.of("Europe/Berlin"),
) : AppClock {
    private var elapsed: Long = 0L
    var bootCount: Int = 1
        private set

    override fun now(): Instant = now
    override fun zone(): ZoneId = zone
    override fun elapsedRealtime(): Long = elapsed

    fun setNow(instant: Instant) {
        now = instant
    }

    /** Setzt „jetzt" auf das lokale Datum/Uhrzeit in der aktuellen Zone. */
    fun setLocal(date: LocalDate, time: LocalTime = LocalTime.of(8, 0)) {
        now = ZonedDateTime.of(date, time, zone).toInstant()
    }

    fun advanceBy(duration: Duration) {
        now = now.plus(duration)
        elapsed += duration.toMillis()
    }

    fun setZone(zoneId: ZoneId) {
        zone = zoneId
    }

    fun reboot() {
        elapsed = 0L
        bootCount += 1
    }
}
