package de.martin.trainingsplan.domain.usecase

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.gtg.TechCheckAnswers
import de.martin.trainingsplan.domain.gtg.TechCheckPolicy
import de.martin.trainingsplan.domain.hint.HintEvent
import de.martin.trainingsplan.domain.hint.HintScheduler
import de.martin.trainingsplan.domain.hint.ReminderInterruption
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.FollowupState
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.ReminderKind
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.settings.TechCheckMode
import de.martin.trainingsplan.domain.stats.DensityProgress
import de.martin.trainingsplan.domain.time.FakeClock
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** M7: Tag tauschen, Deload verschieben, Termin verschieben, Stoppuhr, Nachfrage, Technik-Check, Hinweise, Dichteblock-Monat. */
class M7Test {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock)
    private val mon = TestData.MONDAY
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(d: LocalDate, h: Int, m: Int = 0): Instant = ZonedDateTime.of(d, LocalTime.of(h, m), zone).toInstant()

    // ------------------------------------------------------------------ /PF5050/ Tag tauschen

    @Test
    fun `swap exchanges day types and moves shock and density configuration`() = runTest {
        val tue = mon.plusDays(1)
        val r = env.swapDays.swap(mon, tue)
        assertThat(r).isInstanceOf(SwapResult.Ok::class)
        val ctx = env.observeContext.snapshot(mon, tue)
        assertThat(ctx.effective(mon).type).isEqualTo(DayType.MEDIUM)
        assertThat(ctx.effective(mon).source).isEqualTo(DayTypeSource.SWAP)
        assertThat(ctx.effective(tue).type).isEqualTo(DayType.HEAVY)
        // Konfiguration wandert mit: Di schwer → Jumpsquats (Mo-Vorlage), Mo mittel → Dichteblock BSS (Di-Vorlage)
        assertThat(ctx.program(tue).blocks.filterIsInstance<ProgramBlock.Shock>().single().exerciseId).isEqualTo("ex-jump-squat")
        assertThat(ctx.program(mon).blocks.filterIsInstance<ProgramBlock.Density>().single().exerciseId).isEqualTo("ex-bss")
        val rows = env.plan.adjustments.value
        assertThat(rows.map { it.swapGroupId }.distinct().size).isEqualTo(1)

        assertThat(env.swapDays.undo(tue)).isTrue()
        val after = env.observeContext.snapshot(mon, tue)
        assertThat(after.effective(mon).type).isEqualTo(DayType.HEAVY)
        assertThat(after.effective(tue).type).isEqualTo(DayType.MEDIUM)
    }

    @Test
    fun `swap rejects past dates, distance over 7 days and same date, move to tomorrow works`() = runTest {
        assertThat(env.swapDays.swap(mon.minusDays(1), mon)).isEqualTo(SwapResult.Invalid)
        assertThat(env.swapDays.swap(mon, mon.plusDays(8))).isEqualTo(SwapResult.Invalid)
        assertThat(env.swapDays.swap(mon, mon)).isEqualTo(SwapResult.Invalid)
        assertThat(env.swapDays.moveToTomorrow()).isInstanceOf(SwapResult.Ok::class)
        assertThat(env.observeContext.snapshot(mon, mon).effective(mon.plusDays(1)).type).isEqualTo(DayType.HEAVY)
    }

    @Test
    fun `swap reports warnings of the affected week`() = runTest {
        // Mi (leicht) ↔ Do (Ruhe): danach Di mittel, Mi Ruhe … Sa schwer, So mittel – Mo schwer + Di? Tausch Di ↔ Mi
        // ergibt Mo schwer / Di leicht. Erzwinge zwei schwere Tage: Di ↔ Sa → Di schwer neben Mo schwer.
        val r = env.swapDays.swap(mon.plusDays(1), mon.plusDays(5)) as SwapResult.Ok
        assertThat(r.warnings.contains(de.martin.trainingsplan.domain.model.WarningType.CONSECUTIVE_HEAVY)).isTrue()
    }

    // ------------------------------------------------------------------ /PF5620/ Deload vorziehen/verschieben

    @Test
    fun `deload pull forward, postpone and undo`() = runTest {
        val info = env.deloadShift.info()
        assertThat(info.currentIsDeload).isFalse()
        assertThat(info.nextDeloadWeek).isEqualTo(mon.plusWeeks(3))

        assertThat(env.deloadShift.postpone(mon.plusWeeks(3))).isTrue()
        var ctx = env.observeContext.snapshot(mon, mon)
        assertThat(ctx.isDeload(mon.plusWeeks(3))).isFalse()
        assertThat(ctx.isDeload(mon.plusWeeks(4))).isTrue()
        env.deloadShift.undo(mon.plusWeeks(3))
        assertThat(env.plan.overrides.value).isEqualTo(emptyMap())

        assertThat(env.deloadShift.pullForward(mon.plusWeeks(2))).isFalse() // nur laufende/nächste Woche
        assertThat(env.deloadShift.pullForward(mon.plusWeeks(1))).isTrue()
        ctx = env.observeContext.snapshot(mon, mon)
        assertThat(ctx.isDeload(mon.plusWeeks(1))).isTrue()
        assertThat(ctx.isDeload(mon.plusWeeks(3))).isFalse()
        assertThat(env.plan.overrides.value[mon.plusWeeks(1)]).isEqualTo(DeloadOverride.FORCE_ON)
        assertThat(env.deloadShift.postpone(mon)).isFalse() // keine Deload-Woche
    }

    // ------------------------------------------------------------------ /PF5760/ Termin verschieben

    @Test
    fun `move appointment creates MOVED exception and raises original day`() = runTest {
        val wed = mon.plusDays(2)
        assertThat(env.moveAppointment("appt-boxing", wed, wed.plusDays(1), 18 * 60, 19 * 60 + 30)).isTrue()
        val ex = env.appointments.exceptions.value.single()
        assertThat(ex.kind).isEqualTo(AppointmentExceptionKind.MOVED)
        assertThat(ex.newDate).isEqualTo(wed.plusDays(1))
        env.reconcile()
        assertThat(env.observeContext.snapshot(wed, wed).effective(wed).type).isEqualTo(DayType.MEDIUM)
        assertThat(env.moveAppointment("appt-boxing", wed, wed, 19 * 60, 18 * 60)).isFalse()
        assertThat(env.moveAppointment("appt-boxing", mon.minusDays(1), wed, 18 * 60, 19 * 60)).isFalse()
    }

    // ------------------------------------------------------------------ /PF5730/ Stoppuhr, /PF5750/ Nachfrage

    @Test
    fun `stopwatch creates RUNNING entry and stop sets duration and DONE`() = runTest {
        val e = env.stopwatch.start("act-cycling")!!
        assertThat(e.status).isEqualTo(ActivityStatus.RUNNING)
        assertThat(e.startAt).isEqualTo(clock.now())
        val done = env.stopwatch.stop(e.id, 42 * 60_000L + 20_000L)!!
        assertThat(done.status).isEqualTo(ActivityStatus.DONE)
        assertThat(done.durationMin).isEqualTo(42)
        assertThat(env.stopwatch.stop(e.id, 10_000)!!.durationMin).isEqualTo(1)
    }

    private fun planned(id: String, date: LocalDate, start: Instant?) = ActivityEntry(
        id, "act-swimming", date, start, zone.id, 45, Intensity.MEDIUM, status = ActivityStatus.PLANNED, createdAt = clock.now(),
    )

    @Test
    fun `followup answer sets status and unconfirmed lists past planned entries`() = runTest {
        env.activityRepo.saveEntry(planned("a1", mon, at(mon, 18)))
        assertThat(env.followup.markAsked("a1")!!.followupState).isEqualTo(FollowupState.ASKED)
        assertThat(env.followup.markAsked("a1")).isNull() // einmalig
        assertThat(env.followup.answer("a1", happened = false)!!.status).isEqualTo(ActivityStatus.NOT_HAPPENED)
        assertThat(env.activityRepo.getEntry("a1")!!.followupState).isEqualTo(FollowupState.ANSWERED)
        val list = listOf(planned("p1", mon.minusDays(1), null), planned("p2", mon, null))
        assertThat(ActivityFollowupUseCase.unconfirmed(list, mon).map { it.id }).containsExactly("p1")
    }

    // ------------------------------------------------------------------ /PF5360/ Technik-Check

    @Test
    fun `tech check policy every nth and light day`() {
        assertThat(TechCheckPolicy.isDue(TechCheckMode.EVERY_NTH, 3, 3, false, false)).isTrue()
        assertThat(TechCheckPolicy.isDue(TechCheckMode.EVERY_NTH, 3, 2, false, false)).isFalse()
        assertThat(TechCheckPolicy.isDue(TechCheckMode.EVERY, 3, 1, false, false)).isTrue()
        assertThat(TechCheckPolicy.isDue(TechCheckMode.OFF, 3, 3, false, false)).isFalse()
        assertThat(TechCheckPolicy.isDue(TechCheckMode.OFF, 3, 1, true, false)).isFalse() // erst ab dem zweiten Satz
        assertThat(TechCheckPolicy.isDue(TechCheckMode.OFF, 3, 2, true, false)).isTrue()
        assertThat(TechCheckPolicy.isDue(TechCheckMode.OFF, 3, 2, true, true)).isFalse()
        assertThat(TechCheckPolicy.suggestion(TechCheckAnswers(true, false, false), 5, 1)).isEqualTo(4)
        assertThat(TechCheckPolicy.suggestion(TechCheckAnswers(false, false, false), 5, 1)).isNull()
        assertThat(TechCheckPolicy.suggestion(TechCheckAnswers(false, true, false), 1, 2)).isNull()
    }

    @Test
    fun `tech check on light day once per exercise, suggestion applied as override`() = runTest {
        val wed = mon.plusDays(2)
        clock.setLocal(wed, LocalTime.of(9, 0))
        env.exercises.setSetSizeOverride("ex-push", 6, clock.now())
        env.logSet("ex-push")
        assertThat(env.techCheck.isDue("ex-push")).isFalse()
        clock.advanceBy(java.time.Duration.ofMinutes(20))
        env.logSet("ex-push")
        assertThat(env.techCheck.isDue("ex-push")).isTrue()
        val suggestion = env.techCheck.answer("ex-push", TechCheckAnswers(slowLastRep = true, hipSag = false, breathHold = false, rir = 2))
        assertThat(suggestion).isEqualTo(5)
        assertThat(env.plan.statuses.value.single { it.itemKey == "${ItemKeys.TECH_CHECK}:ex-push" }.status).isEqualTo(ItemStatus.DONE)
        assertThat(env.techCheck.applySuggestion("ex-push", suggestion!!)).isTrue()
        assertThat(env.exercises.exercises.value.single { it.id == "ex-push" }.setSizeOverride).isEqualTo(5)
        // Satz 3 → jeder dritte Satz (Standard EVERY_NTH, n = 3)
        clock.advanceBy(java.time.Duration.ofMinutes(20))
        env.logSet("ex-push")
        assertThat(env.techCheck.isDue("ex-push")).isTrue()
        clock.advanceBy(java.time.Duration.ofMinutes(20))
        env.logSet("ex-push")
        assertThat(env.techCheck.isDue("ex-push")).isFalse()
        // Pull geprüft → Block TECH_CHECK erledigt
        env.techCheck.markOk("ex-pull")
        assertThat(env.plan.statuses.value.single { it.itemKey == ItemKeys.TECH_CHECK }.status).isEqualTo(ItemStatus.DONE)
    }

    // ------------------------------------------------------------------ Schock-Zähler sofort speichern

    @Test
    fun `shock live counter is restored only for the running set`() = runTest {
        val s = ShockSession("sh1", mon, "ex-jump-squat", "st", null, 5, 5, 90, clock.now(), null, zone.id, SessionStatus.RUNNING)
        env.shockLive.save(s, 3)
        assertThat(env.shockLive.restore(s)).isEqualTo(3)
        val next = s.copy(sets = listOf(de.martin.trainingsplan.domain.model.ShockSet("x", "sh1", 1, 5, de.martin.trainingsplan.domain.model.ShockSetEnd.TARGET_REACHED, null, clock.now())))
        assertThat(env.shockLive.restore(next)).isNull()
        env.shockLive.clear()
        assertThat(env.shockLive.restore(s)).isNull()
    }

    // ------------------------------------------------------------------ Hinweise (/PF6450/, /PF5870/, /PF5240/, /PF5750/)

    @Test
    fun `morning hint next morning, skipped on pause days, content of heavy day`() = runTest {
        var input = env.hintPlanning.input()
        assertThat(HintScheduler.morning(input)).isEqualTo(HintEvent.Morning(mon.plusDays(1), at(mon.plusDays(1), 7)))
        env.plan.savePause(Pause("p", PauseKind.PAUSE, mon.plusDays(1), mon.plusDays(1), null, "PAUSE"))
        input = env.hintPlanning.input()
        assertThat(HintScheduler.morning(input)!!.date).isEqualTo(mon.plusDays(2))
        clock.setLocal(mon, LocalTime.of(6, 0))
        val content = env.morningHint(mon)!!
        assertThat(content.type).isEqualTo(DayType.HEAVY)
        assertThat(content.shockExerciseId).isEqualTo("ex-jump-squat")
        assertThat(content.ladder).isTrue()
        assertThat(content.gtgSets).isEqualTo(8)
    }

    @Test
    fun `weekly review on sunday evening for the current week, not for fully paused weeks`() = runTest {
        val input = env.hintPlanning.input()
        assertThat(HintScheduler.weeklyReview(input)).isEqualTo(HintEvent.WeeklyReview(mon, at(mon.plusDays(6), 20)))
        assertThat(HintScheduler.reviewedWeek(mon.plusDays(7), input.weekCalc)).isEqualTo(mon) // Montag → Vorwoche
        env.plan.savePause(Pause("p", PauseKind.PAUSE, mon, mon.plusDays(6), null, "PAUSE"))
        assertThat(HintScheduler.weeklyReview(env.hintPlanning.input())!!.weekStart).isEqualTo(mon.plusWeeks(1))
        val summary = env.weeklySummary(mon.plusWeeks(1))
        assertThat(summary.totalDays).isEqualTo(7)
    }

    @Test
    fun `max test reminder after N days, every N days, at most three times`() = runTest {
        env.maxTests.addRequest(MaxTestRequest("r1", "ex-push", MaxTestReason.AFTER_DELOAD, mon, null, null))
        env.maxTests.addRequest(MaxTestRequest("r2", "ex-pull", MaxTestReason.AFTER_DELOAD, mon, null, null))
        var e = HintScheduler.maxTest(env.hintPlanning.input())!!
        assertThat(e.date).isEqualTo(mon.plusDays(3))
        assertThat(e.exerciseIds).containsExactly("ex-push", "ex-pull")
        assertThat(e.round).isEqualTo(1)
        clock.setLocal(mon.plusDays(3), LocalTime.of(8, 0))
        e = HintScheduler.maxTest(env.hintPlanning.input())!!
        assertThat(e.date).isEqualTo(mon.plusDays(6))
        assertThat(e.round).isEqualTo(2)
        clock.setLocal(mon.plusDays(9), LocalTime.of(8, 0))
        assertThat(HintScheduler.maxTest(env.hintPlanning.input())).isNull()
    }

    @Test
    fun `followup at start plus duration plus delay, caught up within 12 hours`() = runTest {
        env.activityRepo.saveEntry(planned("a1", mon, at(mon, 18)))
        assertThat(HintScheduler.followup(env.hintPlanning.input())).isEqualTo(HintEvent.Followup("a1", at(mon, 19, 15)))
        clock.setLocal(mon, LocalTime.of(21, 0))
        assertThat(HintScheduler.followup(env.hintPlanning.input())!!.at).isEqualTo(clock.now().plusSeconds(60))
        clock.setLocal(mon.plusDays(1), LocalTime.of(10, 0))
        assertThat(HintScheduler.followup(env.hintPlanning.input())).isNull()
    }

    @Test
    fun `dueAt groups coinciding events and next picks the earliest`() = runTest {
        env.maxTests.addRequest(MaxTestRequest("r1", "ex-push", MaxTestReason.MANUAL, mon.minusDays(2), null, null))
        val input = env.hintPlanning.input()
        val next = HintScheduler.next(input)!!
        assertThat(next.at).isEqualTo(at(mon.plusDays(1), 7))
        assertThat(HintScheduler.dueAt(input, next.at).map { it.kind }.toSet())
            .isEqualTo(setOf(ReminderKind.MORNING_HINT, ReminderKind.MAX_TEST))
    }

    @Test
    fun `interruption detected via missing day rollover log`() {
        val logs = listOf(ReminderLogEntry("l", ReminderKind.DAY_ROLLOVER, at(mon, 0).plusSeconds(30), at(mon, 0).plusSeconds(31), emptyList()))
        assertThat(ReminderInterruption.detect(logs, at(mon.plusDays(1), 10), zone)).isEqualTo(mon)
        assertThat(ReminderInterruption.detect(logs, at(mon.plusDays(1), 2), zone)).isNull()
        assertThat(ReminderInterruption.detect(logs, at(mon, 10), zone)).isNull()
        assertThat(ReminderInterruption.detect(emptyList(), at(mon.plusDays(3), 10), zone)).isNull()
    }

    // ------------------------------------------------------------------ /PF5490/ Monatsauswertung Dichteblock

    private fun block(id: String, date: LocalDate, sets: Int, setSize: Int = 5, ex: String = "ex-bss") = DensityBlock(
        id, date, ex, "st-bss", setSize, true, 900, 900, at(date, 10), at(date, 10, 15), zone.id, SessionStatus.COMPLETED,
        false, sets, null, null, null,
    )

    @Test
    fun `density monthly progress compares first and last comparable block of 28 days`() {
        val today = mon.plusDays(27)
        val blocks = listOf(
            block("old", mon.minusDays(1), 8),
            block("b1", mon, 12),
            block("b2", mon.plusDays(7), 13, setSize = 6),
            block("b3", mon.plusDays(14), 14),
            block("b4", mon.plusDays(21), 16),
            block("p1", mon.plusDays(5), 10, ex = "ex-push"),
        )
        val r = DensityProgress.monthly(blocks, today)
        assertThat(r.size).isEqualTo(1)
        assertThat(r.single().first.id).isEqualTo("b1")
        assertThat(r.single().last.id).isEqualTo("b4")
        assertThat(r.single().diff).isEqualTo(4)
        assertThat(r.single().durationMin).isEqualTo(15)
        assertThat(DensityProgress.showInReview(3)).isTrue()
        assertThat(DensityProgress.showInReview(2)).isFalse()
        assertThat(DensityProgress.monthly(emptyList(), today)).isEmpty()
    }

    @Test
    fun `onboarding start stage and max test now or later`() = runTest {
        assertThat(env.onboardingStage("ex-push", "st-push-table", 12)).isTrue()
        assertThat(env.exercises.exercises.value.single { it.id == "ex-push" }.currentStageId).isEqualTo("st-push-table")
        assertThat(env.exercises.changes.value.single().reason).isEqualTo(de.martin.trainingsplan.domain.model.ProgressionReason.ONBOARDING)
        assertThat(env.maxTests.tests.value.single().reason).isEqualTo(MaxTestReason.ONBOARDING)
        assertThat(env.maxTests.requests.value).isEmpty() // keine STAGE_CHANGE-Anforderung
        env.onboardingStage("ex-squat", null, null) // später
        assertThat(env.maxTests.requests.value.single().reason).isEqualTo(MaxTestReason.ONBOARDING)
        env.onboardingStage("ex-squat", null, null) // keine Dublette
        assertThat(env.maxTests.requests.value.size).isEqualTo(1)
    }

    @Test
    fun `reset week plan group creates standard template from next week`() = runTest {
        env.saveTemplate(TestData.standardDays().map { it.copy(dayType = DayType.REST) }, de.martin.trainingsplan.domain.settings.ChangeAppliesFrom.IMMEDIATELY)
        env.resetGroup(de.martin.trainingsplan.domain.settings.SettingGroup.WEEK_PLAN, deactivateCustomRows = false)
        val ctx = env.observeContext.snapshot(mon, mon.plusDays(7))
        assertThat(ctx.plannedType(mon.plusDays(7))).isEqualTo(DayType.HEAVY)
    }

    @Test
    fun `pause hint input marks paused days`() = runTest {
        env.plan.savePause(Pause("p", PauseKind.PAUSE, mon, null, null, "PAUSE"))
        val input = env.hintPlanning.input()
        assertThat(input.paused(mon.plusDays(3))).isTrue()
        assertThat(HintScheduler.morning(input)).isNull()
        assertThat(env.morningHint(mon)).isNull()
        // unbefristete Pause: alle Wochen ganz pausiert → auch keine Wochenauswertung
        assertThat(HintScheduler.next(input)).isNull()
    }
}
