package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.density.DensityComparison
import de.martin.trainingsplan.domain.density.DensityEngine
import de.martin.trainingsplan.domain.ladder.LadderEngine
import de.martin.trainingsplan.domain.model.AssessmentRef
import de.martin.trainingsplan.domain.model.BssSession
import de.martin.trainingsplan.domain.model.BssSet
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.DensitySet
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.Ladder
import de.martin.trainingsplan.domain.model.LadderMovement
import de.martin.trainingsplan.domain.model.LadderReduction
import de.martin.trainingsplan.domain.model.LadderRung
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.LadderStatus
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSet
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.model.Side
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.repo.TrainingHistoryRepository
import de.martin.trainingsplan.domain.settings.PullVariant
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.shock.DepthJumpUnlock
import de.martin.trainingsplan.domain.shock.ShockEngine
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** Gemeinsame Schreibschritte der geführten Einheiten: Blockstatus DONE, Reserve (/PF5660/), Ereignis. */
class SessionSupport @Inject constructor(
    private val planRepo: PlanRepository,
    private val sessionRepo: SessionRepository,
    private val settingsRepo: SettingsRepository,
    private val bus: DomainEventBus,
) {
    suspend fun markDone(date: LocalDate, itemKey: String) {
        val existing = planRepo.getItemStatus(date, itemKey)
        planRepo.setItemStatus((existing ?: DayItemStatus(date, itemKey, ItemStatus.DONE)).copy(status = ItemStatus.DONE))
    }

    suspend fun rirEnabled(): Boolean = settingsRepo.current()[SettingsCatalog.rirAsk]

    suspend fun saveRir(date: LocalDate, at: Instant, rir: Int?, ref: AssessmentRef, refId: String) {
        if (rir != null) sessionRepo.addSessionRir(date, at, rir.coerceIn(0, 5), ref, refId)
    }

    fun changed(date: LocalDate) = bus.emit(DomainEvent.SessionChanged(date))
}

/** Laufende Einheit eines Tages (Leiste „Einheit fortsetzen", /PF3060/). */
data class RunningSession(val itemKey: String, val id: String)

class ObserveRunningSessionsUseCase @Inject constructor(private val repo: SessionRepository) {
    operator fun invoke(date: LocalDate): Flow<List<RunningSession>> = combine(
        repo.observeShock(date), repo.observeLadder(date), repo.observeDensity(date), repo.observeBss(date),
    ) { s, l, d, b ->
        s.filter { it.status == SessionStatus.RUNNING }.map { RunningSession(ItemKeys.SHOCK, it.id) } +
            l.filter { it.status == SessionStatus.RUNNING }.map { RunningSession(ItemKeys.LADDER, it.id) } +
            d.filter { it.status == SessionStatus.RUNNING && it.startedAt != null }.map { RunningSession(ItemKeys.DENSITY, it.id) } +
            b.filter { it.status == SessionStatus.RUNNING && it.sets.isNotEmpty() }.map { RunningSession(ItemKeys.BSS, it.id) }
    }
}

// =============================================================================================== Schock

/** Wochenzählung und Hinweise vor dem Schock-Start (/PF5520/). */
data class ShockWeekInfo(val weeklyCount: Int, val maxPerWeek: Int, val laddersStartedToday: Boolean) {
    val exceedsLimit: Boolean get() = ShockEngine.exceedsLimit(weeklyCount, maxPerWeek)
}

/** /PF5530/ Freischaltstand Niedersprung. */
data class DepthJumpInfo(val foundationWeeks: Int, val requiredWeeks: Int, val unlocked: Boolean, val manual: Boolean)

/**
 * /PF5510/ /PF5520/ /PF5530/ Schockmethode: Start, Satz, Abschluss, Abbruch, Wochenzählung, Niedersprung.
 * Erfüllt /LF380/–/LF392/.
 */
