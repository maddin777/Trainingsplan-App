package de.martin.trainingsplan.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import de.martin.trainingsplan.data.db.PreMigrationBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** /PF4420/ Kopie vor Migration: nur bei älterer Version, inkl. WAL-Inhalt, genau eine Kopie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreMigrationBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dbFile: File
    private lateinit var backupDir: File

    @Before
    fun setUp() {
        dbFile = context.getDatabasePath("migtest.db").apply { parentFile?.mkdirs(); delete() }
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        backupDir = File(context.filesDir, "backups-test").apply { deleteRecursively() }
    }

    /** Legt eine v[version]-Datenbank im WAL-Modus an; die Zeile wird NACH dem Umschalten auf WAL geschrieben. */
    private fun createDb(version: Int, value: String, keepOpen: Boolean = false): SQLiteDatabase {
        val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        db.enableWriteAheadLogging()
        db.execSQL("CREATE TABLE IF NOT EXISTS t (v TEXT)")
        db.execSQL("INSERT INTO t (v) VALUES (?)", arrayOf(value))
        db.version = version
        if (!keepOpen) db.close()
        return db
    }

    private fun values(file: File): List<String> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT v FROM t ORDER BY rowid", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        }

    @Test
    fun olderVersionIsCopiedWithWalContent() {
        createDb(1, "a")
        val backup = PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 2)
        assertNotNull(backup)
        assertEquals("migtest.db.v1.bak", backup!!.name)
        assertEquals(listOf("a"), values(backup))
        assertEquals(1, PreMigrationBackup.storedVersion(backup))
        // Original unverändert
        assertEquals(1, PreMigrationBackup.storedVersion(dbFile))
    }

    @Test
    fun walWritesOfAStillOpenConnectionAreIncluded() {
        val open = createDb(1, "a", keepOpen = true)
        open.execSQL("INSERT INTO t (v) VALUES ('b')")
        val backup = PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 2)
        open.close()
        assertEquals(listOf("a", "b"), values(backup!!))
    }

    @Test
    fun sameVersionMissingFileOrNewDatabaseCreateNoCopy() {
        assertNull(PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 2)) // Datei fehlt
        createDb(2, "a")
        assertNull(PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 2)) // aktuelle Version
        assertFalse(backupDir.exists() && backupDir.listFiles()!!.isNotEmpty())
    }

    @Test
    fun currentVersionIsDetectedFromTheHeaderAndShortFilesAreSafe() {
        createDb(2, "a")
        assertEquals(2, PreMigrationBackup.headerVersion(dbFile))
        assertNull(PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 2))
        assertFalse(backupDir.exists())
        // zu kurze Datei: Kopf unbekannt, kein Absturz
        val short = File(context.filesDir, "short.db").apply { writeBytes(ByteArray(10)) }
        assertNull(PreMigrationBackup.headerVersion(short))
    }

    @Test
    fun secondRunReplacesThePreviousCopy() {
        createDb(1, "a")
        PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 2)
        createDb(2, "b") // Version 2 mit zweiter Zeile
        val second = PreMigrationBackup.ensure(dbFile, backupDir, targetVersion = 3)
        assertEquals("migtest.db.v2.bak", second!!.name)
        val files = backupDir.listFiles()!!.map { it.name }
        assertEquals(listOf("migtest.db.v2.bak"), files)
        assertTrue(values(second).containsAll(listOf("a", "b")))
    }
}
