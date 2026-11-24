package de.martin.trainingsplan.platform.diag

import android.content.Context
import de.martin.trainingsplan.domain.diag.ErrorLog
import de.martin.trainingsplan.platform.SystemAppClock
import java.io.File

/**
 * /PF3070/ Zugriff auf das lokale Fehlerprotokoll ohne DI (der Absturz-Handler wird vor Hilt installiert).
 * Unerwartete Ausnahmen werden synchron nach `files/logs/crash.txt` geschrieben und danach an den vorherigen
 * Handler weitergereicht (der Absturz wird nicht verschluckt). Kein Versand.
 */
object CrashReporter {
    @Volatile private var instance: ErrorLog? = null

    fun errorLog(context: Context): ErrorLog = instance ?: synchronized(this) {
        instance ?: ErrorLog(File(context.applicationContext.filesDir, ErrorLog.DIR_NAME), SystemAppClock()).also { instance = it }
    }

    /** Idempotent: installiert den Handler genau einmal. */
    fun install(context: Context) {
        val log = errorLog(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(log, previous))
    }

    /** Nicht tödlichen Fehler protokollieren (z. B. fehlgeschlagener Pipeline-Schritt). Wirft nie. */
    fun report(context: Context, error: Throwable, where: String) {
        runCatching { errorLog(context).log(ErrorLog.KIND_ERROR, error, where, Thread.currentThread().name) }
    }

    private class Handler(private val log: ErrorLog, private val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            runCatching { log.log(ErrorLog.KIND_CRASH, e, null, t.name) }
            previous?.uncaughtException(t, e)
        }
    }
}
