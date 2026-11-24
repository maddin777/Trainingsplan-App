package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.gtg.GtgTarget
import de.martin.trainingsplan.domain.gtg.MinGapPolicy
import de.martin.trainingsplan.domain.gtg.SetSize
import de.martin.trainingsplan.domain.gtg.SetSizeCalculator
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.ProgressionReason
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.domain.plan.DayProgram
import de.martin.trainingsplan.domain.plan.PlanContext
import de.martin.trainingsplan.domain.progression.ProgressionPolicy
import de.martin.trainingsplan.domain.progression.StageDirection
import de.martin.trainingsplan.domain.progression.StageSuggestion
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.GtgRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

// ============================================================================================
// Verteilte Sätze (/PF5310/, /PF5320/)
// ============================================================================================

/** Zustand einer GtG-Übung an einem Tag (für Heute und Verteilte Sätze). */
data class GtgExerciseState(
    val exercise: Exercise,
    val stage: ExerciseStage?,
    val setSize: SetSize,
    val target: GtgTarget,
    val sets: List<GtgSet>,
    val status: ItemStatus,
    /** Letzter Satz der Übung (auch vom Vortag), für den Mindestabstand. */
    val lastSetAt: Instant?,
    val minGapMin: Int,
) {
    val done: Int get() = sets.size
    val isFulfilled: Boolean get() = target.isFulfilled(done)
    val isTargetReached: Boolean get() = target.isReached(done)
    val isSkipped: Boolean get() = status == ItemStatus.SKIPPED_TODAY || status == ItemStatus.DROPPED
}

/** Übersicht aller GtG-Übungen eines Tages. */
data class GtgDayOverview(
    val date: LocalDate,
    val program: DayProgram,
    val exercises: List<GtgExerciseState>,
    val settings: Settings,
)

/**
 * Kombiniert Tagesprogramm, Übungen, Stufen, Sätze und Max-Tests zur GtG-Übersicht eines Tages.
 * Übungen erscheinen nur, wenn der effektive Tagestyp verteilte Sätze vorsieht (/PF5310/, /LE335/).
 */
class ObserveGtgDayUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
    private val exerciseRepo: ExerciseRepository,
    private val gtgRepo: GtgRepository,
    private val maxTestRepo: MaxTestRepository,
) {
    operator fun invoke(date: LocalDate): Flow<GtgDayOverview> = combine(
        observeContext(date, date),
        exerciseRepo.observeStages(),
        // Vortag mitladen, damit der Mindestabstand auch über Mitternacht korrekt ist.
        gtgRepo.observeSets(date.minusDays(1), date),
        maxTestRepo.observeMaxTests(),
    ) { ctx, stages, sets, maxTests -> assemble(ctx, date, stages, sets, maxTests) }

    companion object {
        fun assemble(
            ctx: PlanContext,
            date: LocalDate,
            stages: List<ExerciseStage>,
            sets: List<GtgSet>,
            maxTests: List<MaxTest>,
        ): GtgDayOverview {
            val program = ctx.program(date)
            val gtgBlock = program.gtg
            val minGap = ctx.settings[SettingsCatalog.gtgMinGapMin]
            val states = gtgBlock?.items.orEmpty().mapNotNull { item ->
                val ex = ctx.exercise(item.exerciseId) ?: return@mapNotNull null
                val own = sets.filter { it.exerciseId == ex.id }
                GtgExerciseState(
                    exercise = ex,
                    stage = stages.firstOrNull { it.id == ex.currentStageId },
                    setSize = SetSizeCalculator.resolve(ex, maxTests, ctx.settings),
                    target = item.target,
                    sets = own.filter { it.date == date }.sortedBy { it.performedAt },
                    status = item.status,
                    lastSetAt = own.maxOfOrNull { it.performedAt },
                    minGapMin = minGap,
                )
            }
            return GtgDayOverview(date, program, states, ctx.settings)
        }
    }
}

/** Ergebnis des Abhakens. */
data class LogGtgResult(val set: GtgSet, val belowMinGap: Boolean, val doneToday: Int)

/**
 * /PF5320/ Abhaken: legt `gtg_set` mit `planned_reps = Satzgröße` und `actual_reps` (Standard = Satzgröße) an.
 * Liegt der Satz < /LE330/ nach dem letzten Satz derselben Übung, wird `below_min_gap = 1` gesetzt (Satz zählt).
 * Datum = lokales Datum des Zeitpunkts (/PF5910/). Erfüllt /LF250/, /LF260/, /LF290/.
 */
