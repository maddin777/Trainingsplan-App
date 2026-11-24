package de.martin.trainingsplan.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.martin.trainingsplan.data.db.DatabaseFactory
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.repo.ActivityRepositoryImpl
import de.martin.trainingsplan.data.repo.AppointmentRepositoryImpl
import de.martin.trainingsplan.data.repo.DataTransferRepositoryImpl
import de.martin.trainingsplan.data.repo.PlanRepositoryImpl
import de.martin.trainingsplan.data.repo.ReminderConfigRepositoryImpl
import de.martin.trainingsplan.data.repo.SettingsRepositoryImpl
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.settings.ExportScope
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.transfer.CsvCodec
import de.martin.trainingsplan.domain.transfer.ImportException
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.domain.usecase.QuickActivityUseCase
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

/** M7 gegen echte SQLite: CSV-Import aller Protokolltypen, Aufzählungsprüfung, Gruppe zurücksetzen, Deload-Override. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M7DataTest {
    private val today = LocalDate.of(2026, 11, 16)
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

    private fun row(typ: String, vararg pairs: Pair<String, String>): Map<String, String?> =
        mapOf("typ" to typ, "datum" to "2026-11-15", "zeitzone" to "Europe/Berlin") + pairs.toMap()

    @Test
    fun csvImportOfAllLogTypesWithParentsAndDuplicates() = runBlocking {
        val transfer = DataTransferRepositoryImpl(db, clock, context)
        val csv = CsvCodec.document(
            listOf(
                row("DICHTEBLOCK", "id" to "db1", "uhrzeit" to "10:00:00", "uebung" to "ex-bss", "wdh_ist" to "12", "dauer_s" to "900", "satzgroesse" to "5"),
                row("DICHTEBLOCK_SATZ", "id" to "ds1", "eltern_id" to "db1", "uhrzeit" to "10:01:00", "satz_nr" to "1", "zaehlt" to "1", "dauer_s" to "60"),
                row("DICHTEBLOCK_SATZ", "eltern_id" to "db1", "uhrzeit" to "10:02:00", "satz_nr" to "2", "zaehlt" to "0", "dauer_s" to "120"),
                row("DICHTEBLOCK_SATZ", "eltern_id" to "fehlt", "satz_nr" to "1"),
                row("LEITER_SPROSSE", "uhrzeit" to "11:00:00", "uebung" to "ex-push", "bewegung" to "PUSH", "leiter_nr" to "1", "sprosse" to "1", "wdh_ist" to "1"),
                row("LEITER_SPROSSE", "uhrzeit" to "11:00:10", "uebung" to "ex-push", "bewegung" to "PUSH", "leiter_nr" to "1", "sprosse" to "2", "wdh_ist" to "2"),
                row("SCHOCK_SATZ", "uhrzeit" to "10:50:00", "uebung" to "ex-jump-squat", "satz_nr" to "1", "wdh_geplant" to "5", "wdh_ist" to "5", "status" to "TARGET_REACHED"),
                row("BSS_SATZ", "uhrzeit" to "11:30:00", "seite" to "LEFT", "satz_nr" to "1", "wdh_ist" to "8"),
                row("LEITER_REDUKTION", "bewegung" to "PUSH", "leiter_nr" to "1"),
            ),
        )
        val report = transfer.import(csv)
        assertEquals(1, report.inserted["DICHTEBLOCK"])
        assertEquals(2, report.inserted["DICHTEBLOCK_SATZ"])
        assertEquals(2, report.inserted["LEITER_SPROSSE"])
        assertEquals(1, report.inserted["SCHOCK_SATZ"])
        assertEquals(1, report.inserted["BSS_SATZ"])
        assertEquals(1, report.rejected["DICHTEBLOCK_SATZ"])
        assertEquals(1, report.rejected["LEITER_REDUKTION"])
        assertEquals(1, count("SELECT COUNT(*) FROM ladder_session"))
        assertEquals(1, count("SELECT COUNT(*) FROM ladder WHERE top_rung_target = 2"))
        assertEquals(1, count("SELECT COUNT(*) FROM density_set WHERE counts = 0"))
        assertEquals(1, count("SELECT COUNT(*) FROM bss_session WHERE status = 'COMPLETED'"))

        // erneuter Import: alles übersprungen (id bzw. natürlicher Schlüssel)
        val again = transfer.import(csv)
        assertEquals(0, again.insertedTotal)
        assertEquals(7, again.skippedTotal)
        assertEquals(2, count("SELECT COUNT(*) FROM ladder_rung"))
    }

    @Test
    fun unknownEnumValueAbortsImportWithTableRowField() = runBlocking {
        val transfer = DataTransferRepositoryImpl(db, clock, context)
        QuickActivityUseCase(ActivityRepositoryImpl(db, clock), clock, DomainEventBus())("act-swimming")
        val json = transfer.exportJson(ExportScope.FULL, null, null)
        val broken = json.replace("\"followupState\": \"NONE\"", "\"followupState\": \"VIELLEICHT\"")
        assertTrue(broken != json)
        try {
            transfer.preview(broken)
            fail()
        } catch (e: ImportException) {
            assertEquals(ImportException.Code.INVALID_ROW, e.code)
            assertTrue(e.detail, e.detail.contains("activity_entry") && e.detail.contains("followupState"))
        }
        val newer = json.replace("\"formatVersion\": 1", "\"formatVersion\": 2")
        try {
            transfer.preview(newer)
            fail()
        } catch (e: ImportException) {
            assertEquals(ImportException.Code.NEWER_VERSION, e.code)
        }
    }

    @Test
    fun resetGroupRestoresSeedRowsAndDeactivatesCustomRows() = runBlocking {
        val settings = SettingsRepositoryImpl(db, clock)
        val activities = ActivityRepositoryImpl(db, clock)
        val swim = activities.observeTemplates().first().single { it.id == "act-swimming" }
        activities.saveTemplate(swim.copy(name = "Kraulen", loweringSteps = 2, active = false))
        activities.saveTemplate(swim.copy(id = "own", builtinKey = null, name = "Klettern"))
        settings.set(SettingsCatalog.activitiesDistance, de.martin.trainingsplan.domain.settings.DistanceUnit.KM)

        settings.resetGroup(SettingGroup.ACTIVITIES, deactivateCustomRows = false)
        var all = activities.observeTemplates().first()
        assertEquals("res:activity_swimming", all.single { it.id == "act-swimming" }.name)
        assertEquals(1, all.single { it.id == "act-swimming" }.loweringSteps)
        assertTrue(all.single { it.id == "act-swimming" }.active)
        assertTrue(all.single { it.id == "own" }.active)
        assertEquals(de.martin.trainingsplan.domain.settings.DistanceUnit.OFF, settings.current()[SettingsCatalog.activitiesDistance])

        settings.resetGroup(SettingGroup.ACTIVITIES, deactivateCustomRows = true)
        all = activities.observeTemplates().first()
        assertTrue(!all.single { it.id == "own" }.active)

        // G02 Boxen, G13 Zeitfenster
        val appointments = AppointmentRepositoryImpl(db, clock)
        appointments.saveAppointment(FixedAppointment("appt-boxing", "Boxen", true, 1, 18 * 60, 19 * 60, 60, 0))
        appointments.saveAppointment(FixedAppointment("appt-x", "Chor", true, 2, 18 * 60, 19 * 60, 0, 0))
        settings.resetGroup(SettingGroup.APPOINTMENTS, deactivateCustomRows = true)
        val appts = appointments.observeFixedAppointments().first()
        assertEquals(19 * 60, appts.single { it.id == "appt-boxing" }.startMin)
        assertTrue(!appts.single { it.id == "appt-x" }.active)
        val config = ReminderConfigRepositoryImpl(db, clock)
        config.deleteWindow("rw-2")
        settings.resetGroup(SettingGroup.REMINDERS, deactivateCustomRows = true)
        assertEquals(4, config.observeWindows().first().size)
    }

    @Test
    fun weekOverrideSetAndDelete() = runBlocking {
        val plan = PlanRepositoryImpl(db, clock)
        plan.setWeekOverride(today, DeloadOverride.FORCE_ON)
        assertEquals(DeloadOverride.FORCE_ON, plan.observeWeekOverrides().first()[today])
        plan.setWeekOverride(today, DeloadOverride.FORCE_OFF)
        assertEquals(DeloadOverride.FORCE_OFF, plan.observeWeekOverrides().first()[today])
        plan.setWeekOverride(today, null)
        assertTrue(plan.observeWeekOverrides().first().isEmpty())
    }
}
