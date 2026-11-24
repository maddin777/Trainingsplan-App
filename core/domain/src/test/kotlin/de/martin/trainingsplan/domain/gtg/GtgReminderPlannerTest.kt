package de.martin.trainingsplan.domain.gtg

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThan
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.settings.ReminderStrategy
import de.martin.trainingsplan.domain.settings.WindowMode
import de.martin.trainingsplan.domain.time.ZonedIntervals
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * /PF8020/ GtgReminderPlanner: gleichmäßig/fest/morgens, Mindestabstand, Schlummern, „heute auslassen",
 * Ziel erreicht, zu wenig Zeit, Zusammenlegen; Boxtag ohne Erinnerung 17:00–20:30 (/LF130/).
 */
class GtgReminderPlannerTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val monday = TestData.MONDAY
    private val wednesday = monday.plusDays(2)
    private val gap = Duration.ofMinutes(15)

    private fun at(d: LocalDate, h: Int, m: Int = 0): Instant = ZonedDateTime.of(d, LocalTime.of(h, m), zone).toInstant()

    private val input = AvailabilityInput(TestData.windows, WindowMode.SAME, listOf(TestData.night), listOf(TestData.boxing), emptyList())

    private fun avail(d: LocalDate, now: Instant) = AvailabilityCalculator.available(d, now, zone, input)
    private fun windows(d: LocalDate) = TestData.windows.map { ZonedIntervals.of(d, it.startMin, it.endMin, zone) }

    private fun ex(id: String = "ex-push", r: Int = 8, last: Instant? = null, rem: Instant? = null, snooze: Instant? = null, skip: Boolean = false) =
        ReminderExercise(id, r, last, rem, snooze, skip)

    private fun plan(d: LocalDate, now: Instant, list: List<ReminderExercise>, strategy: ReminderStrategy = ReminderStrategy.EVEN) =
        GtgReminderPlanner.plan(now, list, avail(d, now), windows(d), strategy, 15)

    private fun assertValid(d: LocalDate, now: Instant, times: List<Instant>) {
        val av = avail(d, now)
        times.forEach { t -> assertThat(ZonedIntervals.isAvailable(av, t)).isTrue() }
        times.zipWithNext().forEach { (a, b) -> assertThat(Duration.between(a, b) >= gap).isTrue() }
    }

    @Test
    fun `even distributes eight sets inside windows with min gap`() {
        val now = at(monday, 6)
        val p = plan(monday, now, listOf(ex()))
        val times = p.reminders.map { it.at }
        assertThat(times.size).isEqualTo(8)
        assertThat(p.unscheduledSets).isEqualTo(0)
        assertValid(monday, now, times)
    }

    @Test
    fun `boxing day has no reminder between 17 00 and 20 30`() {
        val now = at(wednesday, 6)
        val times = plan(wednesday, now, listOf(ex())).reminders.map { it.at }
        assertThat(times.none { !it.isBefore(at(wednesday, 17)) && it.isBefore(at(wednesday, 20, 30)) }).isTrue()
        assertValid(wednesday, now, times)
    }

    @Test
    fun `earliest respects last set, last reminder and snooze`() {
        val now = at(monday, 7)
        val afterSet = plan(monday, now, listOf(ex(last = at(monday, 7, 50)))).reminders
        assertThat(afterSet.first().at >= at(monday, 8, 5)).isTrue()
        val afterReminder = plan(monday, now, listOf(ex(rem = at(monday, 7, 55)))).reminders
        assertThat(afterReminder.first().at >= at(monday, 8, 10)).isTrue()
        val snoozed = plan(monday, now, listOf(ex(snooze = at(monday, 12)))).reminders
        assertThat(snoozed.first().at >= at(monday, 12)).isTrue()
    }

    @Test
    fun `skipped and reached exercises get no reminders`() {
        val now = at(monday, 6)
        assertThat(plan(monday, now, listOf(ex(skip = true))).reminders).isEmpty()
        assertThat(plan(monday, now, listOf(ex(r = 0))).reminders).isEmpty()
        assertThat(plan(monday, now, listOf(ex(r = 0))).unscheduledSets).isEqualTo(0)
    }

    @Test
    fun `too little time reports unscheduled sets`() {
        val now = at(monday, 18, 30)
        val p = plan(monday, now, listOf(ex()))
        val times = p.reminders.map { it.at }
        assertThat(times.size).isGreaterThan(0)
        assertThat(p.unscheduledSets).isEqualTo(8 - times.size)
        assertValid(monday, now, times)
    }

    @Test
    fun `no time left means everything unscheduled`() {
        val p = plan(monday, at(monday, 21), listOf(ex(r = 3)))
        assertThat(p.reminders).isEmpty()
        assertThat(p.unscheduledSets).isEqualTo(3)
    }

    @Test
    fun `reminders of different exercises within 10 minutes are merged to the later time`() {
        val now = at(monday, 6)
        val p = plan(monday, now, listOf(ex("ex-push"), ex("ex-pull")))
        assertThat(p.reminders.size).isEqualTo(8)
        assertThat(p.reminders.all { it.exerciseIds.toSet() == setOf("ex-push", "ex-pull") }).isTrue()
        val merged = GtgReminderPlanner.merge(listOf(at(monday, 9) to "a", at(monday, 9, 10) to "b", at(monday, 9, 25) to "c"))
        assertThat(merged.map { it.at }).isEqualTo(listOf(at(monday, 9, 10), at(monday, 9, 25)))
    }

    @Test
    fun `fixed times use window starts round robin`() {
        val now = at(monday, 6)
        val times = plan(monday, now, listOf(ex()), ReminderStrategy.FIXED_TIMES).reminders.map { it.at }
        assertThat(times).isEqualTo(
            listOf(at(monday, 7), at(monday, 7, 15), at(monday, 11, 30), at(monday, 11, 45),
                at(monday, 15), at(monday, 15, 15), at(monday, 18), at(monday, 18, 15)),
        )
    }

    @Test
    fun `fixed times drop points in blocked time`() {
        val now = at(wednesday, 6)
        val times = plan(wednesday, now, listOf(ex()), ReminderStrategy.FIXED_TIMES).reminders.map { it.at }
        assertThat(times.none { it >= at(wednesday, 17) }).isTrue()
        assertThat(times.size).isEqualTo(8)
    }

    @Test
    fun `morning only plans no set reminders`() {
        assertThat(plan(monday, at(monday, 6), listOf(ex()), ReminderStrategy.MORNING_ONLY).reminders).isEmpty()
    }

    @Test
    fun `rounding to five minutes`() {
        assertThat(GtgReminderPlanner.roundTo5(at(monday, 9, 2))).isEqualTo(at(monday, 9, 0))
        assertThat(GtgReminderPlanner.roundTo5(at(monday, 9, 3))).isEqualTo(at(monday, 9, 5))
    }
}
