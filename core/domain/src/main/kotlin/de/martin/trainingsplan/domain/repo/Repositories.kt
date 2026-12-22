package de.martin.trainingsplan.domain.repo

import de.martin.trainingsplan.domain.model.ActivityBlock
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderAction
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.model.TrainingDay
import de.martin.trainingsplan.domain.model.UserProfile
import de.martin.trainingsplan.domain.model.WeekTemplate
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingKey
import de.martin.trainingsplan.domain.settings.Settings
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * Repository-Schnittstellen (/PF3010/, /PF3030/): Implementierungen in :core:data. Lesen als Flow,
 * Schreiben als suspend-Funktionen in jeweils einer Room-Transaktion (/PF3040/).
 */

/** /PF4250/ /PF7001/ /PF7002/ */
interface SettingsRepository {
    fun observe(): Flow<Settings>
    suspend fun current(): Settings
    /** Validiert (inkl. [de.martin.trainingsplan.domain.settings.SettingsCatalog.crossValidate]); false = abgelehnt. */
    suspend fun <T> set(key: SettingKey<T>, value: T): Boolean
    suspend fun setAny(key: SettingKey<*>, value: Any?): Boolean
    suspend fun reset(key: SettingKey<*>)
    /**
     * /PF7002/ Setzt skalare Werte einer Gruppe zurück und stellt die Seed-Zeilen der Tabellenwerte wieder her
     * (G01 Wochenplan als neue Vorlage „gilt ab" /PF5020/, G02 Boxen-Termin, G13 Zeitfenster/Nachtruhe,
     * G14 Aktivitätsarten). Vom Nutzer angelegte Zusatzzeilen bleiben, werden aber bei `deactivateCustomRows`
     * deaktiviert (Zeitfenster/Ruhezeiten ohne Aktiv-Spalte: gelöscht).
     */
    suspend fun resetGroup(group: SettingGroup, deactivateCustomRows: Boolean = false)
}

/** /PF4110/ */
interface ProfileRepository {
    fun observe(): Flow<UserProfile?>
    suspend fun setProgramStart(date: LocalDate)
    /** /PF6340/ Ersteinrichtung abgeschlossen bzw. übersprungen; Hinweis bestätigt. */
    suspend fun completeOnboarding(at: Instant, disclaimerAccepted: Boolean)
}

/** /PF4120/ /PF4160/ /PF4340/ /PF4350/ /PF4330/ */
interface PlanRepository {
    fun observeTemplates(): Flow<List<WeekTemplate>>
    /** Speichert eine Vorlage; eine bestehende Vorlage mit gleichem `validFrom` wird ersetzt. */
    suspend fun saveTemplate(validFrom: LocalDate, days: List<TemplateDay>)

    fun observeTrainingDays(from: LocalDate, to: LocalDate): Flow<List<TrainingDay>>
    suspend fun getTrainingDay(date: LocalDate): TrainingDay?
    /** Legt die Zeile an, falls sie fehlt (bestehende bleibt unverändert). */
    suspend fun ensureTrainingDay(day: TrainingDay)
    suspend fun updateTrainingDayCache(day: TrainingDay)
    suspend fun updatePlannedType(date: LocalDate, type: DayType)
    suspend fun saveNote(date: LocalDate, note: String?, weekStart: LocalDate, plannedType: DayType)

    fun observeAdjustments(from: LocalDate, to: LocalDate): Flow<List<DayAdjustment>>
    suspend fun addAdjustment(adjustment: DayAdjustment)
    suspend fun markAdjustmentsUndone(ids: List<String>, at: Instant)

    fun observeItemStatuses(from: LocalDate, to: LocalDate): Flow<List<DayItemStatus>>
    suspend fun setItemStatus(status: DayItemStatus)
    suspend fun getItemStatus(date: LocalDate, itemKey: String): DayItemStatus?
    /** Jüngstes Datum mit `training_day`-Zeile (für übersprungene Tage, /PF5910/). */
    suspend fun latestTrainingDayDate(): LocalDate?

