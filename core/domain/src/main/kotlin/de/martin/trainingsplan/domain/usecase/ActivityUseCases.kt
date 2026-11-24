package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.adjust.AdjustmentChange
import de.martin.trainingsplan.domain.adjust.AdjustmentReconciler
import de.martin.trainingsplan.domain.adjust.ReconcileInput
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivitySource
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

// ============================================================================================
// Fremdeinheiten erfassen/planen (/PF5730/, /PF6350/, /PF6470/)
// ============================================================================================

/** Eingaben des Formulars „Fremdeinheit erfassen/planen". */
data class ActivityForm(
    val id: String? = null,
    val templateId: String,
    val date: LocalDate,
    /** Lokale Uhrzeit in Minuten (null = Uhrzeit unbekannt). */
    val startMin: Int?,
    val durationMin: Int,
    val intensity: Intensity,
    val effort: Int? = null,
    val distanceM: Int? = null,
    val note: String? = null,
    /** Explizit gesetzter Status (Bearbeiten-Modus); null = aus Zeitpunkt ableiten. */
    val status: ActivityStatus? = null,
    val source: ActivitySource = ActivitySource.MANUAL,
)

/** Validierung /PF4310/, /PF4320/, /LE972/–/LE976/. */
object ActivityValidation {
    fun form(f: ActivityForm): Boolean =
        f.durationMin in 1..1440 && (f.startMin == null || f.startMin in 0..1439) &&
            (f.effort == null || f.effort in 1..10) && (f.distanceM == null || f.distanceM in 0..1_000_000) &&
            (f.note == null || f.note.length <= 2000)

    fun template(t: ActivityTemplate, others: List<ActivityTemplate>): Boolean =
        t.name.trim().length in 1..30 &&
            others.none { it.id != t.id && it.name.trim().equals(t.name.trim(), ignoreCase = true) } &&
            t.typicalDurationMin in 5..480 && t.bufferBeforeMin in 0..300 && t.bufferAfterMin in 0..180 &&
            t.loweringSteps in 0..2
}

/**
 * /PF5730/ Spontan erfassen bzw. im Voraus einplanen. Status: Beginn in der Zukunft (bzw. Datum > heute ohne
 * Uhrzeit) → PLANNED, sonst DONE (Annahme: bereits begonnene Einheiten gelten als erledigt; RUNNING nur über die
 * Stoppuhr, M7). Mehrere Einträge je Tag erlaubt. Löst die Absenkung über die Pipeline aus (/LF526/, /LF527/).
 * Erfüllt /LF514/, /LF516/, /LF518/, /LF544/, /LF546/.
 */
class SaveActivityUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(form: ActivityForm): ActivityEntry? {
        if (!ActivityValidation.form(form)) return null
        val zone = clock.zone()
        val now = clock.now()
        val existing = form.id?.let { activityRepo.getEntry(it) }
        val startAt = form.startMin?.let { form.date.atStartOfDay(zone).plusMinutes(it.toLong()).toInstant() }
        val status = form.status ?: derivedStatus(form.date, startAt, now, clock.today())
        val entry = ActivityEntry(
            id = existing?.id ?: Ids.newId(),
            templateId = form.templateId,
            date = form.date,
            startAt = startAt,
            zoneId = zone.id,
            durationMin = form.durationMin,
            intensity = form.intensity,
            effort = form.effort,
            distanceM = form.distanceM,
            note = form.note?.take(2000)?.ifBlank { null },
            status = status,
            source = existing?.source ?: form.source,
            followupState = existing?.followupState ?: de.martin.trainingsplan.domain.model.FollowupState.NONE,
            createdAt = existing?.createdAt ?: now,
        )
        activityRepo.saveEntry(entry)
        bus.emit(DomainEvent.ActivityChanged(entry.date))
        if (existing != null && existing.date != entry.date) bus.emit(DomainEvent.ActivityChanged(existing.date))
        return entry
    }

    companion object {
        fun derivedStatus(date: LocalDate, startAt: Instant?, now: Instant, today: LocalDate): ActivityStatus = when {
            startAt != null -> if (startAt.isAfter(now)) ActivityStatus.PLANNED else ActivityStatus.DONE
            date.isAfter(today) -> ActivityStatus.PLANNED
            else -> ActivityStatus.DONE
        }
    }
}

/**
 * /PF6470/ /LB370/ Schnellaktion „Heute: Fremdeinheit": heute, Uhrzeit unbekannt, typische Dauer,
 * Standard-Intensität, Quelle QUICK_ACTION. Rückgängig = Eintrag löschen (nimmt die Absenkung zurück).
 */
class QuickActivityUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(templateId: String): ActivityEntry? {
        val t = activityRepo.observeTemplates().first().firstOrNull { it.id == templateId && it.active } ?: return null
        val entry = ActivityEntry(
            id = Ids.newId(),
            templateId = t.id,
            date = clock.today(),
            startAt = null,
            zoneId = clock.zone().id,
            durationMin = t.typicalDurationMin,
            intensity = t.defaultIntensity,
            status = ActivityStatus.DONE,
            source = ActivitySource.QUICK_ACTION,
            createdAt = clock.now(),
        )
        activityRepo.saveEntry(entry)
        bus.emit(DomainEvent.ActivityChanged(entry.date))
        return entry
    }
}

/** /PF5730/ „Letzte duplizieren": Art, Dauer, Intensität, Strecke mit Zeitpunkt jetzt. */
class DuplicateLastActivityUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(): ActivityEntry? {
        val last = activityRepo.latestEntry() ?: return null
        val entry = last.copy(
            id = Ids.newId(),
            date = clock.today(),
            startAt = clock.now(),
            zoneId = clock.zone().id,
            status = ActivityStatus.DONE,
            source = ActivitySource.DUPLICATE,
            followupState = de.martin.trainingsplan.domain.model.FollowupState.NONE,
            note = null,
            createdAt = clock.now(),
        )
        activityRepo.saveEntry(entry)
        bus.emit(DomainEvent.ActivityChanged(entry.date))
        return entry
    }
}

/** /PF5730/ „erledigt", „nicht stattgefunden" (nimmt Absenkung zurück, /LF527/), löschen. */
class ChangeActivityUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val bus: DomainEventBus,
) {
    suspend fun setStatus(id: String, status: ActivityStatus): Boolean {
        val e = activityRepo.getEntry(id) ?: return false
        activityRepo.saveEntry(e.copy(status = status))
        bus.emit(DomainEvent.ActivityChanged(e.date))
        return true
    }

    suspend fun delete(id: String): Boolean {
        val e = activityRepo.getEntry(id) ?: return false
        activityRepo.deleteEntry(id)
        bus.emit(DomainEvent.ActivityChanged(e.date))
        return true
    }
}

/**
 * /PF5760/ /LF532/ Erholungshinweis beim Speichern einer harten Einheit an einem Ruhetag oder in einer
 * Deload-Woche (abschaltbar /LE988/).
 */
class RecoveryHintUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
) {
    suspend operator fun invoke(entry: ActivityEntry): Boolean {
        if (entry.intensity != Intensity.HARD || !entry.counts) return false
        val ctx = observeContext.snapshot(entry.date, entry.date)
        if (!ctx.settings[SettingsCatalog.activitiesRecoveryHint]) return false
        return ctx.effective(entry.date).type == DayType.REST || ctx.isDeload(entry.date)
    }
}

/** /PF6370/ Aktivitätsart speichern (validiert) bzw. löschen/deaktivieren. Erfüllt /LF510/, /LF512/, /LE972/–/LE985/. */
class SaveActivityTemplateUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(t: ActivityTemplate): Boolean {
        val all = activityRepo.observeTemplates().first()
        if (!ActivityValidation.template(t, all)) return false
        activityRepo.saveTemplate(t.copy(name = t.name.trim()))
        bus.emit(DomainEvent.ActivityChanged(null))
        return true
    }

    /** @return true = gelöscht, false = deaktiviert (Einträge vorhanden, /PF4040/). */
    suspend fun delete(id: String): Boolean {
        val deleted = activityRepo.deleteOrDeactivateTemplate(id)
        bus.emit(DomainEvent.ActivityChanged(null))
        return deleted
    }
}

/**
 * /PF5740/ Belastungsabgleich: „Übung ersetzen" (`override_exercise_id`) bzw. „Volumen senken" (Block-Faktor 50 %
 * für diesen Tag, `volume_pct`). Zurücksetzen mit `null`.
 */
class AdjustBlockUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val bus: DomainEventBus,
) {
    suspend fun replaceExercise(date: LocalDate, itemKey: String, exerciseId: String?) = update(date, itemKey) { it.copy(overrideExerciseId = exerciseId) }

    suspend fun reduceVolume(date: LocalDate, itemKey: String, pct: Int?) = update(date, itemKey) { it.copy(volumePct = pct) }

    private suspend fun update(date: LocalDate, itemKey: String, f: (DayItemStatus) -> DayItemStatus) {
        val existing = planRepo.getItemStatus(date, itemKey) ?: DayItemStatus(date, itemKey, ItemStatus.OPEN)
        planRepo.setItemStatus(f(existing))
        bus.emit(DomainEvent.DayAdjusted(date))
    }

    companion object {
        const val REDUCED_BLOCK_PCT = 50
    }
}

