package de.martin.trainingsplan.domain.pause

import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.PauseOrigin
import de.martin.trainingsplan.domain.settings.ReentryTier
import java.time.LocalDate

/** Vorschlag für den Wiedereinstieg (/PF5820/). */
data class ReentrySuggestion(val pauseId: String, val pauseDays: Long, val pct: Int, val days: Int, val maxTest: Boolean)

/** Ergebnis von „Pause beenden". */
sealed class EndPauseResult {
    /** Pause endete am Starttag (bzw. lag in der Zukunft) → gelöscht. */
    data class Deleted(val id: String) : EndPauseResult()

    /** `end_date = gestern`. */
    data class Ended(val pause: Pause) : EndPauseResult()
}

/**
 * /PF5810/–/PF5830/ Pausenmodus, Wiedereinstieg und reduzierter Modus (reine Regeln).
 * Erfüllt /LF552/, /LF554/, /LF556/, /LE991/, /LE993/, /LE995/, /LE997/.
 */
object PausePolicy {

    /** Zeiträume gleicher Art dürfen sich nicht überlappen (/PF4330/). */
    fun overlaps(candidate: Pause, others: List<Pause>): Boolean = others
        .filter { it.kind == candidate.kind && it.id != candidate.id }
        .any { o ->
            val aEnd = candidate.endDate ?: LocalDate.MAX
            val bEnd = o.endDate ?: LocalDate.MAX
            !candidate.startDate.isAfter(bEnd) && !o.startDate.isAfter(aEnd)
        }

    /** /PF5820/ Pause beenden: `end_date = gestern`; endet die Pause am Starttag (oder liegt sie in der Zukunft), wird sie gelöscht. */
    fun end(pause: Pause, today: LocalDate): EndPauseResult =
        if (!pause.startDate.isBefore(today)) EndPauseResult.Deleted(pause.id)
        else EndPauseResult.Ended(pause.copy(endDate = minOf(pause.endDate ?: today.minusDays(1), today.minusDays(1))))

    /**
     * /PF5820/ Staffelung /LE995/: erste Stufe mit `L ≤ maxDays` (letzte Stufe `maxDays = null`). Stufen mit 100 %
     * und ohne Max-Test ergeben keinen Vorschlag.
     */
    fun suggestion(pause: Pause, tiers: List<ReentryTier>, durationDays: Int): ReentrySuggestion? {
        if (pause.kind != PauseKind.PAUSE) return null
        val length = pause.lengthDays ?: return null
        val tier = tiers.firstOrNull { it.maxDays == null || length <= it.maxDays } ?: return null
        if (tier.pct >= 100 && !tier.maxTest) return null
        return ReentrySuggestion(pause.id, length, tier.pct, durationDays, tier.maxTest)
    }

    /**
     * Offener Wiedereinstieg: jüngste Nutzer-Pause, die vor heute endete und noch keine Entscheidung hat
     * (/LE993/ an). Pausen, die länger als 14 Tage zurückliegen, werden nicht mehr angeboten (Annahme).
     */
    fun pendingReentry(pauses: List<Pause>, today: LocalDate, tiers: List<ReentryTier>, durationDays: Int): ReentrySuggestion? =
        pauses.filter {
            it.kind == PauseKind.PAUSE && it.origin == PauseOrigin.USER && it.reentryDecision == null &&
                it.endDate != null && it.endDate.isBefore(today) && !it.endDate.isBefore(today.minusDays(14))
        }.maxByOrNull { it.endDate!! }?.let { suggestion(it, tiers, durationDays) }

    fun activePause(pauses: List<Pause>, date: LocalDate): Pause? = pauses.firstOrNull { it.kind == PauseKind.PAUSE && it.activeOn(date) }

    fun activeReduced(pauses: List<Pause>, date: LocalDate): Pause? = pauses.firstOrNull { it.kind == PauseKind.REDUCED && it.activeOn(date) }

    /** Gültiger Faktor des reduzierten Modus: 25–100 % in 5er-Schritten (/PF5830/). */
    fun validPct(pct: Int): Boolean = pct in 25..100 && pct % 5 == 0
}
