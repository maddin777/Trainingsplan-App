package de.martin.trainingsplan.domain.adjust

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.settings.AutoMode
import de.martin.trainingsplan.domain.settings.LoweringFloor
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.ActivityForm
import de.martin.trainingsplan.domain.usecase.TestEnv
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.LocalTime

/**
 * /PF5770/–/PF5800/ Automatische Absenkung (/LF526/, /LF527/) und Anhebung (/LF162/) inkl. Vorrangregel
 * Pause > manuell > Absenkung > Anhebung > Plan (/PF5110/) und „entfällt ersatzlos" (/LF558/).
 * Woche ab Mo 16.11.2026: Mo HEAVY, Di MEDIUM, Mi LIGHT (Boxen), Do REST, Fr LIGHT (Boxen), Sa HEAVY, So MEDIUM.
 */
class AdjustmentReconcilerTest {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock)
    private val mon = TestData.MONDAY
    private val wed = mon.plusDays(2)
    private val thu = mon.plusDays(3)
    private val sat = mon.plusDays(5)

    private suspend fun effective(d: java.time.LocalDate) = env.observeContext.snapshot(d, d).effective(d)
    private suspend fun program(d: java.time.LocalDate) = env.observeContext.snapshot(d, d).program(d)

    @Test
    fun `quick action lowers today by one step and undo is permanent`() = runTest {
        val e = env.quickActivity("act-cycling")!!
        env.reconcile()
        val eff = effective(mon)
        assertThat(eff.type).isEqualTo(DayType.MEDIUM)
        assertThat(eff.source).isEqualTo(DayTypeSource.AUTO_ACTIVITY)
        // /LF558/ Schock, Leitern, BSS entfallen ersatzlos, bleiben manuell startbar
        val p = program(mon)
        assertThat(p.blocks.none { it is ProgramBlock.Ladder }).isTrue()
        assertThat(p.dropped.map { it.itemKey }).containsExactly(ItemKeys.SHOCK, ItemKeys.LADDER, ItemKeys.BSS)
        assertThat(p.dropped.all { it.status == ItemStatus.DROPPED }).isTrue()

        assertThat(env.autoActions.undo(mon, AdjustmentCause.AUTO_ACTIVITY)).isTrue()
        assertThat(effective(mon).type).isEqualTo(DayType.HEAVY)
        env.reconcile()
        assertThat(effective(mon).type).isEqualTo(DayType.HEAVY) // undone wird nicht neu angelegt
        assertThat(env.plan.adjustments.value).hasSize(1)
        assertThat(e.status).isEqualTo(ActivityStatus.DONE)
    }

    @Test
    fun `deleting the quick entry supersedes the lowering`() = runTest {
        val e = env.quickActivity("act-cycling")!!
        env.reconcile()
        env.changeActivity.delete(e.id)
        env.reconcile()
        assertThat(effective(mon).type).isEqualTo(DayType.HEAVY)
        assertThat(env.plan.adjustments.value.single().superseded).isTrue()
    }

    @Test
    fun `planned entry lowers, not happened reverts, done again reactivates same row`() = runTest {
        val e = env.saveActivity(ActivityForm(templateId = "act-swimming", date = sat, startMin = 18 * 60, durationMin = 45, intensity = Intensity.MEDIUM))!!
        assertThat(e.status).isEqualTo(ActivityStatus.PLANNED)
        env.reconcile()
        assertThat(effective(sat).type).isEqualTo(DayType.MEDIUM)
        val id = env.plan.adjustments.value.single().id

        env.changeActivity.setStatus(e.id, ActivityStatus.NOT_HAPPENED)
        env.reconcile()
        assertThat(effective(sat).type).isEqualTo(DayType.HEAVY)

        env.changeActivity.setStatus(e.id, ActivityStatus.DONE)
        env.reconcile()
        assertThat(effective(sat).type).isEqualTo(DayType.MEDIUM)
        assertThat(env.plan.adjustments.value.single().id).isEqualTo(id)
    }

    @Test
    fun `lowering for planned entries can be switched off and mode follows settings`() = runTest {
        env.settings.set(SettingsCatalog.activitiesLowerForPlanned, false)
        env.saveActivity(ActivityForm(templateId = "act-cycling", date = sat, startMin = null, durationMin = 60, intensity = Intensity.HARD))
        env.reconcile()
        assertThat(env.plan.adjustments.value).isEmpty()

        // Heute erfasst zählt immer; „nur Vorschlag" → SUGGESTED, Tagestyp unverändert
        env.settings.set(SettingsCatalog.activitiesTodayLowering, AutoMode.SUGGEST)
        env.quickActivity("act-cycling")
        env.reconcile()
        assertThat(env.plan.adjustments.value.single().mode).isEqualTo(AdjustmentMode.SUGGESTED)
        assertThat(effective(mon).type).isEqualTo(DayType.HEAVY)
        assertThat(env.autoActions.acceptSuggestion(mon, AdjustmentCause.AUTO_ACTIVITY)).isTrue()
        assertThat(effective(mon).type).isEqualTo(DayType.MEDIUM)
        assertThat(effective(mon).source).isEqualTo(DayTypeSource.MANUAL)

        env.settings.set(SettingsCatalog.activitiesTodayLowering, AutoMode.OFF)
        env.reconcile()
        assertThat(env.plan.adjustments.value.filter { it.cause == AdjustmentCause.AUTO_ACTIVITY && it.isActive }).isEmpty()
    }

    @Test
    fun `several activities use the strongest lowering and the floor`() = runTest {
        env.activityRepo.saveTemplate(TestData.swimming.copy(id = "act-strong", builtinKey = null, name = "Stark", loweringSteps = 2))
        env.quickActivity("act-cycling")
        env.quickActivity("act-strong")
        env.reconcile()
        assertThat(effective(mon).type).isEqualTo(DayType.LIGHT) // min statt Addition, Untergrenze leicht
        assertThat(env.plan.adjustments.value).hasSize(2)

        // Mittwoch leicht: keine Absenkung unter leicht; Untergrenze „Ruhe" erlaubt sie
        clock.setLocal(wed, LocalTime.of(9, 0))
        env.quickActivity("act-cycling")
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.LIGHT)
        env.settings.set(SettingsCatalog.activitiesLoweringFloor, LoweringFloor.REST)
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.REST)
    }

    @Test
    fun `rest days are never lowered and past days never changed`() = runTest {
        env.saveActivity(ActivityForm(templateId = "act-cycling", date = thu, startMin = null, durationMin = 60, intensity = Intensity.HARD))
        env.reconcile()
        assertThat(env.plan.adjustments.value).isEmpty()
        clock.setLocal(mon.plusDays(1), LocalTime.of(9, 0))
        env.saveActivity(ActivityForm(templateId = "act-cycling", date = mon, startMin = null, durationMin = 60, intensity = Intensity.HARD))
        env.reconcile()
        assertThat(env.plan.adjustments.value.none { it.date == mon }).isTrue()
    }

    @Test
    fun `suspended appointment raises the day, restore supersedes, suspend again raises`() = runTest {
        env.suspendAppointment("appt-boxing", wed)
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.MEDIUM)
        assertThat(effective(wed).source).isEqualTo(DayTypeSource.AUTO_APPOINTMENT_CANCEL)
        // /PF5040/ angehobener Tag erhält einen Dichteblock (Übung über Ersatzregel)
        assertThat(program(wed).blocks.any { it is ProgramBlock.Density }).isTrue()

        env.restoreAppointment("appt-boxing", wed)
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.LIGHT)

        env.suspendAppointment("appt-boxing", wed)
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.MEDIUM)

        assertThat(env.autoActions.undo(wed, AdjustmentCause.AUTO_APPOINTMENT_CANCEL)).isTrue()
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `raise is suppressed by a flexible activity and honours steps and maximum`() = runTest {
        env.suspendAppointment("appt-boxing", wed)
        env.saveActivity(ActivityForm(templateId = "act-hiking", date = wed, startMin = null, durationMin = 60, intensity = Intensity.LIGHT))
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.LIGHT) // Wandern senkt nicht, verhindert aber die Anhebung

        val fri = mon.plusDays(4)
        env.settings.set(SettingsCatalog.cancelRaiseSteps, 2)
        env.suspendAppointment("appt-boxing", fri)
        env.reconcile()
        assertThat(effective(fri).type).isEqualTo(DayType.MEDIUM) // Obergrenze mittel
        env.settings.set(SettingsCatalog.cancelRaiseMaxType, DayType.HEAVY)
        env.reconcile()
        assertThat(effective(fri).type).isEqualTo(DayType.HEAVY)

        env.settings.set(SettingsCatalog.cancelRaiseMode, AutoMode.OFF)
        env.reconcile()
        assertThat(effective(fri).type).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `rest day is never raised and another appointment blocks the raise`() = runTest {
        val thuAppt = FixedAppointment("appt-thu", "Training", true, (1 shl 3) or (1 shl 2), 18 * 60, 19 * 60, 0, 0)
        env.appointments.saveAppointment(thuAppt)
        env.suspendAppointment("appt-thu", thu)
        env.reconcile()
        assertThat(effective(thu).type).isEqualTo(DayType.REST)

        // Mittwoch: Boxen abgesagt, aber „Training" findet statt → keine Anhebung
        env.suspendAppointment("appt-boxing", wed)
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.LIGHT)
    }

    @Test
    fun `priority pause over manual over lowering over raising over plan`() = runTest {
        env.suspendAppointment("appt-boxing", wed)
        clock.setLocal(wed, LocalTime.of(8, 0))
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.MEDIUM)
        // Fremdeinheit verhindert die Anhebung; Leicht kann nicht weiter gesenkt werden → Plan
        env.quickActivity("act-cycling")
        env.reconcile()
        assertThat(effective(wed).type).isEqualTo(DayType.LIGHT)
        env.setManual(wed, DayType.HEAVY)
        assertThat(effective(wed).type).isEqualTo(DayType.HEAVY)
        assertThat(env.startPause.pause(wed, wed, de.martin.trainingsplan.domain.model.PauseReason.ILLNESS, null).name).isEqualTo("OK")
        val e = effective(wed)
        assertThat(e.paused).isTrue()
        assertThat(program(wed).blocks).isEmpty()
        assertThat(program(wed).dropped).isEmpty()
    }

    @Test
    fun `pure reconciler leaves undone rows and supersedes rows without trigger`() {
        val s = de.martin.trainingsplan.domain.settings.Settings.DEFAULTS
        val row = de.martin.trainingsplan.domain.model.DayAdjustment(
            "a1", mon, DayType.HEAVY, DayType.MEDIUM, AdjustmentCause.AUTO_ACTIVITY, "gone", null, AdjustmentMode.APPLIED,
            undone = false, superseded = false, createdAt = clock.now(),
        )
        val changes = AdjustmentReconciler.reconcile(
            ReconcileInput(mon, clock.zone(), clock.now(), s, { DayType.HEAVY }, emptyList(), emptyMap(), emptyList(), emptyList(), listOf(row, row.copy(id = "a2", triggerRef = "x", undone = true)), { "n" }),
        )
        assertThat(changes).containsExactly(AdjustmentChange.Supersede("a1"))
        assertThat(AdjustmentReconciler.appointmentTakesPlace(wed, listOf(TestData.boxing), emptyList())).isTrue()
        assertThat(AdjustmentReconciler.appointmentTakesPlace(thu, listOf(TestData.boxing), emptyList())).isFalse()
        assertThat(env.plan.adjustments.value).isEmpty()
        assertThat(row.isActive).isTrue()
        assertThat(changes.firstOrNull()).isNotNull()
    }
}
