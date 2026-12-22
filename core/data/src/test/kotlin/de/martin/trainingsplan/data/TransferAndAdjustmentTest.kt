package de.martin.trainingsplan.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.martin.trainingsplan.data.db.DatabaseFactory
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.repo.ActivityRepositoryImpl
import de.martin.trainingsplan.data.repo.AppointmentRepositoryImpl
import de.martin.trainingsplan.data.repo.AssessmentRepositoryImpl
import de.martin.trainingsplan.data.repo.DataTransferRepositoryImpl
import de.martin.trainingsplan.data.repo.ExerciseRepositoryImpl
import de.martin.trainingsplan.data.repo.GtgRepositoryImpl
import de.martin.trainingsplan.data.repo.MaxTestRepositoryImpl
import de.martin.trainingsplan.data.repo.PlanRepositoryImpl
import de.martin.trainingsplan.data.repo.ProfileRepositoryImpl
import de.martin.trainingsplan.data.repo.SessionRepositoryImpl
import de.martin.trainingsplan.data.repo.SettingsRepositoryImpl
import de.martin.trainingsplan.data.repo.TrainingHistoryRepositoryImpl
import de.martin.trainingsplan.data.repo.WarningRepositoryImpl
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.settings.ExportScope
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.transfer.ImportException
import de.martin.trainingsplan.domain.transfer.ImportKind
import de.martin.trainingsplan.domain.usecase.ChangeActivityUseCase
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.domain.usecase.EnsureTrainingDayUseCase
import de.martin.trainingsplan.domain.usecase.LogGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.ObserveTrainingLogsUseCase
import de.martin.trainingsplan.domain.usecase.ObserveWeekWarningsUseCase
import de.martin.trainingsplan.domain.usecase.QuickActivityUseCase
import de.martin.trainingsplan.domain.usecase.ReconcileAdjustmentsUseCase
import de.martin.trainingsplan.domain.usecase.ReconcileWarningsUseCase
import de.martin.trainingsplan.domain.usecase.StartPauseUseCase
import de.martin.trainingsplan.domain.usecase.SuspendAppointmentUseCase
import de.martin.trainingsplan.domain.usecase.UpdateCompletionUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

