package de.martin.trainingsplan.domain.warning

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.AssessmentContext
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.SelfAssessment
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSet
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.ActivityForm
import de.martin.trainingsplan.domain.usecase.TestEnv
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.LocalTime

/** /PF5670/ /PF5680/ Warnregeln inkl. SHOCK_LIMIT als Warnung; keine Gesamtbelastungsgrenze (/LF530/). */
class WarningEngineTest {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock)
    private val mon = TestData.MONDAY

    /** Manuelle Anpassung mit fortlaufendem Zeitstempel (jüngste gewinnt, /PF5110/). */
    private suspend fun manual(d: java.time.LocalDate, t: DayType) {
        clock.advanceBy(java.time.Duration.ofSeconds(1))
        env.setManual(d, t)
    }

    private suspend fun types() = env.observeWarnings(mon).first().map { it.type }

    @Test
    fun `standard week has no warnings`() = runTest {
        assertThat(types()).isEmpty()
    }

    @Test
    fun `consecutive heavy days also across the week boundary`() = runTest {
        manual(mon.plusDays(6), DayType.HEAVY) // So schwer, Mo der Folgewoche schwer
        val keys = env.observeWarnings(mon).first().map { it.dedupeKey }
        assertThat(keys).contains("CONSECUTIVE_HEAVY:${mon.plusDays(5)}") // Sa + So
        assertThat(keys).contains("CONSECUTIVE_HEAVY:${mon.plusDays(6)}") // So + Mo
    }

    @Test
    fun `hard activity counts as heavy day only when enabled`() = runTest {
        env.saveActivity(ActivityForm(templateId = "act-hiking", date = mon.plusDays(1), startMin = null, durationMin = 60, intensity = Intensity.HARD))
        assertThat(types()).contains(WarningType.CONSECUTIVE_HEAVY)
        env.settings.set(SettingsCatalog.warnHardActivityCountsAsHeavy, false)
        assertThat(types()).doesNotContain(WarningType.CONSECUTIVE_HEAVY)
    }

    @Test
    fun `shock limit is a warning, never a block`() = runTest {
        env.exercises.exercises.value = env.exercises.exercises.value + TestData.exercise(
            "ex-jump-squat", "jump_squat", de.martin.trainingsplan.domain.model.Movement.PLYO, "st-js",
            gtgCapable = false, gtgEnabled = false, densityCapable = false, sortOrder = 50,
        )
        manual(mon.plusDays(2), DayType.HEAVY) // dritter schwerer Tag mit Schock (Ersatzübung)
        val w = env.observeWarnings(mon).first().first { it.type == WarningType.SHOCK_LIMIT }
        assertThat(w.context["count"]).isEqualTo("3")
        assertThat(w.context["max"]).isEqualTo("2")
        // abgeschlossene Einheit am Montag zählt einmal, auch wenn Montag inzwischen gesenkt ist
        env.sessions.saveShockSession(
            ShockSession("s1", mon, "ex-jump-squat", "st", null, 5, 5, 90, clock.now(), null, "Europe/Berlin", SessionStatus.COMPLETED,
                listOf(ShockSet("x", "s1", 1, 5, ShockSetEnd.TARGET_REACHED, null, clock.now()))),
        )
        manual(mon, DayType.MEDIUM)
        assertThat(types()).contains(WarningType.SHOCK_LIMIT)
        env.settings.set(SettingsCatalog.warnShockLimit, false)
        assertThat(types()).doesNotContain(WarningType.SHOCK_LIMIT)
    }

    @Test
    fun `no rest day and activities preventing rest`() = runTest {
        manual(mon.plusDays(3), DayType.LIGHT)
        assertThat(types()).contains(WarningType.NO_REST_DAY)
        manual(mon.plusDays(3), DayType.REST)
        assertThat(types()).doesNotContain(WarningType.NO_REST_DAY)
        env.saveActivity(ActivityForm(templateId = "act-cycling", date = mon.plusDays(3), startMin = null, durationMin = 90, intensity = Intensity.HARD))
        assertThat(types()).contains(WarningType.NO_REST_DAY)
        env.settings.set(SettingsCatalog.activitiesPreventsRestDayFrom, de.martin.trainingsplan.domain.settings.PreventsRestDayFrom.NEVER)
        assertThat(types()).doesNotContain(WarningType.NO_REST_DAY)
    }

    @Test
    fun `heavy on appointment day and zero rir`() = runTest {
        manual(mon.plusDays(2), DayType.HEAVY)
        assertThat(types()).contains(WarningType.HEAVY_ON_APPOINTMENT_DAY)
        env.suspendAppointment("appt-boxing", mon.plusDays(2))
        assertThat(types()).doesNotContain(WarningType.HEAVY_ON_APPOINTMENT_DAY)
        env.assessments.add(SelfAssessment("a", mon, clock.now(), AssessmentContext.AFTER_SESSION, rir = 0))
        assertThat(types()).contains(WarningType.ZERO_RIR)
    }

    @Test
    fun `no total load limit - many activities alone never warn`() = runTest {
        env.settings.set(SettingsCatalog.warnHardActivityCountsAsHeavy, false)
        (0L..6L).forEach { d ->
            repeat(2) {
                env.saveActivity(ActivityForm(templateId = "act-cycling", date = mon.plusDays(d), startMin = null, durationMin = 180, intensity = Intensity.HARD))
            }
        }
        env.settings.set(SettingsCatalog.activitiesPreventsRestDayFrom, de.martin.trainingsplan.domain.settings.PreventsRestDayFrom.NEVER)
        assertThat(types()).isEmpty()
    }

    @Test
    fun `pause days produce no warnings unless enabled`() = runTest {
        manual(mon.plusDays(2), DayType.HEAVY)
        env.startPause.pause(mon, mon.plusDays(6), PauseReason.VACATION, null)
        assertThat(types()).isEmpty()
        env.settings.set(SettingsCatalog.pauseWarningsDuringPause, true)
        // pausierte Tage gelten als Ruhetag; schwere Tage sind pausiert → nur Regeln ohne Pausenbezug
        assertThat(types()).doesNotContain(WarningType.NO_REST_DAY)
    }

    @Test
    fun `lifecycle open resolved ignored and reopened`() = runTest {
        manual(mon.plusDays(3), DayType.LIGHT)
        env.reconcileWarnings()
        val ev = env.warnings.events.value.single()
        assertThat(ev.status).isEqualTo(WarningStatus.OPEN)

        manual(mon.plusDays(3), DayType.REST)
        env.reconcileWarnings()
        assertThat(env.warnings.events.value.single().status).isEqualTo(WarningStatus.RESOLVED)

        manual(mon.plusDays(3), DayType.LIGHT)
        env.reconcileWarnings()
        assertThat(env.warnings.events.value.single().status).isEqualTo(WarningStatus.OPEN)

        val view = env.observeWarnings(mon).first().single()
        env.setWarningStatus(view, WarningStatus.IGNORED)
        env.reconcileWarnings()
        assertThat(env.warnings.events.value.single().status).isEqualTo(WarningStatus.IGNORED)
        assertThat(env.observeWarnings(mon).first()).isEmpty()
    }
}