class ShockUseCases @Inject constructor(
    private val sessionRepo: SessionRepository,
    private val exerciseRepo: ExerciseRepository,
    private val settingsRepo: SettingsRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val historyRepo: TrainingHistoryRepository,
    private val profileRepo: ProfileRepository,
    private val support: SessionSupport,
    private val clock: AppClock,
) {
    fun observe(date: LocalDate): Flow<List<ShockSession>> = sessionRepo.observeShock(date)

    suspend fun weekInfo(date: LocalDate): ShockWeekInfo {
        val ctx0 = observeContext.snapshot(date, date)
        val ws = ctx0.weekCalc.weekStart(date)
        val we = ws.plusDays(6)
        val ctx = observeContext.snapshot(ws, we)
        val sessions = sessionRepo.observeShockBetween(ws, we).first()
        val doneToday = sessions.any { it.date == date && it.sets.isNotEmpty() }
        val planned = generateSequence(date) { it.plusDays(1) }.takeWhile { !it.isAfter(we) }.count { d ->
            val shock = ctx.program(d).blocks.filterIsInstance<ProgramBlock.Shock>().firstOrNull()
            shock != null && shock.status != ItemStatus.DROPPED && shock.status != ItemStatus.DONE && !(d == date && doneToday)
        }
        val ladders = sessionRepo.observeLadder(date).first().any { s -> s.movements.any { m -> m.ladders.any { it.rungs.isNotEmpty() } } }
        return ShockWeekInfo(ShockEngine.weeklyCount(sessions, planned), ctx.settings[SettingsCatalog.shockMaxPerWeek], ladders)
    }

    fun observeDepthJump(): Flow<DepthJumpInfo> = combine(
        observeContext(clock.today(), clock.today()), historyRepo.observeActiveDates(), profileRepo.observe(),
    ) { ctx, active, _ ->
        val weeks = DepthJumpUnlock.foundationWeeks(ctx.programStart, clock.today(), ctx.weekCalc, active, ctx::isCountedWeek)
        val required = ctx.settings[SettingsCatalog.shockDepthJumpUnlockWeeks]
        val manual = ctx.settings[SettingsCatalog.shockDepthJumpManualUnlockAt] != null
        DepthJumpInfo(weeks, required, DepthJumpUnlock.isUnlocked(weeks, required, ctx.settings[SettingsCatalog.shockDepthJumpManualUnlockAt]?.let(Instant::ofEpochMilli)), manual)
    }

    /** Manuelle Freischaltung nach Bestätigung (/PF5530/). */
    suspend fun unlockDepthJumpManually() {
        settingsRepo.set(SettingsCatalog.shockDepthJumpManualUnlockAt, clock.now().toEpochMilli())
    }

    suspend fun start(date: LocalDate, exerciseId: String, block: ProgramBlock.Shock): ShockSession? {
        val ex = exerciseRepo.getExercise(exerciseId) ?: return null
        val stage = ex.currentStageId ?: return null
        val easing = if (ex.builtinKey == "explosive_pushup") settingsRepo.current()[SettingsCatalog.shockExplosivePushupEasing].name else null
        val s = ShockSession(
            Ids.newId(), date, exerciseId, stage, easing, block.sets, block.reps, block.restSec,
            clock.now(), null, clock.zone().id, SessionStatus.RUNNING,
        )
        sessionRepo.saveShockSession(s)
        support.changed(date)
        return s
    }

    private val mutex = Mutex()

    suspend fun completeSet(stale: ShockSession, reps: Int, endedBy: ShockSetEnd, restActualS: Int?) = mutex.withLock {
        val session = sessionRepo.observeShock(stale.date).first().firstOrNull { it.id == stale.id } ?: stale
        if (session.sets.size >= session.setsPlanned) return@withLock
        sessionRepo.addShockSet(
            ShockSet(Ids.newId(), session.id, session.sets.size + 1, reps.coerceIn(0, 100), endedBy, restActualS, clock.now()),
        )
        support.changed(session.date)
    }

    suspend fun finish(session: ShockSession, rir: Int?) {
        sessionRepo.saveShockSession(session.copy(status = SessionStatus.COMPLETED, endedAt = clock.now(), sets = emptyList()))
        support.markDone(session.date, ItemKeys.SHOCK)
        support.saveRir(session.date, clock.now(), rir, AssessmentRef.SHOCK, session.id)
        support.changed(session.date)
    }

    suspend fun abort(session: ShockSession) {
        sessionRepo.saveShockSession(session.copy(status = SessionStatus.ABORTED, endedAt = clock.now(), sets = emptyList()))
        support.changed(session.date)
    }
}

