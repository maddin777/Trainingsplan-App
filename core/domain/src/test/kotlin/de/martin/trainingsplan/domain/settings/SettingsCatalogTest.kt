package de.martin.trainingsplan.domain.settings

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.model.DayType
import org.junit.jupiter.api.Test

/** /PF7001/ Katalog: Defaults gültig, Schlüssel eindeutig, Lesen fällt bei Fehlern auf Default zurück. */
class SettingsCatalogTest {

    @Test
    fun `all keys are unique and defaults are valid`() {
        val keys = SettingsCatalog.all.map { it.key }
        assertThat(keys.toSet().size).isEqualTo(keys.size)
        SettingsCatalog.all.forEach { k -> assertThat(k.validateAny(k.default)).isTrue() }
    }

    @Test
    fun `every scalar LE id of chapter 7 is covered`() {
        val expected = setOf(
            "LE080", "LE095", "LE170", "LE175", "LE176", "LE177", "LE210", "LE220", "LE230", "LE240", "LE250", "LE270",
            "LE320", "LE325", "LE330", "LE335", "LE340", "LE345", "LE350", "LE410", "LE415", "LE420", "LE425", "LE430",
            "LE440", "LE450", "LE455", "LE460", "LE510", "LE525", "LE530", "LE540", "LE550", "LE560", "LE610", "LE630",
            "LE635", "LE640", "LE645", "LE650", "LE720", "LE730", "LE810", "LE820", "LE825", "LE830", "LE835", "LE840",
            "LE845", "LE850", "LE855", "LE860", "LE865", "LE870", "LE885", "LE890", "LE895", "LE900", "LE905", "LE910",
            "LE915", "LE920", "LE940", "LE942", "LE948", "LE950", "LE952", "LE954", "LE956", "LE958", "LE960", "LE962",
            "LE964", "LE970", "LE977", "LE978", "LE980", "LE981", "LE982", "LE984", "LE986", "LE987", "LE988", "LE990",
            "LE991", "LE992", "LE993", "LE994", "LE995", "LE997", "LE998",
        )
        val covered = SettingsCatalog.all.map { it.leId }.toSet() + SettingsCatalog.tableSettings.map { it.leId }
        assertThat(expected.filter { it !in covered }).isEqualTo(emptyList())
    }

    @Test
    fun `missing or invalid values fall back to default`() {
        val s = Settings(
            mapOf(
                "setSize.percent" to "55",
                "gtg.targetSets" to "99", // außerhalb 2–12
                "setSize.rounding" to "\"BOGUS\"",
                "gtg.minGapMin" to "kein json",
            ),
        )
        assertThat(s[SettingsCatalog.setSizePercent]).isEqualTo(55)
        assertThat(s[SettingsCatalog.gtgTargetSets]).isEqualTo(5)
        assertThat(s[SettingsCatalog.setSizeRounding]).isEqualTo(Rounding.FLOOR)
        assertThat(s[SettingsCatalog.gtgMinGapMin]).isEqualTo(15)
        assertThat(s[SettingsCatalog.deloadFactorPct]).isEqualTo(50)
    }

    @Test
    fun `step validation`() {
        assertThat(SettingsCatalog.setSizePercent.validate(52)).isFalse()
        assertThat(SettingsCatalog.shockRestSec.validate(75)).isTrue()
        assertThat(SettingsCatalog.shockRestSec.validate(80)).isFalse()
    }

