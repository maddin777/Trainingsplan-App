package de.martin.trainingsplan.domain.density

import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/** /PF5490/ /LE540/ Signal der Tempo-Variante. */
enum class TempoCue {
    /** „runter" – Beginn der exzentrischen Phase (Zyklusstart). */
    DOWN,
    /** „unten" – nach `down` Sekunden, Pause unten beginnt. */
    BOTTOM,
    /** „hoch" – nach weiteren `pause` Sekunden. */
    UP,
}

/**
 * /PF5490/ Tempo-Variante des Dichteblocks (Wunsch, /LF371/): Der Timer-Dienst gibt zyklisch Signale „runter" (Start),
 * „unten" (nach `down` s) und „hoch" (nach weiteren `pause` s); Zyklus = `down + pause + 1` s.
 *
 * Grundlage ist die **laufende** Zeit des Timers ohne Pausen (`TimerState.elapsedMs`), dadurch setzt der Zyklus nach
 * „Weiter" genau dort fort, wo pausiert wurde. Bei `pause = 0` fallen „unten" und „hoch" zusammen; dann ertönt nur
 * „hoch" (Annahme, BAU-STATUS 61).
 */
object TempoCycle {
    data class Params(val downSec: Int, val pauseSec: Int) {
        val cycleMs: Long get() = (downSec + pauseSec + 1) * 1000L
    }

    fun params(s: Settings): Params? =
        if (!s[SettingsCatalog.densityTempoEnabled]) null
        else Params(s[SettingsCatalog.densityTempoDownSec], s[SettingsCatalog.densityTempoPauseSec])

    /** Zeitpunkte der Signale innerhalb eines Zyklus (ms ab Zyklusstart). */
    fun offsets(p: Params): List<Pair<Long, TempoCue>> = buildList {
        add(0L to TempoCue.DOWN)
        if (p.pauseSec > 0) add(p.downSec * 1000L to TempoCue.BOTTOM)
        add((p.downSec + p.pauseSec) * 1000L to TempoCue.UP)
    }

    /**
     * Signale mit Zeitpunkt im Intervall (`prevMs`, `nowMs`] (laufende Zeit). Für den ersten Aufruf `prevMs = -1`,
     * damit „runter" bei 0 ertönt. Rückwärtslauf oder Stillstand liefert nichts.
     */
    fun cuesBetween(prevMs: Long, nowMs: Long, p: Params): List<TempoCue> {
        if (nowMs <= prevMs || nowMs < 0) return emptyList()
        val cycle = p.cycleMs
        val offsets = offsets(p)
        val firstCycle = (prevMs.coerceAtLeast(0) / cycle)
        val lastCycle = nowMs / cycle
        val out = mutableListOf<TempoCue>()
        for (k in firstCycle..lastCycle) {
            for ((o, cue) in offsets) {
                val t = k * cycle + o
                if (t > prevMs && t <= nowMs) out += cue
            }
        }
        return out
    }

    /** Aktuelle Phase für die Anzeige („runter"/„unten"/„hoch"). */
    fun phaseAt(elapsedMs: Long, p: Params): TempoCue {
        val inCycle = elapsedMs.coerceAtLeast(0) % p.cycleMs
        return offsets(p).last { it.first <= inCycle }.second
    }
}