    fun observeWeekOverrides(): Flow<Map<LocalDate, DeloadOverride>>
    /** /PF5620/ Deload vorziehen/verschieben; `null` löscht den Override (Rückgängig). */
    suspend fun setWeekOverride(weekStart: LocalDate, override: DeloadOverride?)
    fun observePauses(): Flow<List<Pause>>

    // ---- M5: AdjustmentReconciler (/PF5770/), Pausen (/PF5810/–/PF5830/); M6: Erledigungsgrad (/PF5860/)
    /** Automatische Anpassungen (AUTO_ACTIVITY, AUTO_APPOINTMENT_CANCEL) mit Datum ≥ `from`. */
    suspend fun autoAdjustmentsFrom(from: LocalDate): List<DayAdjustment>
    /** Aktualisiert Typen, Modus und `superseded` einer bestehenden Zeile (Reaktivierung). */
    suspend fun updateAdjustment(adjustment: DayAdjustment)
    suspend fun supersedeAdjustment(id: String)
    suspend fun updateCompletion(date: LocalDate, completion: Double?)
    /** Legt an oder ersetzt (gleiche id). */
    suspend fun savePause(pause: Pause)
    suspend fun deletePause(id: String)
}

/** /PF4140/ /PF4240/ */
interface ExerciseRepository {
    fun observeExercises(): Flow<List<Exercise>>
    fun observeStages(): Flow<List<ExerciseStage>>
    suspend fun getExercise(id: String): Exercise?
    suspend fun getStages(exerciseId: String): List<ExerciseStage>
    /** Setzt die aktuelle Stufe und schreibt den Stufenwechsel (eine Transaktion). */
    suspend fun changeStage(change: ProgressionChange)
    suspend fun setGtgEnabled(exerciseId: String, enabled: Boolean)
    suspend fun setSetSizeOverride(exerciseId: String, value: Int?, at: Instant)
    fun observeProgressionChanges(exerciseId: String): Flow<List<ProgressionChange>>
}

/** /PF4150/ */
interface MaxTestRepository {
    fun observeMaxTests(): Flow<List<MaxTest>>
    fun observeOpenRequests(): Flow<List<MaxTestRequest>>
    /** Speichert den Test und erfüllt alle offenen Anforderungen der Übung (eine Transaktion). */
    suspend fun recordTest(test: MaxTest)
    suspend fun addRequest(request: MaxTestRequest)
    suspend fun dismissRequest(id: String, at: Instant)
    suspend fun openRequests(exerciseId: String): List<MaxTestRequest>
}

/** /PF4170/ */
interface GtgRepository {
    fun observeSets(from: LocalDate, to: LocalDate): Flow<List<GtgSet>>
    /** Jüngster Satz der Übung (für den Mindestabstand). */
    suspend fun lastSet(exerciseId: String): GtgSet?
    suspend fun insert(set: GtgSet)
    suspend fun delete(id: String)
    suspend fun getSet(id: String): GtgSet?
}

/** /PF4130/ Feste Fremdtermine und Ausnahmen (aussetzen; verschieben folgt M7). */
interface AppointmentRepository {
    fun observeFixedAppointments(): Flow<List<FixedAppointment>>
    fun observeExceptions(from: LocalDate, to: LocalDate): Flow<List<AppointmentException>>
    /** Legt an oder aktualisiert (gleicher Termin + Datum werden ersetzt, UQ(appointment_id, date)). */
    suspend fun upsertException(exception: AppointmentException)
    suspend fun deleteException(appointmentId: String, date: LocalDate)
    /** Speichert einen Termin (neu oder geändert, /LE110/–/LE160/). */
    suspend fun saveAppointment(appointment: FixedAppointment)
    suspend fun deleteAppointment(id: String)
}

/** /PF4250/ Zeitfenster (/LE942/) und Ruhezeiten (/LE944/, /LE946/). */
interface ReminderConfigRepository {
    fun observeWindows(): Flow<List<ReminderWindow>>
    fun observeQuietPeriods(): Flow<List<QuietPeriod>>
    suspend fun saveWindow(window: ReminderWindow)
    suspend fun deleteWindow(id: String)
    suspend fun saveQuietPeriod(period: QuietPeriod)
    suspend fun deleteQuietPeriod(id: String)
}

