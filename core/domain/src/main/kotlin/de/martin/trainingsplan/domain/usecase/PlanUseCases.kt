package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.plan.PlanContext
import de.martin.trainingsplan.domain.plan.WeekPlanResolver
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/** Erzeugt neue UUID-v4-Schlüssel (/PF4010/). */
object Ids {
    fun newId(): String = UUID.randomUUID().toString()
}

/**
 * /PF3030/ Lesefluss: kombiniert Einstellungen, Profil, Vorlagen, Tage, Anpassungen, Pausen, Overrides,
 * Übungen und Blockstatus für den Zeitraum [from, to] zu einem [PlanContext].
 */
class ObservePlanContextUseCase @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val profileRepo: ProfileRepository,
    private val planRepo: PlanRepository,
    private val exerciseRepo: ExerciseRepository,
    private val clock: AppClock,
    private val historyRepo: de.martin.trainingsplan.domain.repo.TrainingHistoryRepository,
) {
    operator fun invoke(from: LocalDate, to: LocalDate): Flow<PlanContext> {
        val history = combine(historyRepo.observeLastShockDates(), historyRepo.observeLastDensityDates()) { s, d -> s to d }
        val base = combine(
            settingsRepo.observe(),
            profileRepo.observe(),
            planRepo.observeTemplates(),
            planRepo.observeTrainingDays(from, to),
            exerciseRepo.observeExercises(),
        ) { settings, profile, templates, days, exercises -> Base(settings, profile?.programStartDate, templates, days, exercises) }
        val plan = combine(
            // ±7 Tage: Tauschpartner (/PF5050/) liegen bis zu 7 Tage entfernt.
            planRepo.observeAdjustments(from.minusDays(SWAP_MAX_DAYS), to.plusDays(SWAP_MAX_DAYS)),
            planRepo.observePauses(),
            planRepo.observeWeekOverrides(),
        ) { a, p, o -> Triple(a, p, o) }
        return combine(
            base,
            plan,
            planRepo.observeItemStatuses(from, to),
            history,
        ) { b, (adjustments, pauses, overrides), statuses, (shockDates, densityDates) ->
            PlanContext(
                lastShockDates = shockDates,
                lastDensityDates = densityDates,
                settings = b.settings,
                programStart = b.programStart ?: clock.today(),
                templates = b.templates,
                trainingDays = b.days,
                adjustments = adjustments,
                pauses = pauses,
                weekOverrides = overrides,
                exercises = b.exercises,
                itemStatuses = statuses,
            )
        }
    }

    suspend fun snapshot(from: LocalDate, to: LocalDate): PlanContext = invoke(from, to).first()

    companion object {
        const val SWAP_MAX_DAYS = 7L
    }

    private data class Base(
        val settings: de.martin.trainingsplan.domain.settings.Settings,
        val programStart: LocalDate?,
        val templates: List<de.martin.trainingsplan.domain.model.WeekTemplate>,
        val days: List<de.martin.trainingsplan.domain.model.TrainingDay>,
        val exercises: List<de.martin.trainingsplan.domain.model.Exercise>,
    )
}

/**
 * /PF4160/ /PF5910/ Legt die `training_day`-Zeile an, sobald der Tag erstmals „heute" ist
 * (Momentaufnahme `planned_type`), und aktualisiert die Cache-Spalten. Idempotent.
 * Wird explizit aufgerufen (App-Start/Heute), nie innerhalb eines Flows.
 * TODO(M3): zusätzlich durch Tageswechsel-Alarm DAY_ROLLOVER und für übersprungene Tage.
 */
class EnsureTrainingDayUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
) {
    suspend operator fun invoke(date: LocalDate = clock.today()) {
        val ctx = observeContext.snapshot(date, date)
        val snapshot = ctx.trainingDaySnapshot(date)
        planRepo.ensureTrainingDay(snapshot)
        planRepo.updateTrainingDayCache(snapshot)
    }
}

/**
 * /PF5060/ Manuelle Tagesanpassung für Datum ≥ heute (inkl. Ruhe): `day_adjustment cause = MANUAL`.
 * Keine Begründung, keine Sperre; der geplante Typ bleibt sichtbar. Erfüllt /LF550/, /LZ100/.
 */
class SetManualDayTypeUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    /** @return false, wenn das Datum in der Vergangenheit liegt. */
    suspend operator fun invoke(date: LocalDate, newType: DayType): Boolean {
        if (date.isBefore(clock.today())) return false
        val ctx = observeContext.snapshot(date, date)
        planRepo.addAdjustment(
            DayAdjustment(
                id = Ids.newId(),
                date = date,
                originalType = ctx.plannedType(date),
                newType = newType,
                cause = AdjustmentCause.MANUAL,
                triggerRef = null,
                swapGroupId = null,
                mode = AdjustmentMode.APPLIED,
                undone = false,
                superseded = false,
                createdAt = clock.now(),
            ),
        )
        if (date == clock.today()) planRepo.updateTrainingDayCache(observeContext.snapshot(date, date).trainingDaySnapshot(date))
        bus.emit(DomainEvent.DayAdjusted(date))
        return true
    }
}

/** /PF5060/ Rückgängig: alle aktiven manuellen Anpassungen eines Datums ≥ heute zurücknehmen. */
class UndoManualAdjustmentUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(date: LocalDate): Boolean {
        if (date.isBefore(clock.today())) return false
        val ctx = observeContext.snapshot(date, date)
        val ids = ctx.adjustmentsOn(date).filter { it.isActive && it.cause == AdjustmentCause.MANUAL }.map { it.id }
        if (ids.isEmpty()) return false
        planRepo.markAdjustmentsUndone(ids, clock.now())
        if (date == clock.today()) planRepo.updateTrainingDayCache(observeContext.snapshot(date, date).trainingDaySnapshot(date))
        bus.emit(DomainEvent.DayAdjusted(date))
        return true
    }
}

/**
 * /PF5020/ Wochenplan speichern mit „gilt ab": sofort → `valid_from = heute` (gleiches Datum wird ersetzt,
 * `planned_type` von heute aktualisiert, frühere Tage bleiben); nächste Woche → weekStart(heute) + 7.
 * Bereinigt Belegungen: Schock-Übung nur an HEAVY, Dichteblock nur an MEDIUM (/PF4120/).
 * Erfüllt /LF030/, /LE095/, /LE010/–/LE070/, /LE520/, /LE620/.
 */
class SaveWeekTemplateUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(days: List<TemplateDay>, appliesFrom: ChangeAppliesFrom): LocalDate {
        val today = clock.today()
        val ctx = observeContext.snapshot(today, today)
        val validFrom = WeekPlanResolver.validFromForChange(today, appliesFrom, ctx.weekCalc)
        val sanitized = days.map(::sanitize)
        planRepo.saveTemplate(validFrom, sanitized)
        if (appliesFrom == ChangeAppliesFrom.IMMEDIATELY) {
            sanitized.firstOrNull { it.dayOfWeek == today.dayOfWeek }?.let { planRepo.updatePlannedType(today, it.dayType) }
            planRepo.updateTrainingDayCache(observeContext.snapshot(today, today).trainingDaySnapshot(today))
        }
        bus.emit(DomainEvent.PlanChanged(validFrom))
        return validFrom
    }

    companion object {
        fun sanitize(d: TemplateDay): TemplateDay = d.copy(
            shockExerciseId = if (d.dayType == DayType.HEAVY) d.shockExerciseId else null,
            densityMode = if (d.dayType == DayType.MEDIUM) d.densityMode else DensityMode.NONE,
            densityExerciseId = if (d.dayType == DayType.MEDIUM && d.densityMode != DensityMode.NONE) d.densityExerciseId else null,
            densityAltExerciseId = if (d.dayType == DayType.MEDIUM && d.densityMode == DensityMode.ALTERNATE) d.densityAltExerciseId else null,
        )
    }
}

/** /PF5890/ Tagesnotiz (max. 2000 Zeichen). Erfüllt /LF478/. */
class SaveDayNoteUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
) {
    suspend operator fun invoke(date: LocalDate, note: String) {
        val ctx = observeContext.snapshot(date, date)
        val text = note.take(MAX_NOTE).ifBlank { null }
        planRepo.saveNote(date, text, ctx.weekCalc.weekStart(date), ctx.plannedType(date))
    }

    companion object {
        const val MAX_NOTE = 2000
    }
}

/** /PF5060/ Block/Übung für einen Tag auslassen bzw. wieder öffnen (`day_item_status`). */
class SetItemStatusUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(date: LocalDate, itemKey: String, status: ItemStatus) {
        planRepo.setItemStatus(DayItemStatus(date, itemKey, status))
        bus.emit(DomainEvent.DayAdjusted(date))
    }
}

/** Programmstart ändern (/LE090/): ≤ heute + 365 Tage. */
class SetProgramStartUseCase @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(date: LocalDate): Boolean {
        if (date.isAfter(clock.today().plusDays(365))) return false
        profileRepo.setProgramStart(date)
        bus.emit(DomainEvent.PlanChanged(null))
        return true
    }
}
