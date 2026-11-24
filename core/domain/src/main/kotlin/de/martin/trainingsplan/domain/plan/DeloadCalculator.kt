package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.settings.CountersMode
import de.martin.trainingsplan.domain.time.WeekCalc
import java.time.LocalDate

/**
 * /PF5610/ Deload-Berechnung, deterministisch ab Programmstart (exakte Umsetzung des Pseudocodes).
 * `everyWeeks` = /LE810/ (3–8 oder null = aus). Beispiel N = 4: Wochen 1–3 normal, 4 Deload, 5–7 normal, 8 Deload.
 * /PF5620/ Overrides FORCE_ON/FORCE_OFF. /PF5010/ nicht gezählte Wochen (überwiegend pausiert) zählen nicht.
 * Erfüllt /LF420/, /LZ060/, /LE810/, /LF426/.
 */
class DeloadCalculator(
    private val weekCalc: WeekCalc,
    private val programStart: LocalDate,
    private val everyWeeks: Int?,
    private val overrides: Map<LocalDate, DeloadOverride> = emptyMap(),
    private val isCountedWeek: (LocalDate) -> Boolean = { true },
) {

    /** Map Wochenanfang → Deload ja/nein für alle Wochen von Programmstart bis `until`. */
    fun deloadWeeks(until: LocalDate): Map<LocalDate, Boolean> {
        var c = 0 // gezählte Wochen seit letztem Deload
        val n = everyWeeks
        return weekCalc.weeksBetween(programStart, until).associateWith { w ->
            val o = overrides[w]
            when {
                o == DeloadOverride.FORCE_ON -> { c = 0; true }
                o == DeloadOverride.FORCE_OFF -> { c++; false }
                !isCountedWeek(w) -> false
                n != null && c >= n - 1 -> { c = 0; true }
                else -> { c++; false }
            }
        }
    }

    fun isDeload(date: LocalDate): Boolean = deloadWeeks(date)[weekCalc.weekStart(date)] ?: false

    companion object {
        /**
         * /PF5010/ Gezählte Woche: jede Programmwoche, außer /LE991/ = PAUSE und an ≥ 4 ihrer 7 Tage ist
         * eine Pause (kind = PAUSE) aktiv (Annahme /OP260/).
         */
        fun isCountedWeek(weekStart: LocalDate, pauses: List<Pause>, countersMode: CountersMode): Boolean {
            if (countersMode == CountersMode.CONTINUE) return true
            val pausedDays = (0L..6L).count { off ->
                val d = weekStart.plusDays(off)
                pauses.any { it.kind == PauseKind.PAUSE && it.activeOn(d) }
            }
            return pausedDays < 4
        }

        /**
         * 0-basierter Index der gezählten Programmwoche (für den wöchentlichen Wechsel im Dichteblock, /PF5040/).
         * Zählt die gezählten Wochen vor der Woche von `date` ab Programmstart.
         */
        fun countedWeekIndex(
            date: LocalDate,
            programStart: LocalDate,
            weekCalc: WeekCalc,
            isCountedWeek: (LocalDate) -> Boolean = { true },
        ): Int {
            val current = weekCalc.weekStart(date)
            return weekCalc.weeksBetween(programStart, date).count { it.isBefore(current) && isCountedWeek(it) }
        }
    }
}
