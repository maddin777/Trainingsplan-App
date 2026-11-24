package de.martin.trainingsplan.domain.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.domain.time.WeekCalc
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** /PF5010/ Woche und /PF5020/ Vorlagenauflösung; /LZ010/ Standardbelegung. */
class WeekPlanResolverTest {
    private val mon = TestData.MONDAY

    @Test
    fun `standard week - Mo S, Di M, Mi L, Do R, Fr L, Sa S, So M`() {
        val r = WeekPlanResolver(listOf(TestData.template()))
        val types = (0L..6L).map { r.plannedType(mon.plusDays(it)) }
        assertThat(types).containsExactly(
            DayType.HEAVY, DayType.MEDIUM, DayType.LIGHT, DayType.REST, DayType.LIGHT, DayType.HEAVY, DayType.MEDIUM,
        )
    }

    @Test
    fun `template with largest valid_from not after date applies`() {
        val changed = TestData.standardDays().map { if (it.dayOfWeek == DayOfWeek.THURSDAY) TemplateDay(it.dayOfWeek, DayType.LIGHT) else it }
        val r = WeekPlanResolver(listOf(TestData.template(), TestData.template(mon.plusWeeks(1), days = changed)))
        assertThat(r.plannedType(mon.plusDays(3))).isEqualTo(DayType.REST)
        assertThat(r.plannedType(mon.plusWeeks(1).plusDays(3))).isEqualTo(DayType.LIGHT)
        assertThat(r.plannedType(mon.plusWeeks(5).plusDays(3))).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `dates before the earliest template fall back to the earliest`() {
        val r = WeekPlanResolver(listOf(TestData.template(mon.plusWeeks(2))))
        assertThat(r.plannedType(mon)).isEqualTo(DayType.HEAVY)
    }

    @Test
    fun `snapshot of training_day wins for past days`() {
        val r = WeekPlanResolver(listOf(TestData.template()))
        assertThat(r.plannedType(mon, snapshot = DayType.LIGHT)).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `no template means rest`() {
        assertThat(WeekPlanResolver(emptyList()).plannedType(mon)).isEqualTo(DayType.REST)
    }

    @Test
    fun `valid from for immediately and next week`() {
        val wc = WeekCalc(DayOfWeek.MONDAY)
        val thu = mon.plusDays(3)
        assertThat(WeekPlanResolver.validFromForChange(thu, ChangeAppliesFrom.IMMEDIATELY, wc)).isEqualTo(thu)
        assertThat(WeekPlanResolver.validFromForChange(thu, ChangeAppliesFrom.NEXT_WEEK, wc)).isEqualTo(mon.plusWeeks(1))
        val sun = WeekCalc(DayOfWeek.SUNDAY)
        assertThat(WeekPlanResolver.validFromForChange(thu, ChangeAppliesFrom.NEXT_WEEK, sun)).isEqualTo(LocalDate.of(2026, 11, 22))
    }

    @Test
    fun `week calc - week start, program week, display number`() {
        val wc = WeekCalc(DayOfWeek.MONDAY)
        assertThat(wc.weekStart(mon.plusDays(6))).isEqualTo(mon)
        assertThat(wc.programWeek(mon.plusDays(6), mon)).isEqualTo(1)
        assertThat(wc.programWeek(mon.plusDays(7), mon.plusDays(3))).isEqualTo(2)
        assertThat(wc.displayWeekNumber(mon)).isEqualTo(47)
        val sat = WeekCalc(DayOfWeek.SATURDAY)
        assertThat(sat.weekStart(mon)).isEqualTo(LocalDate.of(2026, 11, 14))
        assertThat(wc.weeksBetween(mon, mon.plusDays(20)).size).isEqualTo(3)
    }
}
