package de.martin.trainingsplan.platform.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.android.EntryPointAccessors
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.usecase.BackupReminderPolicy
import de.martin.trainingsplan.platform.di.PlatformEntryPoint
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * M6 Tägliche Wartung (WorkManager, periodisch 24 h, keine Netzwerk-Bedingung):
 * (1) `reminder_log` älter als 90 Tage löschen (/PF4370/), (2) Sicherheitsnetz: Tageswechsel nachholen und
 * Pipeline (Reconciler → Cache → Warnungen → Alarme) ausführen (/PF5910/, /PF3050/), (3) Backup-Erinnerung
 * (/LE920/, /PF6460/). Abhängigkeiten über [PlatformEntryPoint] (kein hilt-work nötig).
 */
class DailyMaintenanceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, PlatformEntryPoint::class.java)
        val now = ep.clock().now()
        runCatching { ep.dataTransfer().cleanupReminderLog(now.minus(LOG_RETENTION)) }
        runCatching { ep.dayRollover().invoke(emitEvent = false) }
        runCatching { ep.planCoordinator().run() }
        runCatching { backupReminder(ep, now) }
        return Result.success()
    }

    private suspend fun backupReminder(ep: PlatformEntryPoint, now: Instant) {
        val settingsRepo = ep.settings()
        val s = settingsRepo.current()
        val lastExport = s[SettingsCatalog.backupLastExportAt]?.let(Instant::ofEpochMilli)
        val lastReminder = s[SettingsCatalog.backupLastReminderAt]?.let(Instant::ofEpochMilli)
        when (val r = BackupReminderPolicy.check(s[SettingsCatalog.backupReminder], lastExport, lastReminder, now)) {
            BackupReminderPolicy.Result.NotDue -> Unit
            BackupReminderPolicy.Result.StartCounting -> settingsRepo.set(SettingsCatalog.backupLastReminderAt, now.toEpochMilli())
            is BackupReminderPolicy.Result.Due -> {
                ep.backupNotifier().post(r.daysSinceExport)
                settingsRepo.set(SettingsCatalog.backupLastReminderAt, now.toEpochMilli())
            }
        }
    }

    companion object {
        const val UNIQUE_NAME = "daily-maintenance"
        val LOG_RETENTION: Duration = Duration.ofDays(90)

        /** Idempotent: vorhandene Planung bleibt bestehen (KEEP). */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DailyMaintenanceWorker>(1, TimeUnit.DAYS, 2, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
