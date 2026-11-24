package de.martin.trainingsplan.domain.progression

import de.martin.trainingsplan.domain.model.ExerciseStage

/** Vorschlag nach einem Max-Test (/PF5560/). Nie automatisch angewendet. */
sealed class StageSuggestion {
    data object None : StageSuggestion()
    data class Up(val target: ExerciseStage) : StageSuggestion()
    data class Down(val target: ExerciseStage) : StageSuggestion()

    /** Sonderregel Drücken: Stufe „Boden" und max < 5 → „Tisch" oder „Wand". */
    data class PushEasier(val options: List<ExerciseStage>) : StageSuggestion()
}

enum class StageDirection { UP, DOWN }

/**
 * /PF5560/ Stufenmodell: geordnete Stufen (order_index 0 = leichteste); „Stufe hoch/runter" = Nachbarstufe.
 * Vorschläge nach jedem Max-Test: `max ≥ up` und nicht letzte Stufe → hoch; `max < down` und nicht erste
 * Stufe → runter; Sonderregel Drücken (Boden, max < 5) → Tisch/Wand. `null`-Schwelle = aus.
 * Erfüllt /LF408/, /LF410/, /LF412/, /LE720/, /LE730/.
 */
object ProgressionPolicy {

    const val PUSH_FLOOR_KEY = "push.floor"
    const val PUSH_TABLE_KEY = "push.table"
    const val PUSH_WALL_KEY = "push.wall"
    const val PUSH_EASIER_LIMIT = 5

    fun ordered(stages: List<ExerciseStage>): List<ExerciseStage> = stages.filter { it.active }.sortedBy { it.orderIndex }

    fun neighbor(stages: List<ExerciseStage>, currentStageId: String?, direction: StageDirection): ExerciseStage? {
        val list = ordered(stages)
        val idx = list.indexOfFirst { it.id == currentStageId }
        if (idx < 0) return list.firstOrNull()
        return when (direction) {
            StageDirection.UP -> list.getOrNull(idx + 1)
            StageDirection.DOWN -> list.getOrNull(idx - 1)
        }
    }

    fun suggest(
        stages: List<ExerciseStage>,
        currentStageId: String?,
        maxReps: Int,
        upThreshold: Int?,
        downThreshold: Int?,
    ): StageSuggestion {
        val list = ordered(stages)
        val current = list.firstOrNull { it.id == currentStageId } ?: return StageSuggestion.None
        // Sonderregel Drücken (/LF410/); „aus" bei /LE730/ unterdrückt auch diesen Abwärts-Vorschlag (Annahme).
        if (downThreshold != null && current.builtinKey == PUSH_FLOOR_KEY && maxReps < PUSH_EASIER_LIMIT) {
            val options = listOfNotNull(
                list.firstOrNull { it.builtinKey == PUSH_TABLE_KEY },
                list.firstOrNull { it.builtinKey == PUSH_WALL_KEY },
            )
            if (options.isNotEmpty()) return StageSuggestion.PushEasier(options)
        }
        if (upThreshold != null && maxReps >= upThreshold) {
            neighbor(list, current.id, StageDirection.UP)?.let { return StageSuggestion.Up(it) }
        }
        if (downThreshold != null && maxReps < downThreshold) {
            neighbor(list, current.id, StageDirection.DOWN)?.let { return StageSuggestion.Down(it) }
        }
        return StageSuggestion.None
    }
}
