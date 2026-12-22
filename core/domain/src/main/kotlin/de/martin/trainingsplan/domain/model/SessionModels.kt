package de.martin.trainingsplan.domain.model

import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.PullVariant
import java.time.Instant
import java.time.LocalDate

/*
 * /PF4180/–/PF4210/, /PF4360/ Modelle der geführten Einheiten (M4). Jeder Schritt wird sofort gespeichert
 * (/PF3060/); der Zustand wird aus diesen Zeilen rekonstruiert. Dichteblock-Status „FINISHED" (/PF5470/)
 * wird als SessionStatus.COMPLETED gespeichert.
 */

// ------------------------------------------------------------------ Schock /PF4200/
enum class ShockSetEnd { EXPLOSIVENESS_LOST, TARGET_REACHED, MANUAL }

data class ShockSet(
    val id: String,
    val sessionId: String,
    val idx: Int,
    val reps: Int,
    val endedBy: ShockSetEnd,
    val restActualS: Int?,
    val completedAt: Instant,
)

data class ShockSession(
    val id: String,
    val date: LocalDate,
    val exerciseId: String,
    val stageId: String,
    val easing: String?,
    val setsPlanned: Int,
    val repsTarget: Int,
    val restS: Int,
    val startedAt: Instant,
    val endedAt: Instant?,
    val zoneId: String,
    val status: SessionStatus,
    val sets: List<ShockSet> = emptyList(),
)

// ------------------------------------------------------------------ Leitern /PF4180/
enum class LadderStatus { OPEN, RUNNING, DONE, ENDED_EARLY }

data class LadderRung(
    val id: String,
    val ladderId: String,
    val rung: Int,
    val repsTarget: Int,
    val repsDone: Int,
    val completedAt: Instant,
)

data class Ladder(
    val id: String,
    val movementId: String,
    val ladderIndex: Int,
    val topRungTarget: Int,
    val status: LadderStatus,
    val rungs: List<LadderRung> = emptyList(),
) {
    val isFinished: Boolean get() = status == LadderStatus.DONE || status == LadderStatus.ENDED_EARLY
    val lastRung: Int get() = rungs.maxOfOrNull { it.rung } ?: 0
    val repsDone: Int get() = rungs.sumOf { it.repsDone }
}

data class LadderReduction(
    val id: String,
    val movementId: String,
    val ladderIndex: Int,
    val atRung: Int,
    val oldTop: Int,
    val newTop: Int,
    val appliedToRest: Boolean,
    val createdAt: Instant,
)

data class LadderMovement(
    val id: String,
    val sessionId: String,
    val movement: Movement,
    val exerciseId: String,
    val stageId: String,
    val pullVariant: PullVariant?,
    val topRungPlanned: Int,
    val laddersPlanned: Int,
    val ladders: List<Ladder> = emptyList(),
    val reductions: List<LadderReduction> = emptyList(),
)

data class LadderSession(
    val id: String,
    val date: LocalDate,
    val startedAt: Instant,
    val endedAt: Instant?,
    val zoneId: String,
    val orderMode: LadderOrder,
    val status: SessionStatus,
    val rir: Int?,
    val movements: List<LadderMovement> = emptyList(),
)

// ------------------------------------------------------------------ Dichteblock /PF4190/
data class DensitySet(
    val id: String,
    val blockId: String,
    val idx: Int,
    val elapsedMs: Long,
    val at: Instant,
    val counts: Boolean,
    val afterEnd: Boolean,
)

data class DensityBlock(
    val id: String,
    val date: LocalDate,
    val exerciseId: String,
    val stageId: String,
    val setSize: Int,
    val perSide: Boolean,
    val durationPlannedS: Int,
    val durationActualS: Int?,
    val startedAt: Instant?,
    val endedAt: Instant?,
    val zoneId: String,
    val status: SessionStatus,
    val tempoEnabled: Boolean,
    val validSets: Int,
    val prevBlockId: String?,
    val prevValidSets: Int?,
    val rir: Int?,
    val sets: List<DensitySet> = emptyList(),
)

// ------------------------------------------------------------------ BSS /PF4210/
enum class Side { LEFT, RIGHT }

/** Ein abgehakter Satz eines freien Satzblocks. */
data class SetLog(val id: String, val date: LocalDate, val itemKey: String, val exerciseId: String, val idx: Int, val reps: Int, val completedAt: Instant)

data class BssSet(val id: String, val sessionId: String, val side: Side, val idx: Int, val reps: Int, val completedAt: Instant)

data class BssSession(
    val id: String,
    val date: LocalDate,
    val stageId: String,
    val setsPlanned: Int,
    val repsTarget: Int?,
    val rir: Int?,
    val status: SessionStatus,
    val startedAt: Instant,
    val endedAt: Instant?,
    val sets: List<BssSet> = emptyList(),
)

// ------------------------------------------------------------------ Selbsteinschätzung /PF4220/
enum class AssessmentRef { LADDER, DENSITY, GTG, SHOCK, BSS }

// ------------------------------------------------------------------ Timer /PF4360/
enum class TimerKind { DENSITY, LADDER_REST, SHOCK_REST, STOPWATCH, SET_REST }
enum class TimerRunState { RUNNING, PAUSED, FINISHED, CANCELLED }

/**
 * /PF4360/ /PF2250/ Timer-Zustand. Laufzeit über `elapsedRealtime` (monoton), zusätzlich Wanduhr-Ende und
 * Boot-Zähler für die Wiederherstellung nach Neustart.
 */
data class TimerState(
    val id: String,
    val kind: TimerKind,
    val refId: String,
    val startedAt: Instant,
    val startedElapsed: Long,
    val bootCount: Int,
    val durationMs: Long?,
    val endsAt: Instant?,
    val pausedElapsed: Long?,
    val pausedTotalMs: Long,
    val state: TimerRunState,
) {
    val isActive: Boolean get() = state == TimerRunState.RUNNING || state == TimerRunState.PAUSED

    /** Verstrichene Zeit ohne Pausen. */
    fun elapsedMs(nowElapsed: Long): Long = ((pausedElapsed ?: nowElapsed) - startedElapsed - pausedTotalMs).coerceAtLeast(0)

    fun remainingMs(nowElapsed: Long): Long? = durationMs?.let { (it - elapsedMs(nowElapsed)).coerceAtLeast(0) }
}
