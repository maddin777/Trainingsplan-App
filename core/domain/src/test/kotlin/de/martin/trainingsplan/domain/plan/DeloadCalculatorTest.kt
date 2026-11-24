package de.martin.trainingsplan.domain.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.settings.CountersMode
import de.martin.trainingsplan.domain.time.WeekCalc
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** /PF8020/ DeloadCalculator: N = 3/4/8/aus, FORCE_ON/OFF, Pausewochen, Wochenbeginn-Wechsel. */
class DeloadCalculatorTest {
    private val start = TestData.MONDAY
    private val monday = WeekCalc(DayOfWeek.MONDAY)

    private fun deloadWeekNumbers(calc: DeloadCalculator, weeks: Int, weekCalc: WeekCalc = monday): List<Int> {
        val until = start.plusWeeks(weeks.toLong() - 1)
        return calc.deloadWeeks(until).entries.filter { it.value }
            .map { weekCalc.programWeek(it.key, start) }
    }

    @Test
    fun `N = 4 - weeks 4, 8 and 12 are deload`() {
        val calc = DeloadCalculator(monday, start, 4)
        assertThat(deloadWeekNumbers(calc, 12)).containsExactly(4, 8, 12)
        assertThat(calc.isDeload(start.plusWeeks(3).plusDays(2))).isTrue()
        assertThat(calc.isDeload(start.plusWeeks(2))).isFalse()
    }

    @Test
    fun `N = 3 and N = 8`() {
        assertThat(deloadWeekNumbers(DeloadCalculator(monday, start, 3), 9)).containsExactly(3, 6, 9)
        assertThat(deloadWeekNumbers(DeloadCalculator(monday, start, 8), 16)).containsExactly(8, 16)
    }

    @Test
    fun `N off - never deload`() {
        assertThat(deloadWeekNumbers(DeloadCalculator(monday, start, null), 20)).isEqualTo(emptyList())
    }

    @Test
    fun `FORCE_ON pulls deload forward and restarts the rhythm`() {
        val w2 = start.plusWeeks(1)
        val calc = DeloadCalculator(monday, start, 4, mapOf(w2 to DeloadOverride.FORCE_ON))
        assertThat(deloadWeekNumbers(calc, 10)).containsExactly(2, 6, 10)
    }

    @Test
    fun `FORCE_OFF postpones deload to the following week`() {
        val w4 = start.plusWeeks(3)
        val calc = DeloadCalculator(monday, start, 4, mapOf(w4 to DeloadOverride.FORCE_OFF))
        assertThat(deloadWeekNumbers(calc, 9)).containsExactly(5, 9)
    }

    @Test
    fun `mostly paused weeks are not counted`() {
        val pause = Pause("p", PauseKind.PAUSE, start.plusWeeks(1), start.plusWeeks(1).plusDays(4), null, "PAUSE")
        val counted: (LocalDate) -> Boolean = { DeloadCalculator.isCountedWeek(it, listOf(pause), CountersMode.PAUSE) }
        val calc = DeloadCalculator(monday, start, 4, emptyMap(), counted)
        // Woche 2 zählt nicht → Deload in Woche 5 statt 4
        assertThat(deloadWeekNumbers(calc, 9)).containsExactly(5, 9)
        // Modus „weiterzählen" → normaler Rhythmus
        val cont: (LocalDate) -> Boolean = { DeloadCalculator.isCountedWeek(it, listOf(pause), CountersMode.CONTINUE) }
        assertThat(deloadWeekNumbers(DeloadCalculator(monday, start, 4, emptyMap(), cont), 8)).containsExactly(4, 8)
    }

    @Test
    fun `three paused days still count`() {
        val pause = Pause("p", PauseKind.PAUSE, start, start.plusDays(2), null, "PAUSE")
        assertThat(DeloadCalculator.isCountedWeek(start, listOf(pause), CountersMode.PAUSE)).isTrue()
        val reduced = Pause("r", PauseKind.REDUCED, start, start.plusDays(6), 75, "PAUSE")
        assertThat(DeloadCalculator.isCountedWeek(start, listOf(reduced), CountersMode.PAUSE)).isTrue()
    }

    @Test
    fun `changing first day of week shifts week boundaries retroactively`() {
        // Programmstart Mittwoch 18.11.2026; Wochenbeginn Sonntag → erste Woche beginnt So 15.11.
        val wed = start.plusDays(2)
        val sunday = WeekCalc(DayOfWeek.SUNDAY)
        val calc = DeloadCalculator(sunday, wed, 4)
        val deloads = calc.deloadWeeks(wed.plusWeeks(8)).filterValues { it }.keys.toList()
        assertThat(deloads).containsExactly(LocalDate.of(2026, 12, 6), LocalDate.of(2027, 1, 3))
        assertThat(deloads.all { it.dayOfWeek == DayOfWeek.SUNDAY }).isTrue()
    }

    @Test
    fun `counted week index for alternating density`() {
        assertThat(DeloadCalculator.countedWeekIndex(start.plusDays(6), start, monday)).isEqualTo(0)
        assertThat(DeloadCalculator.countedWeekIndex(start.plusWeeks(1), start, monday)).isEqualTo(1)
        assertThat(DeloadCalculator.countedWeekIndex(start.plusWeeks(3), start, monday) { it != start.plusWeeks(1) }).isEqualTo(2)
    }
}
