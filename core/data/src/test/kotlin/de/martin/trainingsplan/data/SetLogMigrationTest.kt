package de.martin.trainingsplan.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.db.entity.SetLogEntity
import de.martin.trainingsplan.data.db.migration.MIGRATION_1_2
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v1 → v2: `set_log` kommt dazu, vorhandene Daten bleiben; Room prüft beim Öffnen das Schema. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetLogMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "mig12.db"

    private fun open() = Room.databaseBuilder(context, TrainingDatabase::class.java, name)
        .addMigrations(MIGRATION_1_2).allowMainThreadQueries().build()

    @Test
    fun `migration keeps data and yields the schema Room expects`() = runBlocking {
        context.deleteDatabase(name)
        // Stand v1 herstellen: aktuelles Schema ohne set_log, Version zurückgesetzt.
        val first = open()
        first.openHelper.writableDatabase.apply {
            execSQL("INSERT INTO app_setting (`key`, value, updated_at) VALUES ('k', '1', 0)")
            execSQL("DROP TABLE set_log")
            execSQL("PRAGMA user_version = 1")
        }
        first.close()

        val db = open()
        db.openHelper.writableDatabase.query("SELECT value FROM app_setting WHERE `key` = 'k'").use { c ->
            c.moveToFirst()
            assertEquals("1", c.getString(0))
        }
        db.sessionDao().insertSetLog(SetLogEntity("a", "2026-12-22", "SET:x:2x10#1", "x", 1, 10, 0))
        assertEquals(1, db.sessionDao().observeSetLogs("2026-12-22", "2026-12-22").first().size)
        assertEquals(2, db.openHelper.writableDatabase.version)
        db.close()
    }
}
