package de.martin.trainingsplan.domain.gtg

import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.settings.Rounding
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/** Ergebnis der Satzgrößenbestimmung (/PF5210/, /PF5220/). */
data class SetSize(
    /** Wirksame Satzgröße (Überschreibung hat Vorrang). */
    val value: Int,
    /** Berechneter Wert („berechnet wären N"). */
    val computed: Int,
    val isManual: Boolean,
    /** false → kein Max-Test vorhanden: Satzgröße = Mindest-Satzgröße + offener Max-Test-Hinweis. */
    val hasMaxTest: Boolean,
    /** Verwendetes Max (für die Formelanzeige „15 × 50 % = 7"). */
    val maxReps: Int?,
    val percent: Int,
)

/**
 * /PF5210/ Satzgröße: `raw = max · p`; FLOOR `raw / 100`, HALF_UP `(raw + 50) / 100`, CEIL `(raw + 99) / 100`
 * (Ganzzahlarithmetik, /LE220/); Ergebnis `max(result, minSetSize)` (/LE230/). Ohne Max-Test → /LE230/.
 * /PF5220/ Manuelle Überschreibung (1–100) hat Vorrang.
 * Beispiele (50 %, FLOOR): 15 → 7; 9 → 4; 1 → 1. Erfüllt /LF180/, /LF190/, /LZ020/, /LE210/–/LE260/.
 */
object SetSizeCalculator {

    fun compute(maxReps: Int?, percent: Int, rounding: Rounding, minSetSize: Int): Int {
        if (maxReps == null) return minSetSize
        val raw = maxReps * percent
        val result = when (rounding) {
            Rounding.FLOOR -> raw / 100
            Rounding.HALF_UP -> (raw + 50) / 100
            Rounding.CEIL -> (raw + 99) / 100
        }
        return maxOf(result, minSetSize)
    }

    fun compute(maxReps: Int?, settings: Settings): Int = compute(
        maxReps,
        settings[SettingsCatalog.setSizePercent],
        settings[SettingsCatalog.setSizeRounding],
        settings[SettingsCatalog.setSizeMin],
    )

    /**
     * Maßgebliches Max: jüngster Max-Test der aktuellen Stufe, sonst der jüngste überhaupt (der Übung).
     */
    fun relevantMaxTest(exercise: Exercise, maxTests: List<MaxTest>): MaxTest? {
        val own = maxTests.filter { it.exerciseId == exercise.id }
        return own.filter { it.stageId == exercise.currentStageId }.maxByOrNull { it.performedAt }
            ?: own.maxByOrNull { it.performedAt }
    }

    fun resolve(exercise: Exercise, maxTests: List<MaxTest>, settings: Settings): SetSize {
        val max = relevantMaxTest(exercise, maxTests)?.cleanReps
        val computed = compute(max, settings)
        val override = exercise.setSizeOverride?.takeIf { it in 1..100 }
        return SetSize(
            value = override ?: computed,
            computed = computed,
            isManual = override != null,
            hasMaxTest = max != null,
            maxReps = max,
            percent = settings[SettingsCatalog.setSizePercent],
        )
    }
}
