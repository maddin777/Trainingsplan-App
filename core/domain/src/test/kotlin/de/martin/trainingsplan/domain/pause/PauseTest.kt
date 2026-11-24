package de.martin.trainingsplan.domain.pause

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.PauseOrigin
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.ReentryDecision
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.PauseWriteResult
import de.martin.trainingsplan.domain.usecase.TestEnv
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.LocalTime

/** /PF5810/–/PF5830/ Pausenmodus, Wiedereinstieg (Staffelung /LE995/), reduzierter Modus. */
class PauseTest {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock).apply {
        exercises.exercises.value = exercises.exercises.value + TestData.exercise(
            "ex-bss", "bss", de.martin.trainingsplan.domain.model.Movement.LEGS, "st-bss-bss", gtgCapable = false, gtgEnabled = false, sortOrder = 40,
        )
    }
    private val mon = TestData.MONDAY

    @Test
    fun `pause stops program and reminders, overlap rejected`() = runTest {
        assertThat(env.startPause.pause(mon, null, PauseReason.ILLNESS, "Erkältung")).isEqualTo(PauseWriteResult.OK)
        assertThat(env.startPause.pause(mon.plusDays(3), mon.plusDays(4), PauseReason.OTHER, null)).isEqualTo(PauseWriteResult.OVERLAP)
        val ctx = env.observeContext.snapshot(mon, mon)
        assertThat(ctx.effective(mon).paused).isTrue()
        assertThat(ctx.program(mon).blocks).isEmpty()
        assertThat(env.observeReminders(mon).first().active).isFalse()
        assertThat(env.observePauses().first().activePause).isNotNull()
    }

    @Test
    fun `ending on the start day deletes the pause`() = runTest {
        env.startPause.pause(mon, null, PauseReason.ILLNESS, null)
        val id = env.plan.pauses.value.single().id
        assertThat(env.endPause(id)).isNull()
        assertThat(env.plan.pauses.value).isEmpty()
    }

    @Test
    fun `reentry tiers 3, 10 and longer`() {
        val tiers = de.martin.trainingsplan.domain.settings.SettingsCatalog.pauseReentryTiers.default
        fun p(days: Long) = de.martin.trainingsplan.domain.model.Pause("p", PauseKind.PAUSE, mon, mon.plusDays(days - 1), null, "PAUSE")
        assertThat(PausePolicy.suggestion(p(3), tiers, 7)).isNull()
        val mid = PausePolicy.suggestion(p(4), tiers, 7)!!
        assertThat(mid.pct).isEqualTo(75)
        assertThat(mid.maxTest).isFalse()
        assertThat(PausePolicy.suggestion(p(10), tiers, 7)!!.pct).isEqualTo(75)
        val long = PausePolicy.suggestion(p(12), tiers, 7)!!
        assertThat(long.pct).isEqualTo(50)
        assertThat(long.maxTest).isTrue()
        assertThat(long.days).isEqualTo(7)
    }

    @Test
    fun `end after 12 days suggests reduced mode and max tests, accept applies factor`() = runTest {
        env.startPause.pause(mon, null, PauseReason.VACATION, null)
        clock.setLocal(mon.plusDays(12), LocalTime.of(9, 0))
        val id = env.plan.pauses.value.single().id
        val s = env.endPause(id)!!
        assertThat(s.pauseDays).isEqualTo(12L)
        assertThat(env.plan.pauses.value.single().endDate).isEqualTo(mon.plusDays(11))
        assertThat(env.observePauses().first().reentry).isNotNull()

        assertThat(env.decideReentry(id, ReentryDecision.ACCEPTED, s.pct, s.days, s.maxTest)).isTrue()
        val reduced = env.plan.pauses.value.single { it.kind == PauseKind.REDUCED }
        assertThat(reduced.origin).isEqualTo(PauseOrigin.REENTRY)
        assertThat(reduced.volumeFactorPct).isEqualTo(50)
        assertThat(reduced.endDate).isEqualTo(clock.today().plusDays(6))
        assertThat(env.observePauses().first().reentry).isNull()
        val requests = env.maxTests.requests.value.filter { it.reason == MaxTestReason.REENTRY }.map { it.exerciseId }
        assertThat(requests).containsExactlyInAnyOrder("ex-push", "ex-pull", "ex-bss")

        // /PF5630/ reduzierter Modus wirkt auf alle Volumengrößen (GtG 8 → 4)
        val today = clock.today()
        val ctx = env.observeContext.snapshot(today, today)
        assertThat(ctx.reducedPct(today)).isEqualTo(50)
        assertThat(ctx.program(today).gtg!!.items.first().target.target).isEqualTo(4)
    }

    @Test
    fun `reduced mode - valid factor, single active, declined reentry`() = runTest {
        assertThat(env.startPause.reduced(mon, mon.plusDays(6), 33)).isEqualTo(PauseWriteResult.INVALID)
        assertThat(env.startPause.reduced(mon, mon.plusDays(6), 75)).isEqualTo(PauseWriteResult.OK)
        assertThat(env.startPause.reduced(mon.plusDays(2), null, 50)).isEqualTo(PauseWriteResult.OVERLAP)
        // Pause hat Vorrang vor dem reduzierten Modus
        env.startPause.pause(mon.plusDays(1), mon.plusDays(5), PauseReason.ILLNESS, null)
        val ctx = env.observeContext.snapshot(mon, mon.plusDays(6))
        assertThat(ctx.effective(mon.plusDays(1)).paused).isTrue()
        assertThat(ctx.factors(mon).gtgSetsPct).isEqualTo(75)

        clock.setLocal(mon.plusDays(7), LocalTime.of(9, 0))
        val pause = env.plan.pauses.value.single { it.kind == PauseKind.PAUSE }
        assertThat(env.decideReentry(pause.id, ReentryDecision.DECLINED, 0, 0, false)).isTrue()
        assertThat(env.plan.pauses.value.single { it.id == pause.id }.reentryDecision).isEqualTo(ReentryDecision.DECLINED)
    }

    @Test
    fun `deload is followed by a max test request on rollover, idempotent`() = runTest {
        // Woche 4 (07.–13.12.2026) ist Deload; erster Tag danach 14.12.
        val after = mon.plusWeeks(4)
        val ctx = env.observeContext.snapshot(after.minusDays(1), after)
        assertThat(ctx.isDeload(after.minusDays(1))).isTrue()
        clock.setLocal(after.minusDays(1), LocalTime.of(23, 0))
        env.rollover()
        assertThat(env.maxTests.requests.value).isEmpty()
        clock.setLocal(after, LocalTime.of(0, 1))
        env.rollover()
        val ids = env.maxTests.requests.value.filter { it.reason == MaxTestReason.AFTER_DELOAD }.map { it.exerciseId }
        assertThat(ids).containsExactlyInAnyOrder("ex-push", "ex-pull", "ex-bss")
        env.maxTests.requests.value = env.maxTests.requests.value.map { it.copy(fulfilledByTestId = "t") }
        env.rollover()
        assertThat(env.maxTests.requests.value.size).isEqualTo(3)
    }
}