/** /PF4370/ Erinnerungsprotokoll (Selbstdiagnose /PF2430/). */
interface ReminderLogRepository {
    suspend fun insert(entry: ReminderLogEntry)
    suspend fun setAction(id: String, action: ReminderAction, at: Instant)
    fun observeSince(from: Instant): Flow<List<ReminderLogEntry>>
    suspend fun since(from: Instant): List<ReminderLogEntry>
}

/** /PF4310/ /PF4320/ Aktivitätsarten und Fremdeinheiten (M5). */
interface ActivityRepository {
    fun observeTemplates(): Flow<List<de.martin.trainingsplan.domain.model.ActivityTemplate>>
    fun observeEntries(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.ActivityEntry>>
    suspend fun entriesFrom(from: LocalDate): List<de.martin.trainingsplan.domain.model.ActivityEntry>
    suspend fun getEntry(id: String): de.martin.trainingsplan.domain.model.ActivityEntry?
    /** Zuletzt angelegter Eintrag („Letzte duplizieren", /PF5730/). */
    suspend fun latestEntry(): de.martin.trainingsplan.domain.model.ActivityEntry?
    /** Legt an oder ersetzt (gleiche id). */
    suspend fun saveEntry(entry: de.martin.trainingsplan.domain.model.ActivityEntry)
    suspend fun deleteEntry(id: String)
    suspend fun saveTemplate(template: de.martin.trainingsplan.domain.model.ActivityTemplate)
    /** /PF4040/ Löschen nur ohne Einträge, sonst deaktivieren. @return true = gelöscht, false = deaktiviert. */
    suspend fun deleteOrDeactivateTemplate(id: String): Boolean
}

/** /PF4230/ Warnungen mit Lebenszyklus (/PF5680/). */
interface WarningRepository {
    fun observe(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.WarningEvent>>
    suspend fun between(from: LocalDate, to: LocalDate): List<de.martin.trainingsplan.domain.model.WarningEvent>
    suspend fun insert(event: de.martin.trainingsplan.domain.model.WarningEvent)
    suspend fun setStatus(id: String, status: de.martin.trainingsplan.domain.model.WarningStatus, resolvedAt: Instant?)
}

/** /PF4220/ Selbsteinschätzung und Wochenauswertung (M6). */
interface AssessmentRepository {
    fun observe(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.SelfAssessment>>
    suspend fun add(assessment: de.martin.trainingsplan.domain.model.SelfAssessment)
    fun observeReview(weekStart: LocalDate): Flow<de.martin.trainingsplan.domain.model.WeekReview?>
    suspend fun saveReview(review: de.martin.trainingsplan.domain.model.WeekReview)
}

/** /PF4510/–/PF4550/ /PF6360/ Export, Import, Alle Daten löschen (M6). */
interface DataTransferRepository {
    suspend fun exportJson(scope: de.martin.trainingsplan.domain.settings.ExportScope, from: LocalDate?, to: LocalDate?): String
    suspend fun exportCsv(): String
    /** Prüft eine Datei vollständig (Format, Version, Zeilen) ohne zu schreiben. */
    suspend fun preview(content: String): de.martin.trainingsplan.domain.transfer.ImportPreview
    /** Schreibt nach Bestätigung in einer Transaktion; vorher automatische Sicherung des Bestands. */
    suspend fun import(content: String): de.martin.trainingsplan.domain.transfer.ImportReport
    /** /PF6360/ DB leeren, Seed neu (Ersteinrichtung folgt). */
    suspend fun deleteAll()
    /** /PF4370/ `reminder_log` älter als `before` löschen (Aufbewahrung 90 Tage). */
    suspend fun cleanupReminderLog(before: Instant): Int
}

/**
 * Flexible Fremdeinheiten als Sperrintervalle für die Erinnerungsplanung (/PF5330/).
 * Erfassung/Planung folgt in M5; bis dahin liefert die Implementierung die vorhandenen Einträge.
 */
interface ActivityBlockRepository {
    fun observeBlocks(date: LocalDate): Flow<List<ActivityBlock>>
}

/**
 * /PF4180/–/PF4220/ Geführte Einheiten (M4). Jeder Schritt wird sofort gespeichert (/PF3060/).
 * „observe…" liefert die Einheiten eines Datums (jüngste zuerst).
 */
interface SessionRepository {
    fun observeShock(date: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.ShockSession>>
    fun observeShockBetween(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.ShockSession>>
    suspend fun saveShockSession(s: de.martin.trainingsplan.domain.model.ShockSession)
    suspend fun addShockSet(s: de.martin.trainingsplan.domain.model.ShockSet)

    fun observeLadder(date: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.LadderSession>>
    /** Jüngste COMPLETED-Leitersitzung vor `before` (/PF5440/). */
    suspend fun latestCompletedLadderBefore(before: LocalDate): de.martin.trainingsplan.domain.model.LadderSession?
    /** Legt Sitzung, Bewegungen und Leitern an (eine Transaktion). */
    suspend fun createLadderSession(s: de.martin.trainingsplan.domain.model.LadderSession)
    suspend fun updateLadderSession(id: String, status: de.martin.trainingsplan.domain.model.SessionStatus, endedAt: Instant?, rir: Int?)
    suspend fun updateLadder(l: de.martin.trainingsplan.domain.model.Ladder)
    suspend fun addRung(r: de.martin.trainingsplan.domain.model.LadderRung)
    suspend fun addReduction(r: de.martin.trainingsplan.domain.model.LadderReduction)

    fun observeDensity(date: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.DensityBlock>>
    /** Jüngster COMPLETED-Block derselben Übung mit Datum < `before` (/PF5480/). */
    suspend fun latestCompletedDensityBefore(exerciseId: String, before: LocalDate): de.martin.trainingsplan.domain.model.DensityBlock?
    suspend fun saveDensityBlock(b: de.martin.trainingsplan.domain.model.DensityBlock)
    suspend fun addDensitySet(s: de.martin.trainingsplan.domain.model.DensitySet)
    suspend fun setDensitySetCounts(id: String, counts: Boolean)
    suspend fun deleteDensitySet(id: String)

    fun observeBss(date: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.BssSession>>
    /** M6 Verlauf: Einheiten eines Zeitraums. */
    fun observeLadderBetween(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.LadderSession>>
    fun observeDensityBetween(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.DensityBlock>>
    fun observeBssBetween(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.BssSession>>
    suspend fun saveBssSession(s: de.martin.trainingsplan.domain.model.BssSession)
    suspend fun addBssSet(s: de.martin.trainingsplan.domain.model.BssSet)
    suspend fun deleteBssSet(id: String)

    fun observeSetLogs(from: LocalDate, to: LocalDate): Flow<List<de.martin.trainingsplan.domain.model.SetLog>>
    suspend fun addSetLog(s: de.martin.trainingsplan.domain.model.SetLog)
    suspend fun deleteSetLog(id: String)

    /** /PF5660/ Reserve als `self_assessment AFTER_SESSION`. */
    suspend fun addSessionRir(date: LocalDate, at: Instant, rir: Int, ref: de.martin.trainingsplan.domain.model.AssessmentRef, refId: String)
}

/** Verlaufsdaten für Ersatzübungen (/PF5040/) und Grundlagenwochen (/PF5530/). */
interface TrainingHistoryRepository {
    /** Übung → Datum der letzten Schock-Einheit mit ≥ 1 Satz. */
    fun observeLastShockDates(): Flow<Map<String, LocalDate>>
    /** Übung → Datum des letzten Dichteblocks mit ≥ 1 Satz. */
    fun observeLastDensityDates(): Flow<Map<String, LocalDate>>
    /** Daten mit erledigtem Trainingsblock oder verteiltem Satz. */
    fun observeActiveDates(): Flow<Set<LocalDate>>
}

/** /PF4360/ höchstens eine Zeile je Art. */
interface TimerStateRepository {
    fun observeAll(): Flow<List<de.martin.trainingsplan.domain.model.TimerState>>
    suspend fun all(): List<de.martin.trainingsplan.domain.model.TimerState>
    suspend fun save(state: de.martin.trainingsplan.domain.model.TimerState)
    suspend fun delete(kind: de.martin.trainingsplan.domain.model.TimerKind)
}
