package de.martin.trainingsplan.domain.density

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.DensitySet
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSet
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.shock.DepthJumpUnlock
import de.martin.trainingsplan.domain.shock.FallbackExercisePolicy
import de.martin.trainingsplan.domain.shock.ShockEngine
import de.martin.trainingsplan.domain.time.WeekCalc
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** /PF8020/ DensityEngine (Pause, Undo, „zählt nicht", Nachlauf 10 s, Vergleichbarkeit), ShockEngine, Timer. */
class DensityShockTest {
    private val t = Instant.parse("2026-11-16T10:00:00Z")
    private val d = TestData.MONDAY
    private val min15 = 15 * 60_000L

    private fun block(sets: List<Boolean> = emptyList(), setSize: Int = 5, dur: Int = 900, tempo: Boolean = false) = DensityBlock(
        "b", d, "ex-bss", "st-bss-bss", setSize, true, dur, null, t, null, "Europe/Berlin", SessionStatus.RUNNING, tempo, 0, null, null, null,
        sets.mapIndexed { i, c -> DensitySet("s$i", "b", i + 1, 0, t, c, false) },
    )

    @Test
    fun `taps count while running, ignored while paused, after end within 10 s`() {
        assertThat(DensityEngine.tap(DensityEngine.Phase.RUNNING, 1000, min15)).isEqualTo(DensityEngine.TapResult.COUNTED)
        assertThat(DensityEngine.tap(DensityEngine.Phase.PAUSED, 1000, min15)).isEqualTo(DensityEngine.TapResult.IGNORED_PAUSED)
        assertThat(DensityEngine.tap(DensityEngine.Phase.RUNNING, min15 + 5_000, min15)).isEqualTo(DensityEngine.TapResult.AFTER_END)
        assertThat(DensityEngine.tap(DensityEngine.Phase.FINISHED, min15 + 10_000, min15)).isEqualTo(DensityEngine.TapResult.AFTER_END)
        assertThat(DensityEngine.tap(DensityEngine.Phase.FINISHED, min15 + 10_001, min15)).isEqualTo(DensityEngine.TapResult.IGNORED)
    }

    @Test
    fun `counts-not flag reduces valid sets but keeps set`() {
        val b = block(listOf(true, false, true))
        assertThat(DensityEngine.validSets(b)).isEqualTo(2)
        assertThat(b.sets.size).isEqualTo(3)
    }

    @Test
    fun `comparability requires same stage, set size, duration, tempo`() {
        assertThat(DensityComparison.comparable(block(), block())).isTrue()
        assertThat(DensityComparison.comparable(block(), block(setSize = 6))).isFalse()
        assertThat(DensityComparison.comparable(block(), block(dur = 480))).isFalse()
        assertThat(DensityComparison.comparable(block(), block(tempo = true))).isFalse()
    }

    @Test
    fun `bss set size fixed 5 per side, push from max test`() {
        val bss = TestData.exercise("ex-bss", "bss", de.martin.trainingsplan.domain.model.Movement.LEGS, "st-bss-bss")
        assertThat(DensityEngine.setSize(bss, emptyList(), Settings.DEFAULTS)).isEqualTo(5)
        assertThat(DensityEngine.perSide(bss)).isTrue()
        assertThat(DensityEngine.setSize(TestData.push, emptyList(), Settings.DEFAULTS)).isEqualTo(1)
        assertThat(DensityEngine.preEndSeconds(Settings.DEFAULTS)).isEqualTo(60)
    }

    @Test
    fun `timer elapsed excludes pauses`() {
        val running = TimerState("t", TimerKind.DENSITY, "b", t, 1_000, 1, min15, t.plusMillis(min15), null, 30_000, TimerRunState.RUNNING)
        assertThat(running.elapsedMs(101_000)).isEqualTo(70_000)
        assertThat(running.remainingMs(101_000)).isEqualTo(min15 - 70_000)
        val paused = running.copy(pausedElapsed = 51_000, state = TimerRunState.PAUSED)
        assertThat(paused.elapsedMs(500_000)).isEqualTo(20_000)
    }

    @Test
    fun `shock tap ends set at target`() {
        assertThat(ShockEngine.tap(3, 5)).isEqualTo(4 to null)
        assertThat(ShockEngine.tap(4, 5)).isEqualTo(5 to ShockSetEnd.TARGET_REACHED)
    }

    @Test
    fun `shock weekly count and limit`() {
        fun s(date: LocalDate, sets: Int) = ShockSession("x$date$sets", date, "ex", "st", null, 5, 5, 90, t, null, "z", SessionStatus.COMPLETED,
            (1..sets).map { ShockSet("$it", "x", it, 5, ShockSetEnd.TARGET_REACHED, null, t) })
        val sessions = listOf(s(d, 5), s(d.plusDays(2), 0))
        assertThat(ShockEngine.weeklyCount(sessions, 1)).isEqualTo(2)
        assertThat(ShockEngine.exceedsLimit(3, 2)).isTrue()
        assertThat(ShockEngine.exceedsLimit(2, 2)).isFalse()
    }

    @Test
    fun `depth jump unlocks after six foundation weeks or manually`() {
        val wc = WeekCalc(DayOfWeek.MONDAY)
        val start = d
        val active = (0L until 7L).map { start.plusWeeks(it).plusDays(1) }.toSet()
        assertThat(DepthJumpUnlock.foundationWeeks(start, start.plusWeeks(4), wc, active)).isEqualTo(4)
        assertThat(DepthJumpUnlock.foundationWeeks(start, start.plusWeeks(6), wc, active)).isEqualTo(6)
        assertThat(DepthJumpUnlock.foundationWeeks(start, start.plusWeeks(6), wc, active - start.plusDays(1))).isEqualTo(5)
        assertThat(DepthJumpUnlock.isUnlocked(4, 6, null)).isFalse()
        assertThat(DepthJumpUnlock.isUnlocked(6, 6, null)).isTrue()
        assertThat(DepthJumpUnlock.isUnlocked(0, 6, t)).isTrue()
    }

    @Test
    fun `fallback exercise is the longest unused`() {
        assertThat(FallbackExercisePolicy.longestUnused(listOf("a", "b"), emptyMap())).isEqualTo("a")
        assertThat(FallbackExercisePolicy.longestUnused(listOf("a", "b"), mapOf("a" to d))).isEqualTo("b")
        assertThat(FallbackExercisePolicy.longestUnused(listOf("a", "b"), mapOf("a" to d, "b" to d.plusDays(1)))).isEqualTo("a")
        assertThat(FallbackExercisePolicy.longestUnused(emptyList(), emptyMap())).isNull()
    }
}
