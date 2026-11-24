package de.martin.trainingsplan.domain.gtg

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.ActivityBlock
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.DayScope
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.settings.WindowMode
import de.martin.trainingsplan.domain.time.TimeInterval
import de.martin.trainingsplan.domain.time.ZonedIntervals
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * /PF8020/ AvailabilityCalculator: Fenster − Nachtruhe über Mitternacht − Boxpuffer − Fremdeinheit-Puffer,
 * laufende Stoppuhr, Einheit ohne Uhrzeit, nachgetragene Einheit; /PF8030/ Umstellungstage.
 */
class AvailabilityCalculatorTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val monday = TestData.MONDAY
    private val wednesday = monday.plusDays(2)

    private fun at(d: LocalDate, h: Int, m: Int = 0): Instant = ZonedDateTime.of(d, LocalTime.of(h, m), zone).toInstant()

    private fun input(
        windows: List<ReminderWindow> = TestData.windows,
        exceptions: List<AppointmentException> = emptyList(),
        activities: List<ActivityBlock> = emptyList(),
        mode: WindowMode = WindowMode.SAME,
    ) = AvailabilityInput(windows, mode, listOf(TestData.night), listOf(TestData.boxing), exceptions, activities)

    private fun minutes(list: List<TimeInterval>) = ZonedIntervals.total(list).toMinutes()

    private fun overlaps(list: List<TimeInterval>, from: Instant, to: Instant) = list.any { it.start.isBefore(to) && from.isBefore(it.end) }

    @Test
    fun `monday has all four windows`() {
        val av = AvailabilityCalculator.available(monday, at(monday, 6), zone, input())
        assertThat(av.size).isEqualTo(4)
        assertThat(minutes(av)).isEqualTo(60 + 60 + 90 + 60L)
    }

    @Test
    fun `boxing day blocks 17 00 to 20 30 (buffer 120)`() {
        val av = AvailabilityCalculator.available(wednesday, at(wednesday, 6), zone, input())
        assertThat(minutes(av)).isEqualTo(60 + 60 + 90L)
        assertThat(overlaps(av, at(wednesday, 17), at(wednesday, 20, 30))).isEqualTo(false)
    }

    @Test
    fun `suspended appointment frees the evening window`() {
        val ex = AppointmentException("x", TestData.boxing.id, wednesday, AppointmentExceptionKind.SUSPENDED)
        val av = AvailabilityCalculator.available(wednesday, at(wednesday, 6), zone, input(exceptions = listOf(ex)))
        assertThat(minutes(av)).isEqualTo(270L)
    }

    @Test
    fun `moved appointment blocks on the target date`() {
        val ex = AppointmentException("x", TestData.boxing.id, wednesday, AppointmentExceptionKind.MOVED, monday, 12 * 60, 13 * 60)
        val av = AvailabilityCalculator.available(monday, at(monday, 6), zone, input(exceptions = listOf(ex)))
        // Sperre 10:00–13:00 entfernt das Fenster 11:30–12:30
        assertThat(overlaps(av, at(monday, 10), at(monday, 13))).isEqualTo(false)
        assertThat(minutes(av)).isEqualTo(60 + 90 + 60L)
    }

    @Test
    fun `only time from now counts`() {
        val av = AvailabilityCalculator.available(monday, at(monday, 12), zone, input())
        assertThat(av.first().start).isEqualTo(at(monday, 12))
        assertThat(minutes(av)).isEqualTo(30 + 90 + 60L)
    }

    @Test
    fun `night quiet from previous day covers early window`() {
        val early = listOf(ReminderWindow("e", DayScope.ALL, 5 * 60, 8 * 60))
        val av = AvailabilityCalculator.available(monday, at(monday, 0), zone, input(windows = early))
        assertThat(av.single()).isEqualTo(TimeInterval(at(monday, 7), at(monday, 8)))
    }

    @Test
    fun `night quiet over midnight on DST change days`() {
        val early = listOf(ReminderWindow("e", DayScope.ALL, 0, 8 * 60), ReminderWindow("l", DayScope.ALL, 21 * 60, 23 * 60 + 30))
        for (d in listOf(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 10, 25))) {
            val av = AvailabilityCalculator.available(d, d.atStartOfDay(zone).toInstant(), zone, input(windows = early))
            assertThat(av).isEqualTo(
                listOf(TimeInterval(at(d, 7), at(d, 8)), TimeInterval(at(d, 21), at(d, 22))),
            )
        }
    }

    @Test
    fun `window in non-existent hour on spring change is empty`() {
        val d = LocalDate.of(2026, 3, 29)
        val gapWindow = listOf(ReminderWindow("g", DayScope.ALL, 2 * 60, 3 * 60))
        val av = AvailabilityCalculator.available(d, d.atStartOfDay(zone).toInstant(), zone,
            AvailabilityInput(gapWindow, WindowMode.SAME, emptyList(), emptyList(), emptyList()))
        assertThat(av).isEmpty()
    }

    @Test
    fun `window in doubled hour on autumn change lasts two real hours`() {
        val d = LocalDate.of(2026, 10, 25)
        val w = listOf(ReminderWindow("g", DayScope.ALL, 2 * 60, 3 * 60))
        val av = AvailabilityCalculator.available(d, d.atStartOfDay(zone).toInstant(), zone,
            AvailabilityInput(w, WindowMode.SAME, emptyList(), emptyList(), emptyList()))
        assertThat(minutes(av)).isEqualTo(120L)
    }

    @Test
    fun `activity buffer blocks before and during`() {
        val act = ActivityBlock(at(monday, 11), 45, ActivityStatus.PLANNED, 60, 0, 45)
        val av = AvailabilityCalculator.available(monday, at(monday, 6), zone, input(activities = listOf(act)))
        assertThat(overlaps(av, at(monday, 10), at(monday, 11, 45))).isEqualTo(false)
        assertThat(av.any { it.start == at(monday, 11, 45) && it.end == at(monday, 12, 30) }).isTrue()
    }

    @Test
    fun `running stopwatch blocks until now plus typical duration`() {
        val act = ActivityBlock(at(monday, 11, 20), null, ActivityStatus.RUNNING, 60, 0, 45)
        val now = at(monday, 11, 30)
        val av = AvailabilityCalculator.available(monday, now, zone, input(activities = listOf(act)))
        assertThat(av.first().start).isEqualTo(at(monday, 12, 15))
    }

    @Test
    fun `activity without time blocks nothing, not happened blocks nothing`() {
        val noTime = ActivityBlock(null, 45, ActivityStatus.DONE, 60, 0, 45)
        val notHappened = ActivityBlock(at(monday, 11), 45, ActivityStatus.NOT_HAPPENED, 60, 0, 45)
        val av = AvailabilityCalculator.available(monday, at(monday, 6), zone, input(activities = listOf(noTime, notHappened)))
        assertThat(minutes(av)).isEqualTo(270L)
    }

    @Test
    fun `back-dated activity only blocks the remaining part`() {
        val act = ActivityBlock(at(monday, 11), 45, ActivityStatus.DONE, 60, 0, 45)
        val av = AvailabilityCalculator.available(monday, at(monday, 11, 50), zone, input(activities = listOf(act)))
        assertThat(av.first().start).isEqualTo(at(monday, 11, 50))
    }

    @Test
    fun `window mode weekday weekend falls back to ALL`() {
        val weekend = ReminderWindow("we", DayScope.WEEKEND, 9 * 60, 10 * 60)
        val ws = TestData.windows + weekend
        assertThat(AvailabilityCalculator.windowsFor(monday.plusDays(5), ws, WindowMode.WEEKDAY_WEEKEND)).isEqualTo(listOf(weekend))
        assertThat(AvailabilityCalculator.windowsFor(monday, ws, WindowMode.WEEKDAY_WEEKEND)).isEqualTo(TestData.windows)
        assertThat(AvailabilityCalculator.windowsFor(monday, ws, WindowMode.SAME)).isEqualTo(TestData.windows)
    }

    @Test
    fun `interval subtraction`() {
        val a = TimeInterval(at(monday, 8), at(monday, 12))
        val cut = TimeInterval(at(monday, 9), at(monday, 10))
        assertThat(ZonedIntervals.subtract(listOf(a), listOf(cut))).isEqualTo(
            listOf(TimeInterval(at(monday, 8), at(monday, 9)), TimeInterval(at(monday, 10), at(monday, 12))),
        )
        assertThat(ZonedIntervals.total(listOf(a))).isEqualTo(Duration.ofHours(4))
    }
}