// =============================================================================================== Leitern

/** Vorwochenwerte je Bewegung (/PF5440/). */
data class LadderMovementSummary(
    val movement: Movement,
    val reps: Int,
    val ladders: Int,
    val topReached: Int,
    val stageId: String,
    val pullVariant: PullVariant?,
)

data class LadderComparison(val date: LocalDate, val movements: List<LadderMovementSummary>)

/** Ergebnis von „Sprosse erledigt": Pause in Sekunden (null = Einheit fertig bzw. keine Pause). */
data class RungResult(val restSec: Int?, val ladderEnded: Boolean, val sessionDone: Boolean)

/**
 * /PF5410/–/PF5440/ Leitern: Einheit anlegen, Sprosse erledigt (inkl. „weniger geschafft"), Reduktion,
 * Abschluss/Abbruch, Vorwochenvergleich. Erfüllt /LF320/–/LF355/.
 */
class LadderUseCases @Inject constructor(
    private val sessionRepo: SessionRepository,
    private val exerciseRepo: ExerciseRepository,
    private val settingsRepo: SettingsRepository,
    private val support: SessionSupport,
    private val clock: AppClock,
) {
    fun observe(date: LocalDate): Flow<List<LadderSession>> = sessionRepo.observeLadder(date)

    suspend fun comparison(weekStart: LocalDate): LadderComparison? {
        val prev = sessionRepo.latestCompletedLadderBefore(weekStart) ?: return null
        return LadderComparison(
            prev.date,
            prev.movements.map { m ->
                LadderMovementSummary(m.movement, LadderEngine.repsOf(m), m.ladders.count { it.rungs.isNotEmpty() }, LadderEngine.topReached(m), m.stageId, m.pullVariant)
            },
        )
    }

    suspend fun start(date: LocalDate, block: ProgramBlock.Ladder, order: de.martin.trainingsplan.domain.settings.LadderOrder): LadderSession? {
        val s = settingsRepo.current()
        val push = exerciseRepo.getExercise(PUSH_ID) ?: return null
        val pushStage = push.currentStageId ?: return null
        val variant = s[SettingsCatalog.ladderPullVariant]
        val pullKey = if (variant == PullVariant.PULLUP) "pull.pullup" else "pull.row"
        val pullStage = exerciseRepo.getStages(PULL_ID).firstOrNull { it.builtinKey == pullKey }?.id
            ?: exerciseRepo.getExercise(PULL_ID)?.currentStageId ?: return null
        val sessionId = Ids.newId()
        fun movement(mv: Movement, exId: String, stageId: String, top: Int, pv: PullVariant?): LadderMovement {
            val mid = Ids.newId()
            return LadderMovement(
                mid, sessionId, mv, exId, stageId, pv, top, block.ladderCount,
                (1..block.ladderCount).map { Ladder(Ids.newId(), mid, it, top, LadderStatus.OPEN) },
            )
        }
        val session = LadderSession(
            sessionId, date, clock.now(), null, clock.zone().id, order, SessionStatus.RUNNING, null,
            listOf(
                movement(Movement.PUSH, PUSH_ID, pushStage, block.pushTopRung, null),
                movement(Movement.PULL, PULL_ID, pullStage, block.pullTopRung, variant),
            ),
        )
        sessionRepo.createLadderSession(session)
        support.changed(date)
        return session
    }

    private val mutex = Mutex()

    private suspend fun fresh(s: LadderSession) = sessionRepo.observeLadder(s.date).first().firstOrNull { it.id == s.id } ?: s

    /** „Sprosse erledigt" bzw. „weniger geschafft" (`repsDone < Ziel`). */
    suspend fun completeRung(stale: LadderSession, repsDone: Int? = null): RungResult? = mutex.withLock {
        val session = fresh(stale)
        val pos = LadderEngine.current(session) ?: return null
        sessionRepo.addRung(LadderRung(Ids.newId(), pos.ladder.id, pos.rung, pos.rung, (repsDone ?: pos.rung).coerceIn(0, pos.rung), clock.now()))
        val ended = pos.rung >= pos.ladder.topRungTarget
        sessionRepo.updateLadder(pos.ladder.copy(status = if (ended) LadderStatus.DONE else LadderStatus.RUNNING, rungs = emptyList()))
        val hasNext = !ended || LadderEngine.ordered(session).any { (_, l) -> l.id != pos.ladder.id && !l.isFinished }
        support.changed(session.date)
        return RungResult(LadderEngine.restAfter(pos.rung, pos.ladder.topRungTarget, ended, hasNext, settingsRepo.current()), ended, !hasNext)
    }

    /**
     * /PF5430/ Oberste Sprosse reduzieren. Liefert das Ergebnis; bei `endsLadder` muss die UI anschließend
     * [endLadderEarly] mit den sauberen Wdh. aufrufen. `applyToRest` nach /LE460/ (ALWAYS/NEVER bzw. Dialog).
     */
    suspend fun reduce(stale: LadderSession, applyToRest: Boolean): de.martin.trainingsplan.domain.ladder.ReductionResult? = mutex.withLock {
        val session = fresh(stale)
        val pos = LadderEngine.current(session) ?: return null
        val res = LadderEngine.reduce(pos.ladder.topRungTarget, pos.rung)
        sessionRepo.addReduction(
            LadderReduction(Ids.newId(), pos.movement.id, pos.ladder.ladderIndex, pos.rung, pos.ladder.topRungTarget, res.newTop, applyToRest, clock.now()),
        )
        if (!res.endsLadder) sessionRepo.updateLadder(pos.ladder.copy(topRungTarget = res.newTop, rungs = emptyList()))
        if (applyToRest) {
            pos.movement.ladders.filter { it.id != pos.ladder.id && !it.isFinished && it.rungs.isEmpty() && it.topRungTarget > res.newTop }
                .forEach { sessionRepo.updateLadder(it.copy(topRungTarget = res.newTop, rungs = emptyList())) }
        }
        support.changed(session.date)
        return res
    }

    /** Leiter endet nach Reduktion (ENDED_EARLY); laufende Sprosse mit den sauberen Wdh. Danach Pause P_top. */
    suspend fun endLadderEarly(stale: LadderSession, newTop: Int, cleanReps: Int): RungResult? = mutex.withLock {
        val session = fresh(stale)
        val pos = LadderEngine.current(session) ?: return null
        sessionRepo.addRung(LadderRung(Ids.newId(), pos.ladder.id, pos.rung, pos.rung, cleanReps.coerceIn(0, pos.rung), clock.now()))
        sessionRepo.updateLadder(pos.ladder.copy(status = LadderStatus.ENDED_EARLY, topRungTarget = newTop, rungs = emptyList()))
        val hasNext = LadderEngine.ordered(session).any { (_, l) -> l.id != pos.ladder.id && !l.isFinished }
        support.changed(session.date)
        return RungResult(LadderEngine.restAfter(pos.rung, newTop, true, hasNext, settingsRepo.current()), true, !hasNext)
    }

    suspend fun finish(session: LadderSession, rir: Int?) {
        sessionRepo.updateLadderSession(session.id, SessionStatus.COMPLETED, clock.now(), rir)
        support.markDone(session.date, ItemKeys.LADDER)
        support.saveRir(session.date, clock.now(), rir, AssessmentRef.LADDER, session.id)
        support.changed(session.date)
    }

    suspend fun abort(session: LadderSession) {
        sessionRepo.updateLadderSession(session.id, SessionStatus.ABORTED, clock.now(), null)
        support.changed(session.date)
    }

    companion object {
        const val PUSH_ID = "ex-push"
        const val PULL_ID = "ex-pull"
    }
}

