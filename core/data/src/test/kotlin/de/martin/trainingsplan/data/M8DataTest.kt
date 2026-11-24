package de.martin.trainingsplan.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.martin.trainingsplan.data.db.DatabaseFactory
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.repo.ExerciseCatalogRepositoryImpl
import de.martin.trainingsplan.data.repo.ExerciseRepositoryImpl
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.domain.usecase.ExerciseCatalogUseCase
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
import java.time.LocalDate
import java.time.LocalTime

/** M8 gegen echte SQLite: eigene Übungen/Stufen (FK-Zyklus, eindeutige Reihenfolge, Protokollbezüge). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M8DataTest {
    private val clock = FakeClock().apply { setLocal(LocalDate.of(2026, 11, 16), LocalTime.of(9, 0)) }
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: TrainingDatabase
    private lateinit var exercises: ExerciseRepositoryImpl
    private lateinit var catalog: ExerciseCatalogUseCase

    @Before
    fun setUp() {
        db = DatabaseFactory.createInMemory(context, clock)
        exercises = ExerciseRepositoryImpl(db, clock)
        catalog = ExerciseCatalogUseCase(exercises, ExerciseCatalogRepositoryImpl(db, clock), clock, DomainEventBus())
    }

    @After
    fun tearDown() = db.close()

    private fun fkCheck(): Int = db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { it.count }

    @Test
    fun createReorderDeleteAgainstRoom() = runBlocking {
        val id = catalog.createExercise("Dips", Movement.PUSH, "Bank", gtgCapable = true).id!!
        val s2 = catalog.addStage(id, "Barren").id!!
        val s3 = catalog.addStage(id, "Ringe").id!!
        catalog.moveStage(s3, up = true)
        assertEquals(listOf("Bank", "Ringe", "Barren"), exercises.getStages(id).map { it.name })
        assertEquals(0, fkCheck())
        // ohne Protokolle: Stufe und Übung werden gelöscht
        assertFalse(catalog.deleteStage(s2).deactivatedInstead)
        assertEquals(listOf(0, 1), exercises.getStages(id).map { it.orderIndex })
        assertFalse(catalog.deleteExercise(id).deactivatedInstead)
        assertNull(exercises.getExercise(id))
        assertEquals(0, fkCheck())
    }

    @Test
    fun referencedEntriesAreDeactivatedInsteadOfDeleted() = runBlocking {
        val id = catalog.createExercise("Dips", Movement.PUSH, "Bank", gtgCapable = true).id!!
        val s2 = catalog.addStage(id, "Barren").id!!
        // Stufenwechsel = Protokollbezug für Übung und beide Stufen
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO gtg_set (id, date, performed_at, zone_id, exercise_id, stage_id, planned_reps, actual_reps, below_min_gap, source, created_at, updated_at) " +
                "VALUES ('g1', '2026-11-16', 0, 'Europe/Berlin', ?, ?, 5, 5, 0, 'APP', 0, 0)",
            arrayOf<Any?>(id, s2),
        )
        val r = catalog.deleteStage(s2)
        assertTrue(r.deactivatedInstead)
        assertFalse(exercises.getStages(id).first { it.id == s2 }.active)
        assertTrue(catalog.deleteExercise(id).deactivatedInstead)
        assertFalse(exercises.getExercise(id)!!.active)
        // eingebaute Übung: umbenennen ja, löschen nein
        assertTrue(catalog.renameExercise("ex-push", "Push-ups").ok)
        assertEquals("Push-ups", exercises.getExercise("ex-push")!!.name)
        assertFalse(catalog.deleteExercise("ex-push").ok)
    }
}
