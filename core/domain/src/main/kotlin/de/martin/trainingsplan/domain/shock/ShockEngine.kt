package de.martin.trainingsplan.domain.shock

import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.time.WeekCalc
import java.time.Instant
import java.time.LocalDate

/**
 * /PF5510/ Schock-Ablauf: Sätze `s` (bereits mit Faktor), Ziel-Wdh., Pause. Zähler +1 je Tipp; bei Erreichen
 * des Ziels endet der Satz automatisch (TARGET_REACHED); „Explosivität lässt nach" beendet mit
 * EXPLOSIVENESS_LOST. Erfüllt /LF384/, /LF386/.
 */
object ShockEngine {

    enum class Phase { READY, SET, REST, DONE, COMPLETED, ABORTED }

    /** Ergebnis eines Zähler-Tipps: neue Wdh. und ob der Satz dadurch automatisch endet. */
    fun tap(currentReps: Int, target: Int): Pair<Int, ShockSetEnd?> {
        val reps = currentReps + 1
        return reps to (if (reps >= target) ShockSetEnd.TARGET_REACHED else null)
    }

    fun phase(s: ShockSession, restRunning: Boolean): Phase = when (s.status) {
        SessionStatus.COMPLETED -> Phase.COMPLETED
        SessionStatus.ABORTED -> Phase.ABORTED
        SessionStatus.RUNNING -> when {
            s.sets.size >= s.setsPlanned -> Phase.DONE
            restRunning -> Phase.REST
            s.sets.isEmpty() -> Phase.READY
            else -> Phase.SET
        }
    }

    /**
     * /PF5520/ Wochenzahl = abgeschlossene Schock-Einheiten (≥ 1 Satz) der Woche + geplante, nicht entfallene
     * SHOCK-Blöcke der restlichen Tage (`plannedRemaining`). Überschreitung von /LE610/ → Hinweis.
     */
    fun weeklyCount(sessionsThisWeek: List<ShockSession>, plannedRemaining: Int): Int =
        sessionsThisWeek.filter { it.sets.isNotEmpty() }.distinctBy { it.date }.size + plannedRemaining

    fun exceedsLimit(count: Int, maxPerWeek: Int): Boolean = count > maxPerWeek
}

/**
 * /PF5530/ Grundlagenwochen und Niedersprung-Freischaltung: gezählte, vollständig vergangene Programmwochen mit
 * mindestens einem erledigten Trainingsblock oder verteilten Satz. Erfüllt /LF390/, /LE640/.
 */
object DepthJumpUnlock {
    fun foundationWeeks(
        programStart: LocalDate,
        today: LocalDate,
        weekCalc: WeekCalc,
        activeDates: Set<LocalDate>,
        isCountedWeek: (LocalDate) -> Boolean = { true },
    ): Int = weekCalc.weeksBetween(programStart, today).count { w ->
        w.plusDays(6).isBefore(today) && isCountedWeek(w) && (0L..6L).any { w.plusDays(it) in activeDates }
    }

    fun isUnlocked(foundationWeeks: Int, unlockWeeks: Int, manualUnlockAt: Instant?): Boolean =
        manualUnlockAt != null || foundationWeeks >= unlockWeeks
}

/**
 * /PF5040/ Ersatzübung, wenn die Vorlage des Wochentags keine kennt: die am längsten nicht ausgeführte
 * (nie ausgeführt = zuerst; Gleichstand → Reihenfolge der Kandidaten). Annahme /OP270/.
 */
object FallbackExercisePolicy {
    val SHOCK_CANDIDATES = listOf("ex-jump-squat", "ex-explosive-pushup")
    val DENSITY_CANDIDATES = listOf("ex-bss", "ex-push", "ex-pull")

    fun longestUnused(candidates: List<String>, lastDates: Map<String, LocalDate>): String? =
        candidates.minWithOrNull(compareBy<String, LocalDate?>(nullsFirst()) { lastDates[it] })
}
