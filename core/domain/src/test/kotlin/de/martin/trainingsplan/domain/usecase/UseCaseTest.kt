package de.martin.trainingsplan.domain.usecase

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.progression.StageDirection
import de.martin.trainingsplan.domain.progression.StageSuggestion
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

/** Use Cases M1/M2 mit FakeClock und In-Memory-Repositories (/PF8020/, /PF8030/). */
class UseCaseTest {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock)

    // ---------------- Abhaken / Mindestabstand (/PF5320/) ----------------

    @Test
    fun `logging a set uses computed set size and flags early sets`() = runTest {
        env.recordMax("ex-push", "st-push-floor", 15, InputMode.COUNTER)
        val first = env.logSet("ex-push")!!
        assertThat(first.set.plannedReps).isEqualTo(7)
        assertThat(first.set.actualReps).isEqualTo(7)
        assertThat(first.belowMinGap).isFalse()

        clock.advanceBy(Duration.ofMinutes(14).plusSeconds(59))
        val second = env.logSet("ex-push", actualReps = 5)!!
        assertThat(second.belowMinGap).isTrue()
        assertThat(second.set.actualReps).isEqualTo(5)
        assertThat(second.doneToday).isEqualTo(2) // Satz zählt trotzdem

        clock.advanceBy(Duration.ofMinutes(15))
        assertThat(env.logSet("ex-push")!!.belowMinGap).isFalse()
        // andere Übung hat eigenen Abstand
        assertThat(env.logSet("ex-pull")!!.belowMinGap).isFalse()
    }

    @Test
    fun `min gap honours the setting`() = runTest {
        env.settings.set(SettingsCatalog.gtgMinGapMin, 30)
        env.logSet("ex-push")
        clock.advanceBy(Duration.ofMinutes(20))
        assertThat(env.logSet("ex-push")!!.belowMinGap).isTrue()
    }

    @Test
    fun `set after midnight belongs to the new date but gap spans midnight`() = runTest {
        clock.setLocal(TestData.MONDAY, LocalTime.of(23, 55))
        env.logSet("ex-push")
        clock.advanceBy(Duration.ofMinutes(10))
        val r = env.logSet("ex-push")!!
        assertThat(r.set.date).isEqualTo(TestData.MONDAY.plusDays(1))
        assertThat(r.belowMinGap).isTrue()
        assertThat(r.doneToday).isEqualTo(1)
    }

    @Test
    fun `undo deletes only sets of today`() = runTest {
        val r = env.logSet("ex-push")!!
        assertThat(env.deleteSet(r.set.id)).isTrue()
        assertThat(env.gtg.sets.value).hasSize(0)
        val y = env.logSet("ex-push")!!
        clock.advanceBy(Duration.ofDays(1))
        assertThat(env.deleteSet(y.set.id)).isFalse()
        assertThat(env.gtg.sets.value).hasSize(1)
    }

    @Test
    fun `gtg overview counts sets, fulfilment and skip`() = runTest {
        repeat(5) {
            env.logSet("ex-push")
            clock.advanceBy(Duration.ofMinutes(20))
        }
        env.skipGtg("ex-pull", true)
        val o = env.observeGtg(TestData.MONDAY).first()
        val push = o.exercises.first { it.exercise.id == "ex-push" }
        assertThat(push.done).isEqualTo(5)
        assertThat(push.isFulfilled).isTrue()
        assertThat(push.isTargetReached).isFalse()
        assertThat(o.exercises.first { it.exercise.id == "ex-pull" }.isSkipped).isTrue()
        // Ruhetag (Donnerstag) → keine verteilten Sätze
        assertThat(env.observeGtg(TestData.MONDAY.plusDays(3)).first().exercises).hasSize(0)
    }

    // ---------------- Max-Test und Stufenwechsel (/PF5230/, /PF5560/) ----------------

    @Test
    fun `max test fulfils open requests and suggests stage up`() = runTest {
        env.maxTests.addRequest(MaxTestRequest("rq", "ex-pull", MaxTestReason.AFTER_DELOAD, TestData.MONDAY, null, null))
        val r = env.recordMax("ex-pull", "st-pull-row", 16, InputMode.NUMBER)!!
        assertThat(r.computedSetSize).isEqualTo(8)
        assertThat(r.test.requestId).isEqualTo("rq")
        assertThat(r.test.reason).isEqualTo(MaxTestReason.AFTER_DELOAD)
        assertThat(env.maxTests.openRequests("ex-pull")).hasSize(0)
        assertThat(r.suggestion).isInstanceOf(StageSuggestion.Up::class)
    }

    @Test
    fun `new max test keeps manual override`() = runTest {
        env.exercises.setSetSizeOverride("ex-push", 4, clock.now())
        val r = env.recordMax("ex-push", "st-push-floor", 20, InputMode.COUNTER)!!
        assertThat(r.override).isEqualTo(4)
        assertThat(r.computedSetSize).isEqualTo(10)
        assertThat(env.exercises.getExercise("ex-push")!!.setSizeOverride).isEqualTo(4)
    }

    @Test
    fun `stage change writes history and requests a max test`() = runTest {
        val r = env.changeStage.step("ex-push", StageDirection.UP)!!
        assertThat(r.newStage.id).isEqualTo("st-push-feet-elevated")
        assertThat(r.askForMaxTest).isTrue()
        assertThat(env.exercises.getExercise("ex-push")!!.currentStageId).isEqualTo("st-push-feet-elevated")
        assertThat(env.exercises.changes.value.single().oldStageId).isEqualTo("st-push-floor")
        assertThat(env.maxTests.openRequests("ex-push").single().reason).isEqualTo(MaxTestReason.STAGE_CHANGE)
        // zweiter Wechsel erzeugt keine zweite offene Anforderung
        env.changeStage.step("ex-push", StageDirection.UP)
        assertThat(env.maxTests.openRequests("ex-push")).hasSize(1)
    }

    @Test
    fun `stage change without max test prompt when setting is off`() = runTest {
        env.settings.set(SettingsCatalog.maxTestOnStageChange, false)
        val r = env.changeStage.step("ex-pull", StageDirection.UP)!!
        assertThat(r.askForMaxTest).isFalse()
        assertThat(env.maxTests.openRequests("ex-pull")).hasSize(0)
        assertThat(env.changeStage.step("ex-pull", StageDirection.UP)).isNull() // letzte Stufe
    }

    // ---------------- Plan, Tagesanpassung, Notiz (/PF5020/, /PF5060/) ----------------

    @Test
    fun `manual adjustment changes effective type and can be undone`() = runTest {
        env.ensureDay()
        assertThat(env.setManual(TestData.MONDAY, DayType.MEDIUM)).isTrue()
        var ctx = env.observeContext.snapshot(TestData.MONDAY, TestData.MONDAY)
        assertThat(ctx.effective(TestData.MONDAY).type).isEqualTo(DayType.MEDIUM)
        assertThat(ctx.plannedType(TestData.MONDAY)).isEqualTo(DayType.HEAVY)
        assertThat(env.plan.days.value[TestData.MONDAY]!!.effectiveType).isEqualTo(DayType.MEDIUM)
        assertThat(env.undoManual(TestData.MONDAY)).isTrue()
        ctx = env.observeContext.snapshot(TestData.MONDAY, TestData.MONDAY)
        assertThat(ctx.effective(TestData.MONDAY).type).isEqualTo(DayType.HEAVY)
        // Vergangenheit nicht änderbar
        assertThat(env.setManual(TestData.MONDAY.minusDays(1), DayType.REST)).isFalse()
    }

    @Test
    fun `template change next week leaves current week untouched`() = runTest {
        env.ensureDay()
        val days = TestData.standardDays().map { if (it.dayOfWeek == DayOfWeek.MONDAY) TemplateDay(DayOfWeek.MONDAY, DayType.LIGHT) else it }
        val validFrom = env.saveTemplate(days, ChangeAppliesFrom.NEXT_WEEK)
        assertThat(validFrom).isEqualTo(TestData.MONDAY.plusWeeks(1))
        val ctx = env.observeContext.snapshot(TestData.MONDAY, TestData.MONDAY.plusWeeks(1))
        assertThat(ctx.plannedType(TestData.MONDAY)).isEqualTo(DayType.HEAVY)
        assertThat(ctx.plannedType(TestData.MONDAY.plusWeeks(1))).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `template change immediately updates today's planned type, past keeps snapshot`() = runTest {
        // gestern (Sonntag vor Programmstart wäre fallback) – wir legen einen Snapshot für Montag an und wechseln am Dienstag
        env.ensureDay()
        clock.advanceBy(Duration.ofDays(1)) // Dienstag
        env.ensureDay()
        val days = TestData.standardDays().map { TemplateDay(it.dayOfWeek, DayType.LIGHT) }
        env.saveTemplate(days, ChangeAppliesFrom.IMMEDIATELY)
        val ctx = env.observeContext.snapshot(TestData.MONDAY, TestData.MONDAY.plusDays(2))
        assertThat(ctx.plannedType(TestData.MONDAY)).isEqualTo(DayType.HEAVY) // Momentaufnahme
        assertThat(ctx.plannedType(TestData.MONDAY.plusDays(1))).isEqualTo(DayType.LIGHT) // heute aktualisiert
        assertThat(ctx.plannedType(TestData.MONDAY.plusDays(2))).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `sanitize removes shock on non heavy and density on non medium days`() {
        val d = SaveWeekTemplateUseCase.sanitize(TemplateDay(DayOfWeek.MONDAY, DayType.LIGHT, shockExerciseId = "ex-jump-squat"))
        assertThat(d.shockExerciseId).isNull()
    }

    @Test
    fun `deload week is flagged in training day snapshot`() = runTest {
        clock.setLocal(TestData.MONDAY.plusWeeks(3), LocalTime.of(9, 0))
        env.ensureDay()
        val day = env.plan.days.value[TestData.MONDAY.plusWeeks(3)]!!
        assertThat(day.isDeload).isTrue()
        assertThat(day.volumeFactorPct).isEqualTo(50)
        val o = env.observeGtg(TestData.MONDAY.plusWeeks(3)).first()
        assertThat(o.exercises.first().target.target).isEqualTo(4)
    }

    @Test
    fun `note is saved and trimmed`() = runTest {
        env.saveNote(TestData.MONDAY, "Gut gelaufen")
        assertThat(env.plan.days.value[TestData.MONDAY]!!.note).isEqualTo("Gut gelaufen")
        env.saveNote(TestData.MONDAY, "x".repeat(3000))
        assertThat(env.plan.days.value[TestData.MONDAY]!!.note!!.length).isEqualTo(2000)
        env.saveNote(TestData.MONDAY, "  ")
        assertThat(env.plan.days.value[TestData.MONDAY]!!.note).isNull()
    }

    @Test
    fun `skipping a block sets item status`() = runTest {
        env.setItemStatus(TestData.MONDAY, "SHOCK", ItemStatus.SKIPPED_TODAY)
        val p = env.observeContext.snapshot(TestData.MONDAY, TestData.MONDAY).program(TestData.MONDAY)
        assertThat(p.blocks.first { it.itemKey == "SHOCK" }.status).isEqualTo(ItemStatus.SKIPPED_TODAY)
        assertThat(env.plan.statuses.value.firstOrNull()).isNotNull()
    }
}