/**
 * M5/M6 gegen echte SQLite: Absenkung/Anhebung über den Reconciler (UQ date/cause/trigger_ref), Pausen, Warnungen,
 * Erledigungsgrad; Export JSON/CSV, Import (Ersetzen + Zusammenführen), Alle Daten löschen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransferAndAdjustmentTest {
    private val today = LocalDate.of(2026, 11, 16) // Montag
    private val clock = FakeClock().apply { setLocal(today, LocalTime.of(9, 0)) }
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: TrainingDatabase

    @Before
    fun setUp() {
        db = DatabaseFactory.createInMemory(context, clock)
    }

    @After
    fun tearDown() = db.close()

    private fun count(sql: String): Int = db.openHelper.readableDatabase.query(sql).use { c ->
        c.moveToFirst()
        c.getInt(0)
    }

    @Test
    fun adjustmentsWarningsAndCompletionAgainstRoom() = runBlocking {
        val bus = DomainEventBus()
        val settings = SettingsRepositoryImpl(db, clock)
        val plan = PlanRepositoryImpl(db, clock)
        val exercises = ExerciseRepositoryImpl(db, clock)
        val activities = ActivityRepositoryImpl(db, clock)
        val appointments = AppointmentRepositoryImpl(db, clock)
        val sessions = SessionRepositoryImpl(db, clock)
        val maxTests = MaxTestRepositoryImpl(db, clock)
        val gtg = GtgRepositoryImpl(db, clock)
        val ctx = ObservePlanContextUseCase(settings, ProfileRepositoryImpl(db, clock), plan, exercises, clock, TrainingHistoryRepositoryImpl(db))
        val reconcile = ReconcileAdjustmentsUseCase(plan, activities, appointments, settings, ctx, clock)

        val e = QuickActivityUseCase(activities, clock, bus)("act-cycling")!!
        reconcile()
        reconcile() // idempotent (UQ date/cause/trigger_ref)
        assertEquals(1, count("SELECT COUNT(*) FROM day_adjustment"))
        assertEquals(DayType.MEDIUM, ctx.snapshot(today, today).effective(today).type)
        ChangeActivityUseCase(activities, bus).delete(e.id)
        reconcile()
        assertEquals(DayType.HEAVY, ctx.snapshot(today, today).effective(today).type)
        assertEquals(1, count("SELECT COUNT(*) FROM day_adjustment WHERE superseded = 1"))

        // Anhebung: Boxen Mittwoch ausgesetzt
        val wed = today.plusDays(2)
        SuspendAppointmentUseCase(appointments, clock, bus)("appt-boxing", wed)
        reconcile()
        assertEquals(DayType.MEDIUM, ctx.snapshot(wed, wed).effective(wed).type)

        // Warnungen: Donnerstag leicht → kein Ruhetag
        de.martin.trainingsplan.domain.usecase.SetManualDayTypeUseCase(plan, ctx, clock, bus)(today.plusDays(3), DayType.LIGHT)
        val observeWarnings = ObserveWeekWarningsUseCase(ctx, activities, appointments, sessions, AssessmentRepositoryImpl(db, clock), WarningRepositoryImpl(db, clock), clock)
        ReconcileWarningsUseCase(observeWarnings, ctx, WarningRepositoryImpl(db, clock), clock)()
        assertEquals(1, count("SELECT COUNT(*) FROM warning_event WHERE type = 'NO_REST_DAY' AND status = 'OPEN'"))

        // Pause und Erledigungsgrad
        EnsureTrainingDayUseCase(plan, ctx, clock)(today)
        LogGtgSetUseCase(gtg, exercises, maxTests, settings, clock, bus)("ex-push")
        UpdateCompletionUseCase(ctx, ObserveTrainingLogsUseCase(gtg, sessions, maxTests, activities), plan)(today)
        assertTrue(plan.getTrainingDay(today)!!.completion!! > 0.0)
        assertEquals(
            de.martin.trainingsplan.domain.usecase.PauseWriteResult.OK,
            StartPauseUseCase(plan, settings, clock, bus).pause(today.plusDays(1), null, PauseReason.ILLNESS, "Erkältung"),
        )
        assertTrue(ctx.snapshot(today.plusDays(1), today.plusDays(1)).effective(today.plusDays(1)).paused)
        assertEquals("ILLNESS", plan.observePauses().first().single().reasonCategory.name)
    }

    @Test
    fun exportImportAndDeleteAll() = runBlocking {
        val bus = DomainEventBus()
        val settings = SettingsRepositoryImpl(db, clock)
        val activities = ActivityRepositoryImpl(db, clock)
        val gtg = GtgRepositoryImpl(db, clock)
        val exercises = ExerciseRepositoryImpl(db, clock)
        val maxTests = MaxTestRepositoryImpl(db, clock)
        val transfer = DataTransferRepositoryImpl(db, clock, context)
        QuickActivityUseCase(activities, clock, bus)("act-swimming")
        LogGtgSetUseCase(gtg, exercises, maxTests, settings, clock, bus)("ex-push")
        settings.set(SettingsCatalog.gtgTargetSets, 10)
        SessionRepositoryImpl(db, clock).addSetLog(
            de.martin.trainingsplan.domain.model.SetLog("set-1", today, "SET:ex-push#1", "ex-push", 1, 8, clock.now()),
        )

        val json = transfer.exportJson(ExportScope.FULL, null, null)
        assertTrue(json.contains("\"format\": \"trainingsplan-app-export\""))
        assertTrue(json.contains("\"activity_entry\""))
        assertTrue(json.contains("\"setSize.percent\": 50")) // Defaults ausgeschrieben
        val csv = transfer.exportCsv()
        assertTrue(csv.contains("FREMDEINHEIT"))
        assertTrue(csv.contains("SATZ_VERTEILT"))
        assertTrue(json.contains("\"set_log\""))
        assertTrue(csv.contains("SATZBLOCK_SATZ"))

        // Alle Daten löschen: Seed neu, Protokolle weg
        transfer.deleteAll()
        assertEquals(0, count("SELECT COUNT(*) FROM activity_entry"))
        assertEquals(0, count("SELECT COUNT(*) FROM set_log"))
        assertEquals(6, count("SELECT COUNT(*) FROM activity_template"))
        assertEquals(1, count("SELECT COUNT(*) FROM user_profile WHERE onboarding_completed_at IS NULL"))
        assertEquals(5, settings.current()[SettingsCatalog.gtgTargetSets])

        // Vollständige Wiederherstellung
        val preview = transfer.preview(json)
        assertEquals(ImportKind.JSON_FULL, preview.kind)
        assertEquals(1, preview.counts["activity_entry"])
        transfer.import(json)
        assertEquals(1, count("SELECT COUNT(*) FROM activity_entry"))
        assertEquals(1, count("SELECT COUNT(*) FROM gtg_set"))
        assertEquals(1, count("SELECT COUNT(*) FROM set_log"))
        assertEquals(10, settings.current()[SettingsCatalog.gtgTargetSets])

        // CSV-Import (Zusammenführen): vorhandene ids → übersprungen
        val report = transfer.import(csv)
        assertEquals(ImportKind.CSV, report.kind)
        assertEquals(0, report.inserted["FREMDEINHEIT"] ?: 0)
        assertTrue((report.skipped["FREMDEINHEIT"] ?: 0) >= 1)
        // CSV bringt einen fehlenden Satzblock-Satz zurück
        db.openHelper.writableDatabase.execSQL("DELETE FROM set_log")
        transfer.import(csv)
        assertEquals(1, count("SELECT COUNT(*) FROM set_log WHERE exercise_id = 'ex-push' AND item_key = 'SET:ex-push#1' AND reps = 8"))

        // fremde Datei → Abbruch, Bestand unverändert
        try {
            transfer.import("{\"format\":\"etwas-anderes\"}")
            fail()
        } catch (e: ImportException) {
            assertEquals(ImportException.Code.NOT_AN_EXPORT, e.code)
        }
        // ungültige Zeile → Abbruch mit Tabelle/Zeile/Feld
        val broken = json.replace("\"durationMin\": 45", "\"durationMin\": \"x\"")
        try {
            transfer.import(broken)
            fail()
        } catch (e: ImportException) {
            assertEquals(ImportException.Code.INVALID_ROW, e.code)
        }
        assertEquals(1, count("SELECT COUNT(*) FROM activity_entry"))
    }
}