    @Test
    fun `nullable values can be switched off and stay off`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.deloadEveryWeeks, null)
        assertThat(s[SettingsCatalog.deloadEveryWeeks]).isNull()
        assertThat(Settings.DEFAULTS[SettingsCatalog.deloadEveryWeeks]).isEqualTo(4)
        assertThat(Settings.DEFAULTS[SettingsCatalog.densitySetSizeBss]).isEqualTo(5)
        assertThat(Settings.DEFAULTS[SettingsCatalog.densitySetSizePush]).isNull()
    }

    @Test
    fun `enum sets roundtrip`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.gtgDayTypes, setOf(DayType.LIGHT))
        assertThat(s[SettingsCatalog.gtgDayTypes]).isEqualTo(setOf(DayType.LIGHT))
        assertThat(Settings.DEFAULTS[SettingsCatalog.gtgDayTypes]).containsExactlyInAnyOrder(DayType.LIGHT, DayType.MEDIUM, DayType.HEAVY)
        // REST ist für GtG nicht zulässig
        assertThat(SettingsCatalog.gtgDayTypes.validate(setOf(DayType.REST))).isFalse()
    }

    @Test
    fun `reentry tiers default and validation`() {
        val tiers = Settings.DEFAULTS[SettingsCatalog.pauseReentryTiers]
        assertThat(tiers.size).isEqualTo(3)
        assertThat(tiers.last().maxDays).isNull()
        val roundtrip = SettingsCatalog.pauseReentryTiers.decode(SettingsCatalog.pauseReentryTiers.encodeToString(tiers))
        assertThat(roundtrip).isEqualTo(tiers)
        assertThat(SettingsCatalog.pauseReentryTiers.validate(listOf(ReentryTier(5, 50, false)))).isFalse()
    }

    @Test
    fun `cross validation and dependent updates`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.gtgTargetSets, 8)
        assertThat(SettingsCatalog.crossValidate(s, SettingsCatalog.gtgMinSetsFulfilled, 8)).isTrue()
        assertThat(SettingsCatalog.crossValidate(s.with(SettingsCatalog.gtgTargetSets, 6), SettingsCatalog.gtgMinSetsFulfilled, 7)).isFalse()
        assertThat(SettingsCatalog.crossValidate(s, SettingsCatalog.ladderPullTopRung, 4)).isFalse()
        // Variante PULLUP → ROW: oberste Sprosse war Default 3 → neuer Default 5
        assertThat(SettingsCatalog.dependentUpdates(s, SettingsCatalog.ladderPullVariant, PullVariant.ROW))
            .isEqualTo(mapOf<SettingKey<*>, Any?>(SettingsCatalog.ladderPullTopRung to 5))
        val row4 = s.with(SettingsCatalog.ladderPullVariant, PullVariant.ROW).with(SettingsCatalog.ladderPullTopRung, 4)
        assertThat(SettingsCatalog.dependentUpdates(row4, SettingsCatalog.ladderPullVariant, PullVariant.PULLUP))
            .isEqualTo(mapOf<SettingKey<*>, Any?>(SettingsCatalog.ladderPullTopRung to 3))
        val row2 = s.with(SettingsCatalog.ladderPullVariant, PullVariant.ROW).with(SettingsCatalog.ladderPullTopRung, 2)
        assertThat(SettingsCatalog.dependentUpdates(row2, SettingsCatalog.ladderPullVariant, PullVariant.PULLUP)).isEqualTo(emptyMap())
    }

    @Test
    fun `every group G01 to G14 has entries`() {
        SettingGroup.entries.filter { it != SettingGroup.INTERNAL }.forEach { g ->
            val n = SettingsCatalog.inGroup(g).size + SettingsCatalog.tableSettings.count { it.group == g }
            assertThat(n > 0).isTrue()
        }
    }

    @Test
    fun `all counts can be set to one`() {
        listOf(
            SettingsCatalog.gtgTargetSets, SettingsCatalog.gtgMinSetsFulfilled, SettingsCatalog.gtgTechCheckN,
            SettingsCatalog.ladderPushTopRung, SettingsCatalog.ladderPullTopRung, SettingsCatalog.ladderCount,
            SettingsCatalog.densityDurationMin, SettingsCatalog.densitySetSizeBss, SettingsCatalog.densitySetSizePush,
            SettingsCatalog.densitySetSizePull, SettingsCatalog.densitySetSizeSquat, SettingsCatalog.shockSets,
            SettingsCatalog.shockReps, SettingsCatalog.setSizeMin, SettingsCatalog.bssSets,
        ).forEach { k -> assertThat(k.validateAny(1), name = k.key).isTrue() }
    }

    @Test
    fun `lowering the set target pulls fulfilled-at down with it`() {
        val updates = SettingsCatalog.dependentUpdates(Settings.DEFAULTS, SettingsCatalog.gtgTargetSets, 1)
        assertThat(updates[SettingsCatalog.gtgMinSetsFulfilled]).isEqualTo(1)
        assertThat(SettingsCatalog.crossValidate(Settings.DEFAULTS, SettingsCatalog.gtgTargetSets, 1)).isTrue()
    }
}
