package de.martin.trainingsplan.domain.usecase

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.settings.DeloadReminderMode
import de.martin.trainingsplan.domain.settings.PullVariant
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** /PF5340/ /PF5350/ /PF5370/ /PF5910/ /PF6340/ Use Cases der Erinnerungen, Termine, Ersteinrichtung. */
class ReminderUseCaseTest {
    private val clock = FakeClock()
    private val env = TestEnv(clock)
    private val monday = TestData.MONDAY

    private fun sets(plan: ReminderDayPlan) = plan.plan.reminders.sumOf { it.exerciseIds.size }

    @Test
    fun `normal day plans eight reminders per exercise and a rollover`() = runTest {
        clock.setLocal(monday, LocalTime.of(6, 0))
        val p = env.observeReminders.snapshot()
        assertThat(p.active).isTrue()
        assertThat(sets(p)).isEqualTo(16)
        assertThat(p.dayRolloverAt).isEqualTo(ZonedDateTime.of(monday.plusDays(1), LocalTime.of(0, 0, 30), clock.zone()).toInstant())
    }

    @Test
    fun `disabled, rest day and pause plan nothing`() = runTest {
        clock.setLocal(monday.plusDays(3), LocalTime.of(6, 0)) // Donnerstag = Ruhetag
        assertThat(env.observeReminders.snapshot().active).isFalse()
        clock.setLocal(monday, LocalTime.of(6, 0))
        env.plan.pauses.value = listOf(Pause("p", PauseKind.PAUSE, monday, null, null, "PAUSE"))
        assertThat(env.observeReminders.snapshot().active).isFalse()
        env.plan.pauses.value = emptyList()
        env.settings.set(SettingsCatalog.remindersEnabled, false)
        assertThat(env.observeReminders.snapshot().active).isFalse()
    }

    @Test
    fun `deload modes reduced normal off`() = runTest {
        val deloadMonday = monday.plusWeeks(3) // N = 4 → Woche 4 Deload
        clock.setLocal(deloadMonday, LocalTime.of(6, 0))
        assertThat(sets(env.observeReminders.snapshot())).isEqualTo(8) // 2 × 4
        env.settings.set(SettingsCatalog.remindersDeloadMode, DeloadReminderMode.NORMAL)
        assertThat(sets(env.observeReminders.snapshot())).isEqualTo(16)
        env.settings.set(SettingsCatalog.remindersDeloadMode, DeloadReminderMode.OFF)
        assertThat(env.observeReminders.snapshot().active).isFalse()
    }

    @Test
    fun `logged sets reduce remaining reminders`() = runTest {
        clock.setLocal(monday, LocalTime.of(6, 0))
        env.recordMax("ex-push", "st-push-floor", 10, de.martin.trainingsplan.domain.model.InputMode.NUMBER)
        repeat(3) { env.logSet("ex-push") }
        val p = env.observeReminders.snapshot()
        assertThat(p.plan.reminders.count { "ex-push" in it.exerciseIds }).isEqualTo(5)
    }

    @Test
    fun `snooze keeps status and skips blocked time`() = runTest {
        val wed = monday.plusDays(2)
        clock.setLocal(wed, LocalTime.of(11, 40))
        val t1 = env.snooze("ex-push")
        assertThat(t1).isEqualTo(ZonedDateTime.of(wed, LocalTime.of(12, 10), clock.zone()).toInstant())
        clock.setLocal(wed, LocalTime.of(16, 40))
        assertThat(env.snooze("ex-push")).isEqualTo(ZonedDateTime.of(wed, LocalTime.of(20, 30), clock.zone()).toInstant())
        clock.setLocal(wed, LocalTime.of(21, 50))
        assertThat(env.snooze("ex-push")).isEqualTo(ZonedDateTime.of(wed.plusDays(1), LocalTime.of(7, 0), clock.zone()).toInstant())
        env.skipGtg("ex-push", true)
        env.snooze("ex-push")
        val st = env.plan.getItemStatus(wed, ItemKeys.gtg("ex-push"))
        assertThat(st?.status).isEqualTo(ItemStatus.SKIPPED_TODAY)
        assertThat(st?.snoozedUntil).isNotNull()
    }

    @Test
    fun `suspend and restore appointment for a date`() = runTest {
        clock.setLocal(monday, LocalTime.of(6, 0))
        val wed = monday.plusDays(2)
        assertThat(env.suspendAppointment("appt-boxing", wed)).isTrue()
        assertThat(env.appointments.exceptions.value.single().date).isEqualTo(wed)
        assertThat(env.suspendAppointment("appt-boxing", monday.minusDays(1))).isFalse()
        assertThat(env.restoreAppointment("appt-boxing", wed)).isTrue()
        assertThat(env.appointments.exceptions.value.isEmpty()).isTrue()
    }

    @Test
    fun `rollover backfills skipped days`() = runTest {
        clock.setLocal(monday, LocalTime.of(6, 0))
        env.rollover()
        clock.setLocal(monday.plusDays(4), LocalTime.of(0, 1))
        env.rollover()
        assertThat(env.plan.days.value.keys).isEqualTo((0L..4L).map { monday.plusDays(it) }.toSet())
    }

    @Test
    fun `onboarding sets program start and pull variant`() = runTest {
        clock.setLocal(monday, LocalTime.of(6, 0))
        val start = LocalDate.of(2026, 11, 9)
        assertThat(env.onboarding(CompleteOnboardingUseCase.Input(start, hasPullupBar = true, disclaimerAccepted = true))).isTrue()
        assertThat(env.profile.state.value?.programStartDate).isEqualTo(start)
        assertThat(env.profile.state.value?.onboardingCompletedAt).isNotNull()
        assertThat(env.settings.current()[SettingsCatalog.ladderPullVariant]).isEqualTo(PullVariant.PULLUP)
        assertThat(env.exercises.getExercise("ex-pull")?.currentStageId).isEqualTo("st-pull-pullup")
        env.onboarding(CompleteOnboardingUseCase.Input(start, hasPullupBar = false, disclaimerAccepted = true))
        assertThat(env.settings.current()[SettingsCatalog.ladderPullVariant]).isEqualTo(PullVariant.ROW)
        assertThat(env.settings.current()[SettingsCatalog.ladderPullTopRung]).isEqualTo(5)
        assertThat(env.exercises.getExercise("ex-pull")?.currentStageId).isEqualTo("st-pull-row")
        assertThat(env.exercises.changes.first().last().reason.name).isEqualTo("ONBOARDING")
    }

    @Test
    fun `onboarding skip only marks completion`() = runTest {
        env.onboarding.skip()
        assertThat(env.profile.state.value?.onboardingCompletedAt).isNotNull()
        assertThat(env.profile.state.value?.disclaimerAcceptedAt).isNull()
        // Seed-Stufe Rudern → Variante ROW (Leitern = GtG-Stufe)
        assertThat(env.settings.current()[SettingsCatalog.ladderPullVariant]).isEqualTo(PullVariant.ROW)
    }
}
