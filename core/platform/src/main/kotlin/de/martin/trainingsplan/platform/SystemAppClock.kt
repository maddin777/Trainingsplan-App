package de.martin.trainingsplan.platform

import android.os.SystemClock
import de.martin.trainingsplan.domain.time.AppClock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** /PF2080/ Einzige Stelle, an der die Systemuhr gelesen wird. */
@Singleton
class SystemAppClock @Inject constructor() : AppClock {
    override fun now(): Instant = Instant.now()
    override fun zone(): ZoneId = ZoneId.systemDefault()
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}
