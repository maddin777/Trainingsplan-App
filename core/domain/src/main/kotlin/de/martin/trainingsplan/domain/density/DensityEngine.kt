package de.martin.trainingsplan.domain.density

import de.martin.trainingsplan.domain.gtg.SetSizeCalculator
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.settings.PreEndSignal
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/**
 * /PF5470/ Zustandsautomat `DensityEngine`: IDLE → RUNNING ⇄ PAUSED → FINISHED, RUNNING/PAUSED → ABORTED.
 * Tipps in RUNNING zählen; in PAUSED werden sie ignoriert („Timer pausiert"); bis 10 s nach Ende als
 * `after_end = 1, counts = 0` gespeichert. Erfüllt /LF360/, /LF364/, /LF366/.
 */
object DensityEngine {

    enum class Phase { IDLE, RUNNING, PAUSED, FINISHED, ABORTED }
    enum class TapResult { COUNTED, AFTER_END, IGNORED_PAUSED, IGNORED }

    const val AFTER_END_MS = 10_000L

    fun tap(phase: Phase, elapsedMs: Long, durationMs: Long): TapResult = when (phase) {
        Phase.PAUSED -> TapResult.IGNORED_PAUSED
        Phase.RUNNING -> if (elapsedMs < durationMs) TapResult.COUNTED else if (elapsedMs <= durationMs + AFTER_END_MS) TapResult.AFTER_END else TapResult.IGNORED
        Phase.FINISHED -> if (elapsedMs <= durationMs + AFTER_END_MS) TapResult.AFTER_END else TapResult.IGNORED
        else -> TapResult.IGNORED
    }

    /** `valid_sets = count(counts = 1)`. */
    fun validSets(block: DensityBlock): Int = block.sets.count { it.counts }

    /** /PF5460/ Satzgröße nach /LE525/: fester Wert (bss: 5 je Bein) oder aus Max-Test bzw. Überschreibung. */
    fun setSize(exercise: Exercise, maxTests: List<MaxTest>, settings: Settings): Int {
        val key = SettingsCatalog.densitySetSizeKey(exercise.builtinKey)
        val fixed = key?.let { settings[it] }
        return fixed ?: SetSizeCalculator.resolve(exercise, maxTests, settings).value
    }

    /** `per_side`: einseitige Übung (bss) – ein Tipp = je Bein ein Satz. */
    fun perSide(exercise: Exercise): Boolean = exercise.builtinKey == "bss"

    /** /LE550/ Vorwarnung vor Ende in Sekunden (null = aus). */
    fun preEndSeconds(s: Settings): Int? = when (s[SettingsCatalog.densityPreEndSignal]) {
        PreEndSignal.OFF -> null
        PreEndSignal.S30 -> 30
        PreEndSignal.M1 -> 60
        PreEndSignal.M2 -> 120
    }
}

/**
 * /PF5480/ Vorwochenvergleich: vergleichbar nur bei gleicher Stufe, Satzgröße, `per_side`, geplanter Dauer
 * und Tempo-Einstellung. Erfüllt /LF368/.
 */
object DensityComparison {
    fun comparable(prev: DensityBlock, cur: DensityBlock): Boolean =
        prev.stageId == cur.stageId && prev.setSize == cur.setSize && prev.perSide == cur.perSide &&
            prev.durationPlannedS == cur.durationPlannedS && prev.tempoEnabled == cur.tempoEnabled
}
