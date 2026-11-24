package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.TrainingDay
import de.martin.trainingsplan.domain.model.WeekTemplate
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.shock.FallbackExercisePolicy
import de.martin.trainingsplan.domain.time.WeekCalc
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Bündelt alle Fakten, aus denen geplante/effektive Tagestypen, Deload und Tagesprogramm berechnet werden
 * (/PF5010/, /PF5020/, /PF5110/, /PF5610/, /PF5630/, /PF5030/). Reine Berechnung, keine Seiteneffekte.
 */
class PlanContext(
    val settings: Settings,
    val programStart: LocalDate,
    templates: List<WeekTemplate>,
    trainingDays: List<TrainingDay>,
    private val adjustments: List<DayAdjustment>,
    private val pauses: List<Pause>,
    weekOverrides: Map<LocalDate, DeloadOverride>,
    private val exercises: List<Exercise>,
    private val itemStatuses: List<DayItemStatus>,
    /** /PF5040/ Letzte Ausführung je Übung (für „am längsten nicht ausgeführt"). */
    private val lastShockDates: Map<String, LocalDate> = emptyMap(),
    private val lastDensityDates: Map<String, LocalDate> = emptyMap(),
) {
    val weekCalc = WeekCalc(DayOfWeek.of(settings[SettingsCatalog.firstDayOfWeek].isoDay))
    val planResolver = WeekPlanResolver(templates)
    private val snapshots: Map<LocalDate, TrainingDay> = trainingDays.associateBy { it.date }
    private val countersMode = settings[SettingsCatalog.pauseCountersMode]
    private val countedWeek: (LocalDate) -> Boolean = { w -> DeloadCalculator.isCountedWeek(w, pauses, countersMode) }
    private val deload = DeloadCalculator(
        weekCalc, programStart, settings[SettingsCatalog.deloadEveryWeeks], weekOverrides, countedWeek,
    )

    fun trainingDay(date: LocalDate): TrainingDay? = snapshots[date]

    val allExercises: List<Exercise> get() = exercises

    fun exercise(id: String): Exercise? = exercises.firstOrNull { it.id == id }

    fun plannedType(date: LocalDate): DayType = planResolver.plannedType(date, snapshots[date]?.plannedType)

    fun effective(date: LocalDate): EffectiveDay = DayTypeResolver.resolve(date, plannedType(date), adjustments, pauses)

    fun isDeload(date: LocalDate): Boolean = !date.isBefore(weekCalc.weekStart(programStart)) && deload.isDeload(date)

    fun adjustmentsOn(date: LocalDate): List<DayAdjustment> = adjustments.filter { it.date == date }

    fun activePause(date: LocalDate): Pause? = pauses.firstOrNull { it.kind == PauseKind.PAUSE && it.activeOn(date) }

    /** Faktor eines aktiven reduzierten Modus (/PF5830/), sonst null. */
    fun reducedPct(date: LocalDate): Int? =
        pauses.filter { it.kind == PauseKind.REDUCED && it.activeOn(date) }.mapNotNull { it.volumeFactorPct }.minOrNull()

    fun factors(date: LocalDate): VolumeFactors = VolumeFactors.compute(isDeload(date), settings, reducedPct(date))

    /** /PF5010/ gezählte Woche (Pause-Regel). */
    fun isCountedWeek(weekStart: LocalDate): Boolean = countedWeek(weekStart)

    fun countedWeekIndex(date: LocalDate): Int =
        DeloadCalculator.countedWeekIndex(date, programStart, weekCalc, countedWeek)

    /**
     * /PF5050/ Bei einem Tagestausch wandert die Schock-/Dichteblock-Konfiguration mit dem Tagestyp: maßgeblich ist
     * dann der Vorlagentag des Tauschpartners (gleiche `swap_group_id`).
     */
    fun swapPartner(date: LocalDate): LocalDate? {
        val eff = effective(date)
        if (eff.source != DayTypeSource.SWAP) return null
        val row = adjustments.firstOrNull { it.id == eff.adjustmentId } ?: return null
        val group = row.swapGroupId ?: return null
        return adjustments.firstOrNull { it.swapGroupId == group && it.id != row.id }?.date
    }

    fun program(date: LocalDate): DayProgram = DayProgramBuilder.build(
        DayProgramInput(
            date = date,
            effective = effective(date),
            isDeload = isDeload(date),
            factors = factors(date),
            settings = settings,
            templateDay = planResolver.templateDay(swapPartner(date) ?: date),
            ownTemplateDay = planResolver.templateDay(date),
            exercises = exercises,
            itemStatuses = itemStatuses,
            countedWeekIndex = countedWeekIndex(date),
            fallbackShockExerciseId = FallbackExercisePolicy.longestUnused(
                FallbackExercisePolicy.SHOCK_CANDIDATES.filter { id -> exercises.any { it.id == id && it.active } }, lastShockDates,
            ),
            fallbackDensityExerciseId = FallbackExercisePolicy.longestUnused(
                FallbackExercisePolicy.DENSITY_CANDIDATES.filter { id -> exercises.any { it.id == id && it.active } }, lastDensityDates,
            ),
        ),
    )

    /** Momentaufnahme für `training_day` (/PF4160/): planned_type, effektiver Typ, Deload, Faktor. */
    fun trainingDaySnapshot(date: LocalDate): TrainingDay {
        val existing = snapshots[date]
        val eff = effective(date)
        return TrainingDay(
            date = date,
            weekStart = weekCalc.weekStart(date),
            plannedType = plannedType(date),
            effectiveType = eff.type,
            isDeload = isDeload(date),
            paused = eff.paused,
            volumeFactorPct = factors(date).minPct,
            note = existing?.note,
            completion = existing?.completion,
        )
    }
}
