package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.repo.DataTransferRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.BackupReminder
import de.martin.trainingsplan.domain.settings.ExportFormat
import de.martin.trainingsplan.domain.settings.ExportScope
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.transfer.ImportPreview
import de.martin.trainingsplan.domain.transfer.ImportReport
import de.martin.trainingsplan.domain.transfer.TransferFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Erzeugte Exportdatei (Inhalt + Dateiname nach /PF4510/ bzw. /PF4540/). */
data class ExportFile(val fileName: String, val mimeType: String, val content: String)

/**
 * /PF6360/ Daten: Export JSON/CSV (/LE910/, /LE915/), Import mit Vorschau und Bestätigung, „Alle Daten löschen".
 * Merkt den Exportzeitpunkt in `backup.lastExportAt` (/PF4260/). Import und Löschen lösen die Pipeline sofort aus
 * (/PF4520/ Schritt 8: rescheduleAll). Erfüllt /LF482/, /LF484/, /LF486/, /LF490/, /LF540/.
 */
class DataTransferUseCase @Inject constructor(
    private val repo: DataTransferRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    fun fileName(format: ExportFormat): String {
        val now = clock.now().atZone(clock.zone())
        return when (format) {
            ExportFormat.JSON -> TransferFormat.jsonFileName(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").format(now))
            ExportFormat.CSV -> TransferFormat.csvFileName(DateTimeFormatter.ofPattern("yyyyMMdd").format(now))
        }
    }

    suspend fun export(format: ExportFormat, scope: ExportScope = ExportScope.FULL, from: LocalDate? = null, to: LocalDate? = null): ExportFile =
        when (format) {
            ExportFormat.JSON -> ExportFile(fileName(format), "application/json", repo.exportJson(scope, from, to))
            ExportFormat.CSV -> ExportFile(fileName(format), "text/csv", repo.exportCsv())
        }

    /** Nach erfolgreichem Schreiben der Datei aufrufen (Backup-Erinnerung /LE920/). */
    suspend fun markExported() {
        settingsRepo.set(SettingsCatalog.backupLastExportAt, clock.now().toEpochMilli())
    }

    suspend fun preview(content: String): ImportPreview = repo.preview(content)

    suspend fun import(content: String): ImportReport {
        val report = repo.import(content)
        bus.emit(DomainEvent.DataReplaced)
        return report
    }

    suspend fun deleteAll() {
        repo.deleteAll()
        bus.emit(DomainEvent.DataReplaced)
    }
}

/**
 * /PF6460/ /LE920/ Backup-Erinnerung: fällig, wenn seit dem letzten Export (bzw. der letzten Erinnerung, solange
 * noch nie exportiert wurde) mindestens 7 (wöchentlich) bzw. 30 Tage (monatlich) vergangen sind.
 */
object BackupReminderPolicy {
    fun intervalDays(mode: BackupReminder): Long? = when (mode) {
        BackupReminder.OFF -> null
        BackupReminder.WEEKLY -> 7
        BackupReminder.MONTHLY -> 30
    }

    /** @return Tage seit der letzten Sicherung (null = nie), wenn eine Erinnerung fällig ist; sonst [NotDue]. */
    fun check(mode: BackupReminder, lastExportAt: Instant?, lastReminderAt: Instant?, now: Instant): Result {
        val days = intervalDays(mode) ?: return Result.NotDue
        val anchor = listOfNotNull(lastExportAt, lastReminderAt).maxOrNull() ?: return Result.StartCounting
        if (Duration.between(anchor, now).toDays() < days) return Result.NotDue
        return Result.Due(lastExportAt?.let { Duration.between(it, now).toDays() })
    }

    sealed class Result {
        data object NotDue : Result()

        /** Noch kein Anker: Zeitpunkt merken, erste Erinnerung nach einem Intervall. */
        data object StartCounting : Result()
        data class Due(val daysSinceExport: Long?) : Result()
    }
}