// =============================================================================================== Dichteblock

/**
 * /PF5460/–/PF5480/ Dichteblock: Vorbereitung (Satzgröße änderbar), Start mit Vergleichswert-Momentaufnahme,
 * Tipps, „zählt nicht", Rückgängig, Abschluss/Abbruch. Erfüllt /LF360/–/LF368/.
 */
class DensityUseCases @Inject constructor(
    private val sessionRepo: SessionRepository,
    private val exerciseRepo: ExerciseRepository,
    private val maxTestRepo: MaxTestRepository,
    private val settingsRepo: SettingsRepository,
    private val support: SessionSupport,
    private val clock: AppClock,
) {
    fun observe(date: LocalDate): Flow<List<DensityBlock>> = sessionRepo.observeDensity(date)

    /** Vorbelegung eines neuen Blocks (Status RUNNING ohne Start = „bereit"). */
    suspend fun prepare(date: LocalDate, exerciseId: String, durationMin: Int): DensityBlock? {
        val ex = exerciseRepo.getExercise(exerciseId) ?: return null
        val stage = ex.currentStageId ?: return null
        val s = settingsRepo.current()
        return DensityBlock(
            Ids.newId(), date, exerciseId, stage, DensityEngine.setSize(ex, maxTestRepo.observeMaxTests().first(), s),
            DensityEngine.perSide(ex), durationMin * 60, null, null, null, clock.zone().id, SessionStatus.RUNNING,
            s[SettingsCatalog.densityTempoEnabled], 0, null, null, null,
        )
    }

    suspend fun previous(block: DensityBlock): DensityBlock? = sessionRepo.latestCompletedDensityBefore(block.exerciseId, block.date)

    /** Start: Momentaufnahme des Vergleichswerts (nur bei Vergleichbarkeit und /LE560/ ein). */
    suspend fun start(block: DensityBlock): DensityBlock {
        val prev = previous(block)?.takeIf { DensityComparison.comparable(it, block) && settingsRepo.current()[SettingsCatalog.densityShowPrevWeek] }
        val started = block.copy(startedAt = clock.now(), prevBlockId = prev?.id, prevValidSets = prev?.validSets, sets = emptyList())
        sessionRepo.saveDensityBlock(started)
        support.changed(block.date)
        return started
    }

    private suspend fun fresh(b: DensityBlock) = sessionRepo.observeDensity(b.date).first().firstOrNull { it.id == b.id } ?: b

    suspend fun addSet(stale: DensityBlock, elapsedMs: Long, result: DensityEngine.TapResult): DensitySet? {
        val block = fresh(stale)
        if (result != DensityEngine.TapResult.COUNTED && result != DensityEngine.TapResult.AFTER_END) return null
        val counts = result == DensityEngine.TapResult.COUNTED
        val set = DensitySet(Ids.newId(), block.id, (block.sets.maxOfOrNull { it.idx } ?: 0) + 1, elapsedMs, clock.now(), counts, !counts)
        sessionRepo.addDensitySet(set)
        sessionRepo.saveDensityBlock(block.copy(validSets = block.sets.count { it.counts } + if (counts) 1 else 0, sets = emptyList()))
        support.changed(block.date)
        return set
    }

    suspend fun setCounts(stale: DensityBlock, setId: String, counts: Boolean) {
        val block = fresh(stale)
        sessionRepo.setDensitySetCounts(setId, counts)
        val valid = block.sets.count { if (it.id == setId) counts else it.counts }
        sessionRepo.saveDensityBlock(block.copy(validSets = valid, sets = emptyList()))
        support.changed(block.date)
    }

    suspend fun undo(stale: DensityBlock, setId: String) {
        val block = fresh(stale)
        sessionRepo.deleteDensitySet(setId)
        sessionRepo.saveDensityBlock(block.copy(validSets = block.sets.count { it.id != setId && it.counts }, sets = emptyList()))
        support.changed(block.date)
    }

    suspend fun finish(stale: DensityBlock, actualS: Int) {
        val block = fresh(stale)
        sessionRepo.saveDensityBlock(
            block.copy(status = SessionStatus.COMPLETED, endedAt = clock.now(), durationActualS = actualS, validSets = DensityEngine.validSets(block), sets = emptyList()),
        )
        support.markDone(block.date, ItemKeys.DENSITY)
        support.changed(block.date)
    }

    suspend fun saveRir(block: DensityBlock, rir: Int?) {
        sessionRepo.saveDensityBlock(block.copy(rir = rir, sets = emptyList()))
        support.saveRir(block.date, clock.now(), rir, AssessmentRef.DENSITY, block.id)
        support.changed(block.date)
    }

    suspend fun abort(block: DensityBlock, actualS: Int?) {
        sessionRepo.saveDensityBlock(block.copy(status = SessionStatus.ABORTED, endedAt = clock.now(), durationActualS = actualS, sets = emptyList()))
        support.changed(block.date)
    }
}

