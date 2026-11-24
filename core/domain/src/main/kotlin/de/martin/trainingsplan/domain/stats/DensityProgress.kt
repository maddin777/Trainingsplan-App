package de.martin.trainingsplan.domain.stats

import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.SessionStatus
import java.time.LocalDate

/** Ergebnis des Fortschrittstests je Dichteblock-Übung (/PF5490/). */
data class DensityProgressItem(
    val exerciseId: String,
    val first: DensityBlock,
    val last: DensityBlock,
) {
    val fromSets: Int get() = first.validSets
    val toSets: Int get() = last.validSets
    val durationMin: Int get() = first.durationPlannedS / 60
    val diff: Int get() = toSets - fromSets
    val stronger: Boolean get() = diff > 0
}

/**
 * /PF5490/ Fortschrittstest (Monatsauswertung): je Dichteblock-Übung Vergleich des ersten und letzten
 * **vergleichbaren** abgeschlossenen Blocks der letzten 28 Tage (gleiche Stufe, Satzgröße, `per_side`, geplante
 * Dauer, Tempo-Einstellung – wie /PF5480/). Referenz ist der letzte Block; gibt es keinen früheren vergleichbaren
 * Block, entfällt die Übung. Erfüllt /LF369/.
 */
object DensityProgress {
    const val WINDOW_DAYS = 28L

    fun comparable(a: DensityBlock, b: DensityBlock): Boolean =
        a.exerciseId == b.exerciseId && a.stageId == b.stageId && a.setSize == b.setSize && a.perSide == b.perSide &&
            a.durationPlannedS == b.durationPlannedS && a.tempoEnabled == b.tempoEnabled

    fun monthly(blocks: List<DensityBlock>, today: LocalDate): List<DensityProgressItem> {
        val from = today.minusDays(WINDOW_DAYS - 1)
        return blocks.asSequence()
            .filter { it.status == SessionStatus.COMPLETED && !it.date.isBefore(from) && !it.date.isAfter(today) }
            .groupBy { it.exerciseId }
            .mapNotNull { (exId, list) ->
                val sorted = list.sortedWith(compareBy<DensityBlock> { it.date }.thenBy { it.startedAt })
                val last = sorted.last()
                val first = sorted.firstOrNull { it.id != last.id && comparable(it, last) } ?: return@mapNotNull null
                DensityProgressItem(exId, first, last)
            }
            .sortedBy { it.exerciseId }
    }

    /** /PF5490/ Anzeige in der Wochenauswertung jeder vierten gezählten Woche (0-basierter Index 3, 7, …). */
    fun showInReview(countedWeekIndex: Int): Boolean = countedWeekIndex >= 0 && (countedWeekIndex + 1) % 4 == 0
}
