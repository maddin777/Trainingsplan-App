package de.martin.trainingsplan.domain.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Eigene Zusammenstellung der Tagestypen und freie Satzblöcke. */
class DayCompositionTest {
    private val mon = TestData.MONDAY
    private val days = TestData.standardDays().associateBy { it.dayOfWeek }
    private val jump = TestData.exercise("ex-jump-squat", "jump_squat", Movement.PLYO, null, gtgCapable = false, gtgEnabled = false, densityCapable = false, sortOrder = 50)

    private fun settings(vararg values: Pair<String, String>) = Settings(mapOf(*values))

    private fun custom(type: DayType, blocks: List<BlockSpec>, from: LocalDate = mon) =
        DayComposition.key(type)!!.let { key -> settings(key.key to key.encodeAny(DayComposition.store(null, from, blocks))) }

    private fun build(
        date: LocalDate, type: DayType, settings: Settings = Settings.DEFAULTS, volume: VolumeFactors? = null,
        statuses: List<de.martin.trainingsplan.domain.model.DayItemStatus> = emptyList(),
    ): DayProgram {
        val template = days.getValue(date.dayOfWeek)
        val eff = EffectiveDay(template.dayType, type, source = DayTypeSource.MANUAL)
        return DayProgramBuilder.build(
            DayProgramInput(
                date, eff, false, volume ?: VolumeFactors.compute(false, settings, null), settings, template,
                TestData.exercises + jump, statuses, 0,
            ),
        )
    }

    private fun keys(p: DayProgram) = p.blocks.map { it.itemKey }
    private val squats = BlockSpec.Sets("ex-squat", 2, 10, 60)

    @Test
    fun `without own selection the program is unchanged`() {
        assertThat(keys(build(mon, DayType.HEAVY))).containsExactly("GTG", "SHOCK", "LADDER")
        assertThat(keys(build(mon.plusDays(1), DayType.MEDIUM))).containsExactly("GTG", "DENSITY")
        assertThat(keys(build(mon.plusDays(2), DayType.LIGHT))).containsExactly("GTG", "TECH_CHECK")
    }

    @Test
    fun `own selection and order apply per day type only`() {
        val s = custom(DayType.LIGHT, listOf(squats, BlockSpec.Gtg))
        assertThat(keys(build(mon.plusDays(2), DayType.LIGHT, s))).containsExactly("SET:ex-squat#1", "GTG")
        assertThat(keys(build(mon.plusDays(1), DayType.MEDIUM, s))).containsExactly("GTG", "DENSITY")
    }

    @Test
    fun `days before the change keep the old program`() {
        val s = custom(DayType.LIGHT, listOf(squats), from = mon.plusDays(4))
        assertThat(keys(build(mon.plusDays(2), DayType.LIGHT, s))).containsExactly("GTG", "TECH_CHECK")
        assertThat(keys(build(mon.plusDays(4), DayType.LIGHT, s))).containsExactly("SET:ex-squat#1")
    }

    @Test
    fun `reset returns to default from that day on`() {
        val raw = DayComposition.store(null, mon, listOf(squats))
        val reset = DayComposition.store(raw, mon.plusDays(2), null)
        val s = settings(SettingsCatalog.blocksLight.key to SettingsCatalog.blocksLight.encodeAny(reset))
        assertThat(DayComposition.of(s, DayType.LIGHT, mon.plusDays(1))).containsExactly(squats)
        assertThat(DayComposition.of(s, DayType.LIGHT, mon.plusDays(2))).isEqualTo(DayComposition.default(DayType.LIGHT))
    }

    @Test
    fun `long history keeps the oldest day unchanged and stays storable`() {
        var raw: String? = null
        repeat(200) { raw = DayComposition.store(raw, mon.plusDays(it.toLong()), listOf(squats, BlockSpec.Gtg)) }
        val key = SettingsCatalog.blocksHeavy
        assertThat(key.validate(raw)).isTrue()
        val s = settings(key.key to key.encodeAny(raw))
        assertThat(DayComposition.of(s, DayType.HEAVY, mon)).containsExactly(squats, BlockSpec.Gtg)
    }

    @Test
    fun `identical set blocks get distinct keys`() {
        val p = build(mon, DayType.HEAVY, custom(DayType.HEAVY, listOf(squats, squats)))
        assertThat(keys(p)).containsExactly("SET:ex-squat#1", "SET:ex-squat#2")
    }

    @Test
    fun `leg rule drops split squats after leg shock and can be switched off`() {
        val blocks = listOf(BlockSpec.Shock, BlockSpec.Bss)
        val on = custom(DayType.HEAVY, blocks)
        assertThat(keys(build(mon, DayType.HEAVY, on))).containsExactly("SHOCK")
        val off = on.with(SettingsCatalog.bssLegRule, false).with(SettingsCatalog.bssSets, 1)
        val p = build(mon, DayType.HEAVY, off)
        assertThat(keys(p)).containsExactly("SHOCK", "BSS")
        assertThat((p.blocks[1] as ProgramBlock.Bss).setsPerSide).isEqualTo(1)
    }

    @Test
    fun `volume reduction applies to a set block`() {
        val s = custom(DayType.LIGHT, listOf(BlockSpec.Sets("ex-squat", 4, 10, 60)))
        val status = de.martin.trainingsplan.domain.model.DayItemStatus(
            mon.plusDays(2), "SET:ex-squat#1", de.martin.trainingsplan.domain.model.ItemStatus.OPEN, volumePct = 50,
        )
        val block = build(mon.plusDays(2), DayType.LIGHT, s, statuses = listOf(status)).blocks.single() as ProgramBlock.SetBlock
        assertThat(block.sets).isEqualTo(2)
    }

    @Test
    fun `medium and heavy take their own selection and order`() {
        assertThat(keys(build(mon.plusDays(1), DayType.MEDIUM, custom(DayType.MEDIUM, listOf(BlockSpec.Density, squats, BlockSpec.Gtg)))))
            .containsExactly("DENSITY", "SET:ex-squat#1", "GTG")
        assertThat(keys(build(mon, DayType.HEAVY, custom(DayType.HEAVY, listOf(BlockSpec.Ladder, BlockSpec.Shock)))))
            .containsExactly("LADDER", "SHOCK")
    }

    @Test
    fun `default has no GTG for a day type excluded by the setting`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.gtgDayTypes, setOf(DayType.HEAVY))
        assertThat(DayComposition.of(s, DayType.LIGHT, mon)).containsExactly(BlockSpec.TechCheck)
    }

    @Test
    fun `deactivated exercise keeps its block on days that have progress`() {
        val s = custom(DayType.LIGHT, listOf(BlockSpec.Sets("ex-gone", 2, 10, 60)))
        assertThat(keys(build(mon.plusDays(2), DayType.LIGHT, s))).isEqualTo(emptyList<String>())
        val row = de.martin.trainingsplan.domain.model.DayItemStatus(
            mon.plusDays(2), "SET:ex-gone#1", de.martin.trainingsplan.domain.model.ItemStatus.OPEN,
        )
        assertThat(keys(build(mon.plusDays(2), DayType.LIGHT, s, statuses = listOf(row)))).containsExactly("SET:ex-gone#1")
    }
}
