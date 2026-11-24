package de.martin.trainingsplan.domain.ladder

import de.martin.trainingsplan.domain.model.Ladder
import de.martin.trainingsplan.domain.model.LadderMovement
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/**
 * /PF5420/ Wachsende Pause nach Sprosse `r` einer Leiter mit oberster Sprosse `T`:
 * `pause(r) = min(G + Z · r, P_top)` für r < T, `pause(T) = P_top`. Standard 6/9/12/15/35 s (/LF345/).
 */
object LadderRestPolicy {
    fun pause(rung: Int, top: Int, base: Int, inc: Int, topSec: Int): Int =
        if (rung >= top) topSec else minOf(base + inc * rung, topSec)

    fun pause(rung: Int, top: Int, s: Settings): Int = pause(
        rung, top, s[SettingsCatalog.ladderRestBaseSec], s[SettingsCatalog.ladderRestIncSec], s[SettingsCatalog.ladderRestTopSec],
    )
}

/** Aktuelle Position im Ablauf: Bewegung, Leiter, nächste Sprosse. */
data class LadderPosition(val movement: LadderMovement, val ladder: Ladder, val rung: Int) {
    val repsTarget: Int get() = rung
}

/** Ergebnis von „Oberste Sprosse reduzieren" (/PF5430/). */
data class ReductionResult(val newTop: Int, val endsLadder: Boolean, val prefillReps: Int)

/**
 * /PF5430/ Zustandsautomat `LadderEngine` als reine Funktionen über den gespeicherten Zeilen:
 * READY → RUNG → REST → RUNG … → SESSION_DONE → RIR_PROMPT → COMPLETED; jederzeit ABORT.
 * /PF5410/ Reihenfolge ALTERNATE (D1, Z1, D2, …) oder PUSH_THEN_PULL (D1…DL, Z1…ZL); Sprossen 1…top mit
 * `reps_target = Sprossennummer`. Erfüllt /LF320/, /LF340/, /LF345/, /LF350/.
 */
object LadderEngine {

    enum class Phase { READY, RUNNING, SESSION_DONE, COMPLETED, ABORTED }

    /** Leitern in Ablaufreihenfolge. */
    fun ordered(session: LadderSession): List<Pair<LadderMovement, Ladder>> {
        val push = session.movements.firstOrNull { it.movement == Movement.PUSH }
        val pull = session.movements.firstOrNull { it.movement == Movement.PULL }
        val p = push?.ladders.orEmpty().sortedBy { it.ladderIndex }.map { push!! to it }
        val z = pull?.ladders.orEmpty().sortedBy { it.ladderIndex }.map { pull!! to it }
        return when (session.orderMode) {
            LadderOrder.PUSH_THEN_PULL -> p + z
            LadderOrder.ALTERNATE -> (0 until maxOf(p.size, z.size)).flatMap { i -> listOfNotNull(p.getOrNull(i), z.getOrNull(i)) }
        }
    }

    fun current(session: LadderSession): LadderPosition? {
        if (session.status != SessionStatus.RUNNING) return null
        val (m, l) = ordered(session).firstOrNull { !it.second.isFinished } ?: return null
        return LadderPosition(m, l, minOf(l.lastRung + 1, l.topRungTarget))
    }

    fun phase(session: LadderSession): Phase = when (session.status) {
        SessionStatus.COMPLETED -> Phase.COMPLETED
        SessionStatus.ABORTED -> Phase.ABORTED
        SessionStatus.RUNNING -> when {
            session.movements.all { m -> m.ladders.all { it.status == de.martin.trainingsplan.domain.model.LadderStatus.OPEN && it.rungs.isEmpty() } } -> Phase.READY
            current(session) == null -> Phase.SESSION_DONE
            else -> Phase.RUNNING
        }
    }

    /** Alle Sprossen der Einheit (Fortschrittsbalken). */
    fun totalRungs(session: LadderSession): Int = session.movements.sumOf { m -> m.ladders.sumOf { it.topRungTarget } }
    fun doneRungs(session: LadderSession): Int = session.movements.sumOf { m -> m.ladders.sumOf { it.rungs.size } }

    /**
     * Pause nach einer erledigten Sprosse (/PF5420/). `ladderEnded` = Leiter abgeschlossen (oberste bzw. reduziert).
     * Nach der letzten Sprosse der gesamten Einheit keine Pause (null).
     */
    fun restAfter(rung: Int, top: Int, ladderEnded: Boolean, hasNext: Boolean, s: Settings): Int? {
        if (!hasNext) return null
        val topSec = s[SettingsCatalog.ladderRestTopSec]
        return if (ladderEnded) topSec else LadderRestPolicy.pause(rung, top, s)
    }

    /**
     * /PF5430/ `newTop = max(1, currentTop − 1)`. Ist die laufende Sprosse `r > newTop`, endet die Leiter
     * (ENDED_EARLY) nach Abfrage der sauberen Wdh. (Vorbelegung r − 1).
     */
    fun reduce(currentTop: Int, currentRung: Int): ReductionResult {
        val newTop = maxOf(1, currentTop - 1)
        return ReductionResult(newTop, endsLadder = currentRung > newTop, prefillReps = maxOf(0, currentRung - 1))
    }

    /** /PF5410/ Anzahl Leitern `L = max(1, roundHalfUp(/LE425/ · f))` je Bewegung. */
    fun ladderCount(s: Settings, factorPct: Int): Int =
        de.martin.trainingsplan.domain.plan.VolumeFactors.scale(s[SettingsCatalog.ladderCount], factorPct)

    /** Summe Wdh. einer Bewegung (abgeleitet, /PF4180/). */
    fun repsOf(m: LadderMovement): Int = m.ladders.sumOf { it.repsDone }

    /** Tatsächlich höchste geschaffte Sprosse (Wdh. = Ziel). */
    fun topReached(m: LadderMovement): Int =
        m.ladders.flatMap { it.rungs }.filter { it.repsDone >= it.repsTarget }.maxOfOrNull { it.rung } ?: 0
}
