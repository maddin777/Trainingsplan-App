package de.martin.trainingsplan.domain.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.gtg.GtgTarget
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.model.Movement
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** /PF5030/ /PF5040/ Tagesprogramm. */
class DayProgramBuilderTest {
    private val mon = TestData.MONDAY
    private val days = TestData.standardDays().associateBy { it.dayOfWeek }

    private fun build(
        date: LocalDate,
        type: DayType? = days.getValue(date.dayOfWeek).dayType,
        settings: Settings = Settings.DEFAULTS,
        isDeload: Boolean = false,
        statuses: List<DayItemStatus> = emptyList(),
        weekIndex: Int = 0,
        templateDay: TemplateDay = days.getValue(date.dayOfWeek),
        exercises: List<de.martin.trainingsplan.domain.model.Exercise> = TestData.exercises,
    ): DayProgram {
        val planned = templateDay.dayType
        val eff = if (type == null) EffectiveDay(planned, null, paused = true, source = DayTypeSource.PAUSE)
        else EffectiveDay(planned, type, source = if (type == planned) DayTypeSource.PLAN else DayTypeSource.MANUAL)
        return DayProgramBuilder.build(
            DayProgramInput(
                date, eff, isDeload, VolumeFactors.compute(isDeload, settings, null), settings, templateDay,
                exercises, statuses, weekIndex,
            ),
        )
    }

    private fun keys(p: DayProgram) = p.blocks.map { it.itemKey }

    @Test
    fun `heavy day - GTG, SHOCK, LADDER, BSS in this order`() {
        val p = build(mon)
        assertThat(keys(p)).containsExactly("GTG", "SHOCK", "LADDER", "BSS")
        assertThat((p.blocks[1] as ProgramBlock.Shock).exerciseId).isEqualTo("ex-jump-squat")
        val ladder = p.blocks[2] as ProgramBlock.Ladder
        assertThat(ladder.ladderCount).isEqualTo(5)
        assertThat(ladder.pushTopRung).isEqualTo(5)
        assertThat(ladder.pullTopRung).isEqualTo(3)
        assertThat((p.blocks[3] as ProgramBlock.Bss).setsPerSide).isEqualTo(3)
        assertThat(build(mon.plusDays(5)).blocks.filterIsInstance<ProgramBlock.Shock>().single().exerciseId).isEqualTo("ex-explosive-pushup")
    }

    @Test
    fun `leg shock exercise replaces BSS block, upper body shock keeps it`() {
        val jump = TestData.exercise("ex-jump-squat", "jump_squat", Movement.PLYO, null, gtgCapable = false, gtgEnabled = false, densityCapable = false, sortOrder = 50)
        val expl = TestData.exercise("ex-explosive-pushup", "explosive_pushup", Movement.PLYO, null, gtgCapable = false, gtgEnabled = false, densityCapable = false, sortOrder = 60)
        val all = TestData.exercises + jump + expl
        assertThat(keys(build(mon, exercises = all))).containsExactly("GTG", "SHOCK", "LADDER")
        assertThat(keys(build(mon.plusDays(5), exercises = all))).containsExactly("GTG", "SHOCK", "LADDER", "BSS")
    }

    @Test
    fun `GTG contains active exercises push and pull only (squat off by default)`() {
        val gtg = build(mon).gtg!!
        assertThat(gtg.items.map { it.exerciseId }).containsExactly("ex-push", "ex-pull")
        assertThat(gtg.items.first().target).isEqualTo(GtgTarget(5, 5))
    }

    @Test
    fun `medium day - GTG + density with fixed exercise on Tuesday`() {
        val p = build(mon.plusDays(1))
        assertThat(keys(p)).containsExactly("GTG", "DENSITY")
        val d = p.blocks[1] as ProgramBlock.Density
        assertThat(d.exerciseId).isEqualTo("ex-bss")
        assertThat(d.durationMin).isEqualTo(15)
    }

    @Test
    fun `sunday density alternates weekly starting with push`() {
        val sun = mon.plusDays(6)
        fun ex(i: Int, s: Settings = Settings.DEFAULTS) =
            (build(sun, weekIndex = i, settings = s).blocks[1] as ProgramBlock.Density).exerciseId
        assertThat(ex(0)).isEqualTo("ex-push")
        assertThat(ex(1)).isEqualTo("ex-pull")
        assertThat(ex(2)).isEqualTo("ex-push")
        val noAlt = Settings.DEFAULTS.with(SettingsCatalog.densityAlternateWeekly, false)
        assertThat(ex(1, noAlt)).isEqualTo("ex-push")
    }