class LogGtgSetUseCase @Inject constructor(
    private val gtgRepo: GtgRepository,
    private val exerciseRepo: ExerciseRepository,
    private val maxTestRepo: MaxTestRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(exerciseId: String, actualReps: Int? = null, source: SetSource = SetSource.APP): LogGtgResult? {
        val exercise = exerciseRepo.getExercise(exerciseId) ?: return null
        val stageId = exercise.currentStageId ?: return null
        val settings = settingsRepo.current()
        val setSize = SetSizeCalculator.resolve(exercise, maxTestRepo.observeMaxTests().first(), settings)
        val now = clock.now()
        val today = clock.today()
        val last = gtgRepo.lastSet(exerciseId)?.performedAt
        val below = MinGapPolicy.isBelowMinGap(last, now, settings[SettingsCatalog.gtgMinGapMin])
        val reps = (actualReps ?: setSize.value).coerceIn(0, 500)
        val set = GtgSet(
            id = Ids.newId(),
            date = today,
            performedAt = now,
            zoneId = clock.zone().id,
            exerciseId = exerciseId,
            stageId = stageId,
            plannedReps = setSize.value,
            actualReps = reps,
            belowMinGap = below,
            source = source,
        )
        gtgRepo.insert(set)
        val doneToday = gtgRepo.observeSets(today, today).first().count { it.exerciseId == exerciseId }
        bus.emit(DomainEvent.GtgSetLogged(exerciseId, today))
        return LogGtgResult(set, below, doneToday)
    }
}

/** /PF5320/ /PF4170/ Rückgängig: Satz löschen (nur innerhalb des Tages). */
class DeleteGtgSetUseCase @Inject constructor(
    private val gtgRepo: GtgRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(setId: String): Boolean {
        val set = gtgRepo.getSet(setId) ?: return false
        if (!MinGapPolicy.canUndo(set, clock.today())) return false
        gtgRepo.delete(setId)
        bus.emit(DomainEvent.GtgSetDeleted(set.exerciseId, set.date))
        return true
    }
}

/** /PF5320/ „Heute auslassen" je Übung bzw. wieder aufnehmen. */
class SkipGtgTodayUseCase @Inject constructor(
    private val setItemStatus: SetItemStatusUseCase,
    private val clock: AppClock,
) {
    suspend operator fun invoke(exerciseId: String, skip: Boolean) {
        setItemStatus(clock.today(), ItemKeys.gtg(exerciseId), if (skip) ItemStatus.SKIPPED_TODAY else ItemStatus.OPEN)
    }
}

// ============================================================================================
// Max-Test (/PF5210/, /PF5230/) und Progression (/PF5560/, /PF5250/)
// ============================================================================================

data class MaxTestResult(
    val test: MaxTest,
    /** Berechnete Satzgröße aus diesem Test. */
    val computedSetSize: Int,
    /** Bestehende manuelle Überschreibung (bleibt erhalten, /PF5220/). */
    val override: Int?,
    val suggestion: StageSuggestion,
)

/**
 * /PF5230/ Max-Test speichern: erzeugt `max_test` mit berechneter Satzgröße und erfüllt offene
 * `max_test_request` der Übung; danach Progressions-Vorschlag (/PF5560/). Erfüllt /LF170/, /LF220/, /LZ020/.
 */
