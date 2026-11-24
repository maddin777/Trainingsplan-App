package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.settings.DeloadQuantity
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/**
 * /PF5630/ Volumenfaktor je Größe in ganzzahligen Prozent (100 = unverändert).
 * `f_deload` = /LE820/ in Deload-Wochen für die in /LE825/ aktivierten Größen, sonst 100.
 * `f_reduced` = Faktor eines aktiven reduzierten Modus für alle Größen inkl. BSS-Sätze.
 * `f = min(f_deload, f_reduced)` (keine Multiplikation – Annahme). Satzgrößen werden nicht verändert.
 * Erfüllt /LF422/, /LF420/, /LF556/, /LE820/, /LE825/.
 */
data class VolumeFactors(
    val gtgSetsPct: Int = 100,
    val ladderCountPct: Int = 100,
    val densityDurationPct: Int = 100,
    val shockSetsPct: Int = 100,
    val bssSetsPct: Int = 100,
) {
    /** Kleinster Faktor (Cache `training_day.volume_factor_pct`). */
    val minPct: Int get() = minOf(gtgSetsPct, ladderCountPct, densityDurationPct, shockSetsPct, bssSetsPct)

    companion object {
        val NONE = VolumeFactors()

        fun compute(isDeload: Boolean, settings: Settings, reducedPct: Int?): VolumeFactors {
            val reduce = settings[SettingsCatalog.deloadReduce]
            val deloadPct = settings[SettingsCatalog.deloadFactorPct]
            val r = reducedPct ?: 100
            fun f(q: DeloadQuantity?): Int {
                val d = if (isDeload && q != null && q in reduce) deloadPct else 100
                return minOf(d, r)
            }
            return VolumeFactors(
                gtgSetsPct = f(DeloadQuantity.GTG_SETS),
                ladderCountPct = f(DeloadQuantity.LADDER_COUNT),
                densityDurationPct = f(DeloadQuantity.DENSITY_DURATION),
                shockSetsPct = f(DeloadQuantity.SHOCK_SETS),
                bssSetsPct = f(null),
            )
        }

        /** `max(1, roundHalfUp(base · pct / 100))` in Ganzzahlarithmetik. */
        fun scale(base: Int, pct: Int): Int = maxOf(1, roundHalfUp(base, pct))

        /** Kaufmännisch gerundet `base · pct / 100`. */
        fun roundHalfUp(base: Int, pct: Int): Int = (base * pct + 50) / 100
    }
}