    @Test
    fun `light day - GTG + technique check`() {
        assertThat(keys(build(mon.plusDays(2)))).containsExactly("GTG", "TECH_CHECK")
    }

    @Test
    fun `rest day - rest info, interim review, joint check and no GTG`() {
        assertThat(keys(build(mon.plusDays(3)))).containsExactly("REST_INFO", "INTERIM_REVIEW", "JOINT_CHECK")
    }

    @Test
    fun `paused day has no blocks`() {
        assertThat(build(mon, type = null).blocks).isEmpty()
    }

    @Test
    fun `GTG respects day type setting`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.gtgDayTypes, setOf(DayType.HEAVY))
        assertThat(keys(build(mon.plusDays(2), settings = s))).containsExactly("TECH_CHECK")
    }

    @Test
    fun `heavy template without shock exercise omits SHOCK`() {
        val noShock = TemplateDay(DayOfWeek.MONDAY, DayType.HEAVY, shockExerciseId = null)
        assertThat(keys(build(mon, templateDay = noShock))).containsExactly("GTG", "LADDER", "BSS")
    }

    @Test
    fun `day raised to medium where template knows no density uses fallback`() {
        // Mittwoch (leicht) manuell auf mittel
        val p = build(mon.plusDays(2), type = DayType.MEDIUM)
        assertThat((p.blocks[1] as ProgramBlock.Density).exerciseId).isEqualTo("ex-bss")
        // Donnerstag (Ruhe) auf schwer → Schock-Ersatz
        val q = build(mon.plusDays(3), type = DayType.HEAVY)
        assertThat((q.blocks[1] as ProgramBlock.Shock).exerciseId).isEqualTo("ex-jump-squat")
    }

    @Test
    fun `heavy lowered to medium drops shock and ladder`() {
        assertThat(keys(build(mon, type = DayType.MEDIUM))).containsExactly("GTG", "DENSITY")
    }

    @Test
    fun `deload reduces volumes (LF422)`() {
        val p = build(mon, isDeload = true)
        assertThat(p.gtg!!.items.first().target).isEqualTo(GtgTarget(3, 3))
        assertThat((p.blocks[1] as ProgramBlock.Shock).sets).isEqualTo(3)
        assertThat((p.blocks[2] as ProgramBlock.Ladder).ladderCount).isEqualTo(3)
        assertThat((build(mon.plusDays(1), isDeload = true).blocks[1] as ProgramBlock.Density).durationMin).isEqualTo(8)
    }

    @Test
    fun `item status is carried into blocks`() {
        val st = listOf(
            DayItemStatus(mon, ItemKeys.gtg("ex-push"), ItemStatus.SKIPPED_TODAY),
            DayItemStatus(mon, ItemKeys.SHOCK, ItemStatus.DONE),
            DayItemStatus(mon.plusDays(1), ItemKeys.LADDER, ItemStatus.DONE), // anderer Tag
        )
        val p = build(mon, statuses = st)
        assertThat(p.gtg!!.items.first().status).isEqualTo(ItemStatus.SKIPPED_TODAY)
        assertThat(p.blocks[1].status).isEqualTo(ItemStatus.DONE)
        assertThat(p.blocks[2].status).isEqualTo(ItemStatus.OPEN)
    }

    @Test
    fun `no GTG block when no exercise is active`() {
        val p = DayProgramBuilder.build(
            DayProgramInput(
                mon, EffectiveDay(DayType.LIGHT, DayType.LIGHT), false, VolumeFactors.NONE, Settings.DEFAULTS,
                days.getValue(DayOfWeek.WEDNESDAY), TestData.exercises.map { it.copy(gtgEnabled = false) }, emptyList(), 0,
            ),
        )
        assertThat(p.gtg).isNull()
        assertThat(p.blocks.single()).isInstanceOf(ProgramBlock.TechCheck::class)
        assertThat(DayProgramBuilder.gtgExercises(TestData.exercises).all { it.gtgEnabled }).isTrue()
    }
}
