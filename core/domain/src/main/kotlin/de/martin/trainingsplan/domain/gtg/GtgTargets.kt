package de.martin.trainingsplan.domain.gtg

import de.martin.trainingsplan.domain.plan.VolumeFactors
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/**
 * /PF5310/ Satzziel je Übung und Tag: `n = max(1, roundHalfUp(S · f))`,
 * `m = min(n, max(1, roundHalfUp(M · f)))` mit S = /LE320/, M = /LE325/, f = Faktor „Satzanzahl verteilt".
 * „Tag erfüllt" bei ≥ m Sätzen. Erfüllt /LF230/, /LE320/, /LE325/.
 */
data class GtgTarget(val target: Int, val fulfilledAt: Int) {
    fun isFulfilled(done: Int) = done >= fulfilledAt
    fun isReached(done: Int) = done >= target

    companion object {
        fun compute(targetSets: Int, minSetsFulfilled: Int, factorPct: Int): GtgTarget {
            val n = VolumeFactors.scale(targetSets, factorPct)
            val m = minOf(n, VolumeFactors.scale(minSetsFulfilled, factorPct))
            return GtgTarget(n, m)
        }

        fun compute(settings: Settings, factorPct: Int): GtgTarget =
            compute(settings[SettingsCatalog.gtgTargetSets], settings.gtgMinSetsFulfilledEffective, factorPct)
    }
}