// =============================================================================================== BSS

/** /PF5030/ /PF6260/ BSS-Abschluss: je Seite einzeln abhakbar, Reserve am Ende. Erfüllt /LF040/. */
class BssUseCases @Inject constructor(
    private val sessionRepo: SessionRepository,
    private val exerciseRepo: ExerciseRepository,
    private val maxTestRepo: MaxTestRepository,
    private val settingsRepo: SettingsRepository,
    private val support: SessionSupport,
    private val clock: AppClock,
) {
    fun observe(date: LocalDate): Flow<List<BssSession>> = sessionRepo.observeBss(date)

    suspend fun start(date: LocalDate, setsPerSide: Int): BssSession? {
        val ex = exerciseRepo.getExercise(BSS_ID) ?: return null
        val stage = ex.currentStageId ?: return null
        val reps = de.martin.trainingsplan.domain.gtg.SetSizeCalculator.resolve(ex, maxTestRepo.observeMaxTests().first(), settingsRepo.current())
        val s = BssSession(Ids.newId(), date, stage, setsPerSide, reps.value, null, SessionStatus.RUNNING, clock.now(), null)
        sessionRepo.saveBssSession(s)
        support.changed(date)
        return s
    }

    suspend fun logSet(stale: BssSession, side: Side, reps: Int?): Boolean {
        // Frischer Stand aus der DB (UI-Zustand kann nachlaufen; UQ(session_id, side, idx)).
        val session = sessionRepo.observeBss(stale.date).first().firstOrNull { it.id == stale.id } ?: stale
        val idx = session.sets.count { it.side == side } + 1
        if (idx > session.setsPlanned) return false
        sessionRepo.addBssSet(BssSet(Ids.newId(), session.id, side, idx, (reps ?: session.repsTarget ?: 1).coerceIn(0, 100), clock.now()))
        support.changed(session.date)
        return true
    }

    suspend fun undoSet(session: BssSession, setId: String) {
        sessionRepo.deleteBssSet(setId)
        support.changed(session.date)
    }

    suspend fun finish(session: BssSession, rir: Int?) {
        sessionRepo.saveBssSession(session.copy(status = SessionStatus.COMPLETED, endedAt = clock.now(), rir = rir, sets = emptyList()))
        support.markDone(session.date, ItemKeys.BSS)
        support.saveRir(session.date, clock.now(), rir, AssessmentRef.BSS, session.id)
        support.changed(session.date)
    }

    suspend fun abort(session: BssSession) {
        sessionRepo.saveBssSession(session.copy(status = SessionStatus.ABORTED, endedAt = clock.now(), sets = emptyList()))
        support.changed(session.date)
    }

    companion object {
        const val BSS_ID = "ex-bss"
    }
}
