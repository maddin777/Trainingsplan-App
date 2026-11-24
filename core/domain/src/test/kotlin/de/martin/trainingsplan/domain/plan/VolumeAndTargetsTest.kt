package de.martin.trainingsplan.domain.plan

import assertk.assertThat
import assertk.assertions.isEqualTo
import de.martin.trainingsplan.domain.gtg.GtgTarget
import de.martin.trainingsplan.domain.settings.DeloadQuantity
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import org.junit.jupiter.api.Test

/** /PF5310/ Satzziel und /PF5630/ Volumenfaktoren; Werte aus /LF422/. */
class VolumeAndTargetsTest {

    /** Die Rechenregeln werden mit 8 Tagessätzen geprüft; der Standard der App ist seit 16.11.2026 5. */
    private val d8 = Settings.DEFAULTS.with(SettingsCatalog.gtgTargetSets, 8)

    @Test
    fun `default is 5 sets fulfilled at 5`() {
        assertThat(GtgTarget.compute(Settings.DEFAULTS, 100)).isEqualTo(GtgTarget(5, 5))
    }

    @Test
    fun `normal week targets 8 sets fulfilled at 5`() {
        val t = GtgTarget.compute(d8, 100)
        assertThat(t).isEqualTo(GtgTarget(8, 5))
    }

    @Test
    fun `deload defaults - GtG 4 (fulfilled 3), 3 ladders, 8 min density, 3 shock sets`() {
        val f = VolumeFactors.compute(isDeload = true, settings = d8, reducedPct = null)
        assertThat(GtgTarget.compute(d8, f.gtgSetsPct)).isEqualTo(GtgTarget(4, 3))
        assertThat(VolumeFactors.scale(5, f.ladderCountPct)).isEqualTo(3)
        assertThat(VolumeFactors.scale(15, f.densityDurationPct)).isEqualTo(8)
        assertThat(VolumeFactors.scale(5, f.shockSetsPct)).isEqualTo(3)
        // BSS-Sätze werden durch Deload nicht reduziert, nur durch reduzierten Modus
        assertThat(f.bssSetsPct).isEqualTo(100)
    }

    @Test
    fun `deload only affects enabled quantities`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.deloadReduce, setOf(DeloadQuantity.GTG_SETS))
        val f = VolumeFactors.compute(true, s, null)
        assertThat(f.gtgSetsPct).isEqualTo(50)
        assertThat(f.ladderCountPct).isEqualTo(100)
    }

    @Test
    fun `reduced mode and deload use minimum, not product`() {
        val f = VolumeFactors.compute(true, Settings.DEFAULTS, 75)
        assertThat(f.gtgSetsPct).isEqualTo(50)
        assertThat(f.bssSetsPct).isEqualTo(75)
        val g = VolumeFactors.compute(false, Settings.DEFAULTS, 75)
        assertThat(g.gtgSetsPct).isEqualTo(75)
        assertThat(GtgTarget.compute(d8, g.gtgSetsPct)).isEqualTo(GtgTarget(6, 4))
    }

    @Test
    fun `m never exceeds n and minimum is 1`() {
        assertThat(GtgTarget.compute(5, 5, 10)).isEqualTo(GtgTarget(1, 1))
        val s = Settings.DEFAULTS.with(SettingsCatalog.gtgTargetSets, 5).with(SettingsCatalog.gtgMinSetsFulfilled, 8)
        assertThat(GtgTarget.compute(s, 100)).isEqualTo(GtgTarget(5, 5))
    }

    @Test
    fun `integer half up rounding`() {
        assertThat(VolumeFactors.roundHalfUp(5, 50)).isEqualTo(3) // 2,5 → 3
        assertThat(VolumeFactors.roundHalfUp(15, 55)).isEqualTo(8) // 8,25 → 8
        assertThat(VolumeFactors.roundHalfUp(11, 55)).isEqualTo(6) // 6,05 → 6
    }
}