class RecordMaxTestUseCase @Inject constructor(
    private val maxTestRepo: MaxTestRepository,
    private val exerciseRepo: ExerciseRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(
        exerciseId: String,
        stageId: String,
        cleanReps: Int,
        inputMode: InputMode,
        reason: MaxTestReason = MaxTestReason.MANUAL,
    ): MaxTestResult? {
        val exercise = exerciseRepo.getExercise(exerciseId) ?: return null
        val reps = cleanReps.coerceIn(0, MAX_REPS)
        val settings = settingsRepo.current()
        val computed = SetSizeCalculator.compute(reps, settings)
        val openRequest = maxTestRepo.openRequests(exerciseId).firstOrNull()
        val test = MaxTest(
            id = Ids.newId(),
            exerciseId = exerciseId,
            stageId = stageId,
            date = clock.today(),
            performedAt = clock.now(),
            zoneId = clock.zone().id,
            cleanReps = reps,
            percentUsed = settings[SettingsCatalog.setSizePercent],
            roundingUsed = settings[SettingsCatalog.setSizeRounding].name,
            computedSetSize = computed,
            reason = openRequest?.reason ?: reason,
            inputMode = inputMode,
            requestId = openRequest?.id,
        )
        maxTestRepo.recordTest(test)
        val suggestion = ProgressionPolicy.suggest(
            exerciseRepo.getStages(exerciseId),
            stageId,
            reps,
            settings[SettingsCatalog.progressionUpThreshold],
            settings[SettingsCatalog.progressionDownThreshold],
        )
        bus.emit(DomainEvent.MaxTestRecorded(exerciseId))
        return MaxTestResult(test, computed, exercise.setSizeOverride, suggestion)
    }

    companion object {
        const val MAX_REPS = 500
    }
}

/**
 * /PF5560/ Stufenwechsel: setzt `current_stage_id`, schreibt `progression_change` und löst /PF5250/ aus
 * (bei /LE250/ = ein: `max_test_request STAGE_CHANGE`, Rückgabe `askForMaxTest = true` für den Dialog).
 * Erfüllt /LF408/, /LF210/, /LE710/, /LE250/.
 */
class ChangeStageUseCase @Inject constructor(
    private val exerciseRepo: ExerciseRepository,
    private val maxTestRepo: MaxTestRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    data class Result(val newStage: ExerciseStage, val askForMaxTest: Boolean)

    suspend fun step(exerciseId: String, direction: StageDirection, reason: ProgressionReason = ProgressionReason.MANUAL): Result? {
        val exercise = exerciseRepo.getExercise(exerciseId) ?: return null
        val target = ProgressionPolicy.neighbor(exerciseRepo.getStages(exerciseId), exercise.currentStageId, direction) ?: return null
        return invoke(exerciseId, target.id, reason)
    }

    suspend operator fun invoke(exerciseId: String, newStageId: String, reason: ProgressionReason = ProgressionReason.MANUAL): Result? {
        val exercise = exerciseRepo.getExercise(exerciseId) ?: return null
        val stage = exerciseRepo.getStages(exerciseId).firstOrNull { it.id == newStageId } ?: return null
        if (exercise.currentStageId == newStageId) return Result(stage, false)
        exerciseRepo.changeStage(
            ProgressionChange(
                id = Ids.newId(),
                exerciseId = exerciseId,
                oldStageId = exercise.currentStageId,
                newStageId = newStageId,
                date = clock.today(),
                changedAt = clock.now(),
                reason = reason,
            ),
        )
        val ask = settingsRepo.current()[SettingsCatalog.maxTestOnStageChange]
        if (ask && maxTestRepo.openRequests(exerciseId).none { it.reason == MaxTestReason.STAGE_CHANGE }) {
            maxTestRepo.addRequest(
                MaxTestRequest(
                    id = Ids.newId(),
                    exerciseId = exerciseId,
                    reason = MaxTestReason.STAGE_CHANGE,
                    createdDate = clock.today(),
                    fulfilledByTestId = null,
                    dismissedAt = null,
                ),
            )
        }
        bus.emit(DomainEvent.StageChanged(exerciseId))
        return Result(stage, ask)
    }
}

/** /PF5220/ Manuelle Satzgröße (1–100) setzen bzw. auf „berechnet" zurücksetzen (null). /LE260/ */
class SetSetSizeOverrideUseCase @Inject constructor(
    private val exerciseRepo: ExerciseRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(exerciseId: String, value: Int?): Boolean {
        if (value != null && value !in 1..100) return false
        exerciseRepo.setSetSizeOverride(exerciseId, value, clock.now())
        bus.emit(DomainEvent.ExercisesChanged)
        return true
    }
}

/** /LE310/ GtG je Übung ein/aus (nur `gtg_capable`). */
class SetGtgEnabledUseCase @Inject constructor(
    private val exerciseRepo: ExerciseRepository,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(exerciseId: String, enabled: Boolean): Boolean {
        val ex = exerciseRepo.getExercise(exerciseId) ?: return false
        if (!ex.gtgCapable) return false
        exerciseRepo.setGtgEnabled(exerciseId, enabled)
        bus.emit(DomainEvent.ExercisesChanged)
        return true
    }
}
