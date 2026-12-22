package de.martin.trainingsplan.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/**
 * Domänenmodelle für M0–M2 (Kap. 4.2). Weitere Modelle (Leiter, Dichteblock, Schock, BSS,
 * Fremdeinheiten, Warnungen) in SessionModels.kt bzw. ActivityModels.kt.
 */

/** /PF4110/ */
data class UserProfile(
    val displayName: String?,
    val programStartDate: LocalDate,
    val onboardingCompletedAt: Instant?,
    val disclaimerAcceptedAt: Instant?,
)

/** /PF4120/ Tagesbelegung einer Wochenvorlage. */
data class TemplateDay(
    val dayOfWeek: DayOfWeek,
    val dayType: DayType,
    val shockExerciseId: String? = null,
    val densityMode: DensityMode = DensityMode.NONE,
    val densityExerciseId: String? = null,
    val densityAltExerciseId: String? = null,
)

/** /PF4120/ Wochenvorlage, gültig ab `validFrom`. */
data class WeekTemplate(
    val id: String,
    val validFrom: LocalDate,
    val days: Map<DayOfWeek, TemplateDay>,
) {
    fun day(dow: DayOfWeek): TemplateDay = days[dow] ?: TemplateDay(dow, DayType.REST)
}

/** /PF4140/ */
data class Exercise(
    val id: String,
    val builtinKey: String?,
    val name: String,
    val movement: Movement,
    val currentStageId: String?,
    val active: Boolean,
    val gtgCapable: Boolean,
    val gtgEnabled: Boolean,
    val densityCapable: Boolean,
    val setSizeOverride: Int?,
    val sortOrder: Int,
    val isBuiltin: Boolean,
)

/** /PF4140/ */
data class ExerciseStage(
    val id: String,
    val exerciseId: String,
    val orderIndex: Int,
    val name: String,
    val shortDescription: String,
    val techniqueNotes: String,
    val unilateral: Boolean,
    val builtinKey: String?,
    val active: Boolean,
)

/** /PF4150/ */
data class MaxTest(
    val id: String,
    val exerciseId: String,
    val stageId: String,
    val date: LocalDate,
    val performedAt: Instant,
    val zoneId: String,
    val cleanReps: Int,
    val percentUsed: Int,
    val roundingUsed: String,
    val computedSetSize: Int,
    val reason: MaxTestReason,
    val inputMode: InputMode,
    val requestId: String?,
)

/** /PF4150/ Offene Max-Test-Anforderung. */
data class MaxTestRequest(
    val id: String,
    val exerciseId: String,
    val reason: MaxTestReason,
    val createdDate: LocalDate,
    val fulfilledByTestId: String?,
    val dismissedAt: Instant?,
) {
    val isOpen: Boolean get() = fulfilledByTestId == null && dismissedAt == null
}

/** /PF4170/ */
data class GtgSet(
    val id: String,
    val date: LocalDate,
    val performedAt: Instant,
    val zoneId: String,
    val exerciseId: String,
    val stageId: String,
    val plannedReps: Int,
    val actualReps: Int,
    val belowMinGap: Boolean,
    val source: SetSource,
    val rir: Int? = null,
)

/** /PF4160/ */
data class TrainingDay(
    val date: LocalDate,
    val weekStart: LocalDate,
    val plannedType: DayType,
    val effectiveType: DayType?,
    val isDeload: Boolean,
    val paused: Boolean,
    val volumeFactorPct: Int,
    val note: String?,
    val completion: Double?,
)

/** /PF4160/ */
data class DayItemStatus(
    val date: LocalDate,
    val itemKey: String,
    val status: ItemStatus,
    val snoozedUntil: Instant? = null,
    val overrideExerciseId: String? = null,
    val volumePct: Int? = null,
)

/** /PF4340/ */
data class DayAdjustment(
    val id: String,
    val date: LocalDate,
    val originalType: DayType,
    val newType: DayType,
    val cause: AdjustmentCause,
    val triggerRef: String?,
    val swapGroupId: String?,
    val mode: AdjustmentMode,
    val undone: Boolean,
    val superseded: Boolean,
    val createdAt: Instant,
) {
    /** /PF5110/ „Aktiv" = undone = 0 ∧ superseded = 0 ∧ mode = APPLIED. */
    val isActive: Boolean get() = !undone && !superseded && mode == AdjustmentMode.APPLIED
}

/** /PF4330/ */
data class Pause(
    val id: String,
    val kind: PauseKind,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val volumeFactorPct: Int?,
    val countersMode: String,
    val reasonCategory: PauseReason = PauseReason.OTHER,
    val reason: String? = null,
    val origin: PauseOrigin = PauseOrigin.USER,
    val reentryDecision: ReentryDecision? = null,
    val reentryOf: String? = null,
    val startedAt: Instant? = null,
) {
    fun activeOn(date: LocalDate): Boolean = !date.isBefore(startDate) && (endDate == null || !date.isAfter(endDate))

    /** Pausenlänge `L = end − start + 1` (/PF5820/), null solange unbefristet. */
    val lengthDays: Long? get() = endDate?.let { java.time.temporal.ChronoUnit.DAYS.between(startDate, it) + 1 }
}

/** /PF4240/ */
data class ProgressionChange(
    val id: String,
    val exerciseId: String,
    val oldStageId: String?,
    val newStageId: String,
    val date: LocalDate,
    val changedAt: Instant,
    val reason: ProgressionReason,
)

/** /PF4130/ (Grundlage; Ausnahmen/Sperrintervalle in M3). */
data class FixedAppointment(
    val id: String,
    val name: String,
    val active: Boolean,
    val daysMask: Int,
    val startMin: Int,
    val endMin: Int,
    val bufferBeforeMin: Int,
    val bufferAfterMin: Int,
) {
    fun occursOn(dow: DayOfWeek): Boolean = active && (daysMask and (1 shl (dow.value - 1))) != 0
}

/** Item-Schlüssel für day_item_status (/PF4160/). */
object ItemKeys {
    const val SHOCK = "SHOCK"
    const val LADDER = "LADDER"
    const val BSS = "BSS"
    const val DENSITY = "DENSITY"
    const val TECH_CHECK = "TECH_CHECK"
    fun gtg(exerciseId: String) = "GTG:$exerciseId"
    fun sets(exerciseId: String, sets: Int, reps: Int) = "SET:$exerciseId:${sets}x$reps"
}
