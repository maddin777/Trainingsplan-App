package de.martin.trainingsplan.data

import androidx.test.core.app.ApplicationProvider
import de.martin.trainingsplan.data.db.DatabaseFactory
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.repo.ExerciseRepositoryImpl
import de.martin.trainingsplan.data.repo.GtgRepositoryImpl
import de.martin.trainingsplan.data.repo.MaxTestRepositoryImpl
import de.martin.trainingsplan.data.repo.PlanRepositoryImpl
import de.martin.trainingsplan.data.repo.ProfileRepositoryImpl
import de.martin.trainingsplan.data.repo.SettingsRepositoryImpl
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.progression.StageDirection
import de.martin.trainingsplan.domain.settings.PullVariant
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.ChangeStageUseCase
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.domain.usecase.EnsureTrainingDayUseCase
import de.martin.trainingsplan.domain.usecase.LogGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.ObserveGtgDayUseCase
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.RecordMaxTestUseCase
import de.martin.trainingsplan.domain.usecase.SetManualDayTypeUseCase
import de.martin.trainingsplan.data.repo.ActivityBlockRepositoryImpl
import de.martin.trainingsplan.data.repo.AppointmentRepositoryImpl
import de.martin.trainingsplan.data.repo.ReminderConfigRepositoryImpl
import de.martin.trainingsplan.data.repo.ReminderLogRepositoryImpl
import de.martin.trainingsplan.data.repo.SessionRepositoryImpl
import de.martin.trainingsplan.data.repo.TimerStateRepositoryImpl
import de.martin.trainingsplan.data.repo.TrainingHistoryRepositoryImpl
import de.martin.trainingsplan.domain.density.DensityEngine
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.ReminderAction
import de.martin.trainingsplan.domain.model.ReminderKind
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.usecase.AvailabilityInputSource
import de.martin.trainingsplan.domain.usecase.CompleteOnboardingUseCase
import de.martin.trainingsplan.domain.usecase.DayRolloverUseCase
import de.martin.trainingsplan.domain.usecase.DensityUseCases
import de.martin.trainingsplan.domain.usecase.LadderUseCases
import de.martin.trainingsplan.domain.usecase.ObserveReminderPlanUseCase
import de.martin.trainingsplan.domain.usecase.RestoreAppointmentUseCase
import de.martin.trainingsplan.domain.usecase.SessionSupport
import de.martin.trainingsplan.domain.usecase.SnoozeGtgUseCase
import de.martin.trainingsplan.domain.usecase.SuspendAppointmentUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/**
 * /PF9010/ Room-DB v1 mit allen Tabellen aus 4.2 und Seed (/PF4430/); Repositories gegen echte SQLite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseSeedTest {
    private val today = LocalDate.of(2026, 11, 16) // Montag
    private val clock = FakeClock().apply { setLocal(today, LocalTime.of(9, 0)) }
    private lateinit var db: TrainingDatabase

    @Before
    fun setUp() {
        db = DatabaseFactory.createInMemory(ApplicationProvider.getApplicationContext(), clock)
    }

    @After
    fun tearDown() = db.close()

    private fun count(sql: String): Int = db.openHelper.readableDatabase.query(sql).use { c ->
        c.moveToFirst()
        c.getInt(0)
    }

    @Test
    fun allTablesExist() {
        val n = count(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name NOT IN " +
                "('android_metadata', 'room_master_table', 'sqlite_sequence')",
        )
        assertEquals(TrainingDatabase.TABLE_COUNT, n)
    }

    @Test
    fun seedCounts() {
        assertEquals(7, count("SELECT COUNT(*) FROM exercise"))
        assertEquals(16, count("SELECT COUNT(*) FROM exercise_stage"))
        assertEquals(8, count("SELECT COUNT(*) FROM exercise_stage WHERE exercise_id = 'ex-push'"))
        assertEquals(1, count("SELECT COUNT(*) FROM week_template"))
        assertEquals(7, count("SELECT COUNT(*) FROM week_template_day"))
        assertEquals(1, count("SELECT COUNT(*) FROM fixed_appointment WHERE id = 'appt-boxing' AND start_min = 1140 AND end_min = 1230 AND buffer_before_min = 120"))
        assertEquals(6, count("SELECT COUNT(*) FROM activity_template"))
        assertEquals(4, count("SELECT COUNT(*) FROM reminder_window"))
        assertEquals(1, count("SELECT COUNT(*) FROM quiet_period WHERE kind = 'NIGHT' AND start_min = 1320 AND end_min = 420"))
        assertEquals(1, count("SELECT COUNT(*) FROM user_profile WHERE program_start_date = '2026-11-16'"))
        assertEquals(0, count("SELECT COUNT(*) FROM exercise WHERE current_stage_id IS NULL"))
        assertEquals(0, count("SELECT COUNT(*) FROM app_setting"))
    }

    @Test
    fun foreignKeysAreConsistent() {
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
    }

    @Test
    fun standardWeekPlanAndExercises() = runBlocking {
        val plan = PlanRepositoryImpl(db, clock)
        val t = plan.observeTemplates().first().single()
        assertEquals(today, t.validFrom)
        val types = DayOfWeek.entries.map { t.day(it).dayType }
        assertEquals(
            listOf(DayType.HEAVY, DayType.MEDIUM, DayType.LIGHT, DayType.REST, DayType.LIGHT, DayType.HEAVY, DayType.MEDIUM),
            types,
        )
        assertEquals("ex-jump-squat", t.day(DayOfWeek.MONDAY).shockExerciseId)
        assertEquals("ex-explosive-pushup", t.day(DayOfWeek.SATURDAY).shockExerciseId)
        assertEquals(DensityMode.ALTERNATE, t.day(DayOfWeek.SUNDAY).densityMode)
        val ex = ExerciseRepositoryImpl(db, clock).observeExercises().first()
        assertEquals(listOf("ex-push", "ex-pull"), ex.filter { it.gtgEnabled }.map { it.id })
        assertEquals("st-push-floor", ex.first { it.id == "ex-push" }.currentStageId)
    }

    @Test
    fun settingsRoundtripValidationAndReset() = runBlocking {
        val repo = SettingsRepositoryImpl(db, clock)
        assertEquals(50, repo.current()[SettingsCatalog.setSizePercent])
        assertTrue(repo.set(SettingsCatalog.setSizePercent, 60))
        assertFalse(repo.set(SettingsCatalog.setSizePercent, 61)) // Schrittweite 5
        assertEquals(60, repo.observe().first()[SettingsCatalog.setSizePercent])
        assertTrue(repo.set(SettingsCatalog.deloadEveryWeeks, null))
        assertNull(repo.current()[SettingsCatalog.deloadEveryWeeks])
        // Variantenwechsel setzt oberste Sprosse mit (/PF7420/)
        assertTrue(repo.set(SettingsCatalog.ladderPullVariant, PullVariant.ROW))
        assertEquals(5, repo.current()[SettingsCatalog.ladderPullTopRung])
        repo.resetGroup(SettingGroup.SET_SIZE)
        assertEquals(50, repo.current()[SettingsCatalog.setSizePercent])
        repo.reset(SettingsCatalog.deloadEveryWeeks)
        assertEquals(4, repo.current()[SettingsCatalog.deloadEveryWeeks])
    }

    @Test
    fun templateSaveReplacesSameValidFrom() = runBlocking {
        val plan = PlanRepositoryImpl(db, clock)
        val days = DayOfWeek.entries.map { TemplateDay(it, DayType.LIGHT) }
        plan.saveTemplate(today.plusWeeks(1), days)
        plan.saveTemplate(today.plusWeeks(1), days.map { it.copy(dayType = DayType.MEDIUM) })
        val templates = plan.observeTemplates().first()
        assertEquals(2, templates.size)
        assertEquals(DayType.MEDIUM, templates.last().day(DayOfWeek.MONDAY).dayType)
    }

    @Test
    fun useCasesAgainstRealDatabase() = runBlocking {
        val settings = SettingsRepositoryImpl(db, clock)
        val profile = ProfileRepositoryImpl(db, clock)
        val plan = PlanRepositoryImpl(db, clock)
        val exercises = ExerciseRepositoryImpl(db, clock)
        val maxTests = MaxTestRepositoryImpl(db, clock)
        val gtg = GtgRepositoryImpl(db, clock)
        val bus = DomainEventBus()
        val ctx = ObservePlanContextUseCase(settings, profile, plan, exercises, clock, TrainingHistoryRepositoryImpl(db))

        EnsureTrainingDayUseCase(plan, ctx, clock)()
        assertEquals(DayType.HEAVY, plan.getTrainingDay(today)!!.plannedType)

        maxTests.addRequest(MaxTestRequest("rq-1", "ex-push", MaxTestReason.ONBOARDING, today, null, null))
        val max = RecordMaxTestUseCase(maxTests, exercises, settings, clock, bus)("ex-push", "st-push-floor", 15, InputMode.COUNTER)!!
        assertEquals(7, max.computedSetSize)
        assertTrue(maxTests.openRequests("ex-push").isEmpty())

        val log = LogGtgSetUseCase(gtg, exercises, maxTests, settings, clock, bus)
        assertFalse(log("ex-push")!!.belowMinGap)
        clock.advanceBy(Duration.ofMinutes(10))
        val second = log("ex-push")!!
        assertTrue(second.belowMinGap)
        assertEquals(7, second.set.plannedReps)

        val overview = ObserveGtgDayUseCase(ctx, exercises, gtg, maxTests)(today).first()
        assertEquals(2, overview.exercises.first { it.exercise.id == "ex-push" }.done)

        val change = ChangeStageUseCase(exercises, maxTests, settings, clock, bus).step("ex-push", StageDirection.UP)!!
        assertEquals("st-push-feet-elevated", change.newStage.id)
        assertEquals(1, exercises.observeProgressionChanges("ex-push").first().size)
        assertEquals(MaxTestReason.STAGE_CHANGE, maxTests.openRequests("ex-push").single().reason)

        assertTrue(SetManualDayTypeUseCase(plan, ctx, clock, bus)(today, DayType.LIGHT))
        assertEquals(DayType.LIGHT, ctx.snapshot(today, today).effective(today).type)
        assertEquals(DayType.LIGHT, plan.getTrainingDay(today)!!.effectiveType)
    }

    /** M3/M4: Termine/Ausnahmen, Zeitfenster, Erinnerungsplan, Ersteinrichtung, Einheiten gegen echte SQLite. */
    @Test
    fun remindersAndSessionsAgainstRealDatabase() = runBlocking {
        val settings = SettingsRepositoryImpl(db, clock)
        val profile = ProfileRepositoryImpl(db, clock)
        val plan = PlanRepositoryImpl(db, clock)
        val exercises = ExerciseRepositoryImpl(db, clock)
        val maxTests = MaxTestRepositoryImpl(db, clock)
        val gtg = GtgRepositoryImpl(db, clock)
        val appointments = AppointmentRepositoryImpl(db, clock)
        val config = ReminderConfigRepositoryImpl(db, clock)
        val log = ReminderLogRepositoryImpl(db)
        val sessions = SessionRepositoryImpl(db, clock)
        val history = TrainingHistoryRepositoryImpl(db)
        val bus = DomainEventBus()
        val ctx = ObservePlanContextUseCase(settings, profile, plan, exercises, clock, history)
        val availability = AvailabilityInputSource(settings, config, appointments, ActivityBlockRepositoryImpl(db))

        assertEquals(4, config.observeWindows().first().size)
        assertEquals(1, config.observeQuietPeriods().first().size)

        // Mittwoch aussetzen/wieder einsetzen (/LF160/)
        val wed = today.plusDays(2)
        assertTrue(SuspendAppointmentUseCase(appointments, clock, bus)("appt-boxing", wed))
        assertEquals(1, appointments.observeExceptions(wed, wed).first().size)
        assertTrue(SuspendAppointmentUseCase(appointments, clock, bus)("appt-boxing", wed)) // ersetzt, kein UQ-Fehler
        assertTrue(RestoreAppointmentUseCase(appointments, clock, bus)("appt-boxing", wed))
        assertTrue(appointments.observeExceptions(wed, wed).first().isEmpty())

        // Erinnerungsplan heute (Mo 09:00): 2 Übungen × 8 Sätze, Rest des Tages
        val plans = ObserveReminderPlanUseCase(clock, ObserveGtgDayUseCase(ctx, exercises, gtg, maxTests), ctx, availability, log, plan)
        val p = plans.snapshot()
        assertTrue(p.active)
        assertTrue(p.plan.reminders.isNotEmpty())
        log.insert(ReminderLogEntry("rl-1", ReminderKind.SET, clock.now(), clock.now(), listOf("ex-push", "ex-pull")))
        log.setAction("rl-1", ReminderAction.DONE, clock.now())
        assertEquals(ReminderAction.DONE, log.since(clock.now().minusSeconds(1)).single().action)

        // Später: Status bleibt, snoozed_until gesetzt
        val until = SnoozeGtgUseCase(plan, settings, availability, clock, bus)("ex-push")
        assertEquals(until, plan.getItemStatus(today, ItemKeys.gtg("ex-push"))!!.snoozedUntil)

        // Ersteinrichtung
        val onboarding = CompleteOnboardingUseCase(profile, exercises, settings, clock, bus)
        assertTrue(onboarding(CompleteOnboardingUseCase.Input(today.minusDays(7), hasPullupBar = true, disclaimerAccepted = true)))
        assertEquals("st-pull-pullup", exercises.getExercise("ex-pull")!!.currentStageId)
        assertTrue(profile.observe().first()!!.onboardingCompletedAt != null)

        // Rollover legt fehlende Tage an
        DayRolloverUseCase(plan, EnsureTrainingDayUseCase(plan, ctx, clock), clock, bus, ctx, maxTests)()
        assertEquals(today, plan.latestTrainingDayDate())

        // Leitern: anlegen, Sprossen, Reduktion, Abschluss
        val ladders = LadderUseCases(sessions, exercises, settings, SessionSupport(plan, sessions, settings, bus), clock)
        val block = ctx.snapshot(today, today).program(today).blocks.filterIsInstance<ProgramBlock.Ladder>().single()
        val created = ladders.start(today, block, LadderOrder.ALTERNATE)!!
        var s = ladders.observe(today).first().single()
        assertEquals(created.id, s.id)
        assertEquals(6, ladders.completeRung(s)!!.restSec) // nach Sprosse 1: 6 s
        s = ladders.observe(today).first().single()
        val red = ladders.reduce(s, applyToRest = true)!!
        assertEquals(4, red.newTop)
        s = ladders.observe(today).first().single()
        assertEquals(4, s.movements.first { it.movement == Movement.PUSH }.ladders.last().topRungTarget)
        ladders.finish(s, rir = 2)
        assertEquals(SessionStatus.COMPLETED, ladders.observe(today).first().single().status)
        assertEquals(ItemStatus.DONE, plan.getItemStatus(today, ItemKeys.LADDER)!!.status)
        assertTrue(today in history.observeActiveDates().first())

        // Dichteblock und Timer-Zustand
        val density = DensityUseCases(sessions, exercises, maxTests, settings, SessionSupport(plan, sessions, settings, bus), clock)
        val prepared = density.prepare(today, "ex-bss", 15)!!
        assertEquals(5, prepared.setSize)
        val started = density.start(prepared)
        density.addSet(started, 1_000, DensityEngine.TapResult.COUNTED)
        val withSet = density.observe(today).first().single()
        assertEquals(1, withSet.validSets)
        density.setCounts(withSet, withSet.sets.single().id, false)
        assertEquals(0, density.observe(today).first().single().validSets)
        val timers = TimerStateRepositoryImpl(db)
        timers.save(TimerState("t1", TimerKind.DENSITY, started.id, clock.now(), 0, 1, 900_000, clock.now().plusSeconds(900), null, 0, TimerRunState.RUNNING))
        timers.save(TimerState("t2", TimerKind.DENSITY, started.id, clock.now(), 0, 1, 900_000, clock.now().plusSeconds(900), null, 0, TimerRunState.PAUSED))
        assertEquals(TimerRunState.PAUSED, timers.all().single().state)
    }
}