// ============================================================================================
// Automatische Absenkung/Anhebung (/PF5770/–/PF5800/)
// ============================================================================================

/**
 * /PF5770/ Führt den [AdjustmentReconciler] mit den aktuellen Fakten aus und schreibt die Änderungen.
 * Läuft in der Pipeline (/PF3050/) vor dem TrainingDay-Cache. Idempotent; serialisiert per Mutex.
 */
@Singleton
class ReconcileAdjustmentsUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val activityRepo: ActivityRepository,
    private val appointmentRepo: AppointmentRepository,
    private val settingsRepo: SettingsRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
) {
    private val mutex = Mutex()

    suspend operator fun invoke(): List<AdjustmentChange> = mutex.withLock {
        val today = clock.today()
        val entries = activityRepo.entriesFrom(today)
        val exceptions = appointmentRepo.observeExceptions(today, today.plusDays(HORIZON_DAYS)).first().filter { !it.date.isBefore(today) }
        val existing = planRepo.autoAdjustmentsFrom(today)
        val last = (entries.map { it.date } + exceptions.map { it.date } + existing.map { it.date } + today).max()
        val ctx = observeContext.snapshot(today, last)
        val changes = AdjustmentReconciler.reconcile(
            ReconcileInput(
                today = today,
                zone = clock.zone(),
                now = clock.now(),
                settings = settingsRepo.current(),
                plannedType = ctx::plannedType,
                entries = entries,
                templates = activityRepo.observeTemplates().first().associateBy { it.id },
                appointments = appointmentRepo.observeFixedAppointments().first(),
                exceptions = exceptions,
                existing = existing,
                newId = Ids::newId,
            ),
        )
        changes.forEach { c ->
            when (c) {
                is AdjustmentChange.Insert -> planRepo.addAdjustment(c.adjustment)
                is AdjustmentChange.Update -> planRepo.updateAdjustment(c.adjustment)
                is AdjustmentChange.Supersede -> planRepo.supersedeAdjustment(c.id)
            }
        }
        changes
    }

    companion object {
        const val HORIZON_DAYS = 400L
    }
}

/**
 * /PF5780/ /PF5790/ Banner-Aktionen: „Rückgängig" (alle aktiven Zeilen einer Ursache am Tag `undone`),
 * Vorschlag übernehmen (als manuelle Anpassung, damit er den Modus-Abgleich übersteht) bzw. ablehnen.
 */
class AutoAdjustmentActionsUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun undo(date: LocalDate, cause: AdjustmentCause): Boolean {
        val rows = observeContext.snapshot(date, date).adjustmentsOn(date).filter { it.cause == cause && it.isActive }
        if (rows.isEmpty()) return false
        planRepo.markAdjustmentsUndone(rows.map { it.id }, clock.now())
        bus.emit(DomainEvent.DayAdjusted(date))
        return true
    }

    suspend fun acceptSuggestion(date: LocalDate, cause: AdjustmentCause): Boolean {
        if (date.isBefore(clock.today())) return false
        val ctx = observeContext.snapshot(date, date)
        val rows = suggestions(ctx.adjustmentsOn(date), cause)
        if (rows.isEmpty()) return false
        val type = if (cause == AdjustmentCause.AUTO_ACTIVITY) rows.minOf { it.newType } else rows.maxOf { it.newType }
        planRepo.addAdjustment(
            DayAdjustment(
                Ids.newId(), date, ctx.plannedType(date), type, AdjustmentCause.MANUAL, null, null, AdjustmentMode.APPLIED,
                undone = false, superseded = false, createdAt = clock.now(),
            ),
        )
        planRepo.markAdjustmentsUndone(rows.map { it.id }, clock.now())
        bus.emit(DomainEvent.DayAdjusted(date))
        return true
    }

    suspend fun dismissSuggestion(date: LocalDate, cause: AdjustmentCause): Boolean {
        val rows = suggestions(observeContext.snapshot(date, date).adjustmentsOn(date), cause)
        if (rows.isEmpty()) return false
        planRepo.markAdjustmentsUndone(rows.map { it.id }, clock.now())
        bus.emit(DomainEvent.DayAdjusted(date))
        return true
    }

    private fun suggestions(all: List<DayAdjustment>, cause: AdjustmentCause) =
        all.filter { it.cause == cause && it.mode == AdjustmentMode.SUGGESTED && !it.undone && !it.superseded }
}
