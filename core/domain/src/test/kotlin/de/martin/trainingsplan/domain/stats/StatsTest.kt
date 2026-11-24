package de.martin.trainingsplan.domain.stats

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.activity.ActivityLoad
import de.martin.trainingsplan.domain.activity.LoadConflictDetector
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.LoadArea
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSet
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.AdjustBlockUseCase
import de.martin.trainingsplan.domain.usecase.TestEnv
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalTime

/** /PF5860/ Erledigungsgrad, /PF5870/ Summen, /PF5880/ Reihen, /PF5720/ /PF5740/ Belastung. */
class StatsTest {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock)
    private val mon = TestData.MONDAY

    private fun entry(id: String, template: String, intensity: Intensity, date: java.time.LocalDate = mon, status: ActivityStatus = ActivityStatus.DONE) =
        ActivityEntry(id, template, date, null, "Europe/Berlin", 60, intensity, status = status, createdAt = clock.now())

    @Test
    fun `completion averages gtg and sessions, rest and pause have none`() = runTest {
        // Mittwoch leicht: nur GtG (2 Übungen, m = 5); TECH_CHECK zählt nicht
        val wed = mon.plusDays(2)
        clock.setLocal(wed, LocalTime.of(8, 0))
        repeat(5) { env.logSet("ex-push"); clock.advanceBy(Duration.ofMinutes(20)) }
        repeat(2) { env.logSet("ex-pull"); clock.advanceBy(Duration.ofMinutes(20)) }
        val ctx = env.observeContext.snapshot(wed, wed)
        val logs = env.observeLogs.snapshot(wed, wed)
        assertThat(CompletionCalculator.compute(ctx.program(wed), logs)).isEqualTo((1.0 + 0.4) / 2)

        // Montag schwer: GtG 0, Schock abgebrochen mit Satz 0,5, Leiter/BSS offen 0
        env.sessions.saveShockSession(
            ShockSession("s", mon, "ex-jump-squat", "st", null, 5, 5, 90, clock.now(), null, "Europe/Berlin", SessionStatus.ABORTED,
                listOf(ShockSet("x", "s", 1, 3, ShockSetEnd.MANUAL, null, clock.now()))),
        )
        val c2 = env.observeContext.snapshot(mon, mon)
        val v = CompletionCalculator.compute(c2.program(mon), env.observeLogs.snapshot(mon, mon))!!
        assertThat(v).isEqualTo(0.5 / 5) // GtG push, GtG pull, Schock, Leiter, BSS

        val thu = mon.plusDays(3)
        assertThat(CompletionCalculator.compute(env.observeContext.snapshot(thu, thu).program(thu), TrainingLogs())).isNull()
    }

    @Test
    fun `history marks today and caches completion`() = runTest {
        env.ensureDay(mon)
        env.logSet("ex-push")
        env.updateCompletion(mon)
        assertThat(env.plan.days.value[mon]!!.completion!! > 0.0).isTrue()
        val days = env.observeHistory(mon, mon.plusDays(6)).first()
        assertThat(days.size).isEqualTo(7)
        assertThat(days[1].completion).isNull() // Zukunft
        assertThat(days[3].effective).isEqualTo(DayType.REST)
    }

    @Test
    fun `summaries and series`() {
        val t1 = MaxTest("m1", "ex-push", "st-push-floor", mon, clock.now(), "Europe/Berlin", 10, 50, "FLOOR", 5, MaxTestReason.MANUAL, InputMode.NUMBER, null)
        val t2 = t1.copy(id = "m2", stageId = "st-push-feet-elevated", date = mon.plusDays(7), performedAt = clock.now().plusSeconds(86400 * 7), cleanReps = 8, computedSetSize = 4)
        val series = ProgressSeries.maxSeries("ex-push", listOf(t2, t1))
        assertThat(series.map { it.value }).containsExactly(10.0, 8.0)
        assertThat(series[1].marker).isTrue()
        assertThat(ProgressSeries.clip(series, ChartRange.WEEKS_4, mon.plusDays(40)).size).isEqualTo(0)

        val logs = TrainingLogs(activities = listOf(entry("a", "act-cycling", Intensity.HARD), entry("b", "act-swimming", Intensity.LIGHT), entry("c", "act-cycling", Intensity.HARD, status = ActivityStatus.NOT_HAPPENED)))
        val s = Summaries.of(mon, mon.plusDays(6), logs, TestData.activityTemplates.associateBy { it.id })
        assertThat(s.activities.count).isEqualTo(2)
        assertThat(s.activities.durationMin).isEqualTo(120)
        assertThat(s.activities.areas[LoadArea.LEGS]).isEqualTo(LoadLevel.HIGH)
        val perMonth = ActivityStats.perMonth(logs.activities, TestData.activityTemplates.associateBy { it.id })
        assertThat(perMonth.sumOf { it.count }).isEqualTo(2)
    }

    @Test
    fun `effective load and load conflicts`() {
        assertThat(ActivityLoad.effective(TestData.cycling.profile, Intensity.HARD).legs).isEqualTo(LoadLevel.HIGH)
        assertThat(ActivityLoad.effective(TestData.cycling.profile, Intensity.LIGHT).legs).isEqualTo(LoadLevel.LIGHT)
        assertThat(ActivityLoad.effective(TestData.cycling.profile, Intensity.HARD).push).isEqualTo(LoadLevel.NONE)
        assertThat(ActivityLoad.intensityOfEffort(3)).isEqualTo(Intensity.LIGHT)
        assertThat(ActivityLoad.intensityOfEffort(7)).isEqualTo(Intensity.HARD)

        val ex = (TestData.exercises + listOf(
            TestData.exercise("ex-bss", "bss", Movement.LEGS, "st-bss", gtgCapable = false, gtgEnabled = false),
            TestData.exercise("ex-jump-squat", "jump_squat", Movement.PLYO, "st-js", gtgCapable = false, gtgEnabled = false, densityCapable = false),
            TestData.exercise("ex-explosive-pushup", "explosive_pushup", Movement.PLYO, "st-ep", gtgCapable = false, gtgEnabled = false, densityCapable = false),
        )).associateBy { it.id }
        val blocks = listOf(
            ProgramBlock.Shock("ex-jump-squat", 5, 5, 90, ItemStatus.OPEN),
            ProgramBlock.Ladder(5, 5, 3, LadderOrder.ALTERNATE, ItemStatus.OPEN),
            ProgramBlock.Bss(3, ItemStatus.OPEN),
        )
        val templates = TestData.activityTemplates.associateBy { it.id }
        // harte Radeinheit am Vortag → Schock (Beine) und BSS
        val c = LoadConflictDetector.detect(mon, blocks, ex, listOf(entry("r", "act-cycling", Intensity.HARD, mon.minusDays(1))), templates)
        assertThat(c.map { it.itemKey }).containsExactly(ItemKeys.SHOCK, ItemKeys.BSS)
        assertThat(c.first().replacements).containsExactly("ex-explosive-pushup")
        // mittlere Radeinheit oder „nicht stattgefunden" → kein Konflikt
        assertThat(LoadConflictDetector.detect(mon, blocks, ex, listOf(entry("r", "act-cycling", Intensity.MEDIUM)), templates).isEmpty()).isTrue()
        assertThat(LoadConflictDetector.detect(mon, blocks, ex, listOf(entry("r", "act-cycling", Intensity.HARD, status = ActivityStatus.NOT_HAPPENED)), templates).isEmpty()).isTrue()
        // hartes Schwimmen → Ziehen/Schultern hoch → Leitern
        val sw = LoadConflictDetector.detect(mon, blocks, ex, listOf(entry("s", "act-swimming", Intensity.HARD)), templates)
        assertThat(sw.map { it.itemKey }).containsExactly(ItemKeys.LADDER)
        assertThat(sw.first().replacements.isEmpty()).isTrue()
        assertThat(sw.first().areas).isEqualTo(setOf(LoadArea.PULL_SHOULDERS))
    }

    @Test
    fun `block override and volume reduction from the load check`() = runTest {
        val adjust = AdjustBlockUseCase(env.plan, env.bus)
        adjust.replaceExercise(mon, ItemKeys.SHOCK, "ex-explosive-pushup")
        adjust.reduceVolume(mon, ItemKeys.LADDER, AdjustBlockUseCase.REDUCED_BLOCK_PCT)
        val p = env.observeContext.snapshot(mon, mon).program(mon)
        assertThat(p.blocks.filterIsInstance<ProgramBlock.Shock>().single().exerciseId).isEqualTo("ex-explosive-pushup")
        assertThat(p.blocks.filterIsInstance<ProgramBlock.Ladder>().single().ladderCount).isEqualTo(3) // 5 × 50 % = 2,5 → 3
    }
}
