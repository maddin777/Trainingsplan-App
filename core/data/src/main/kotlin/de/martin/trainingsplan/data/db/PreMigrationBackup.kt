package de.martin.trainingsplan.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * /PF4420/ Automatische Kopie der Datenbank vor einer Migration.
 *
 * Vor dem Öffnen durch Room wird die vorhandene Datei gelesen (`PRAGMA user_version`). Ist die gespeicherte Version
 * kleiner als die Zielversion ([TrainingDatabase.VERSION]), wird zuerst das WAL in die Hauptdatei übernommen
 * (`PRAGMA wal_checkpoint(TRUNCATE)` – im WAL-Modus kann die Hauptdatei sonst veraltet sein) und danach eine Kopie
 * `trainingsplan.db.v<alt>.bak` im app-internen Speicher (`files/backups/`) abgelegt. Es gibt genau eine Kopie; eine
 * vorherige wird ersetzt. Kein `VACUUM INTO` (erst ab SQLite 3.27, auf API 26–29 nicht vorhanden).
 *
 * Der Wiederherstellungsmodus nach fehlgeschlagener Migration ist noch nicht gebaut (bekannte Lücke, BAU-STATUS).
 */
object PreMigrationBackup {
    const val DIR = "backups"
    private const val SUFFIX = ".bak"

    fun backupName(dbName: String, oldVersion: Int) = "$dbName.v$oldVersion$SUFFIX"

    /** Für die App-Datenbank; liefert die angelegte Kopie oder `null` (keine Datei, keine Migration nötig). */
    fun ensure(context: Context, targetVersion: Int = TrainingDatabase.VERSION, dbName: String = TrainingDatabase.NAME): File? {
        val db = context.getDatabasePath(dbName)
        return ensure(db, File(context.filesDir, DIR), targetVersion)
    }

    /** Gespeicherte Schema-Version der Datei (0 = leer/neu), `null` wenn die Datei fehlt. */
    fun storedVersion(dbFile: File): Int? {
        if (!dbFile.exists()) return null
        return SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
    }

    /**
     * `user_version` aus dem Dateikopf (Bytes 60–63, big-endian) ohne die Datenbank zu öffnen; null bei kurzer Datei.
     * Im WAL-Modus kann der Kopf nur **hinter** der echten Version zurückliegen, nie davor – er dient daher nur zum
     * Überspringen (aktuelle Version → keine Migration möglich), nie als Entscheidung für eine Kopie.
     */
    fun headerVersion(dbFile: File): Int? = runCatching {
        dbFile.inputStream().use { input ->
            val buf = ByteArray(100)
            var read = 0
            while (read < buf.size) {
                val n = input.read(buf, read, buf.size - read)
                if (n < 0) break
                read += n
            }
            if (read < 64) null
            else ((buf[60].toInt() and 0xFF) shl 24) or ((buf[61].toInt() and 0xFF) shl 16) or
                ((buf[62].toInt() and 0xFF) shl 8) or (buf[63].toInt() and 0xFF)
        }
    }.getOrNull()

    fun ensure(dbFile: File, backupDir: File, targetVersion: Int): File? {
        if (!dbFile.exists()) return null
        // Schneller Weg bei jedem normalen Start: kein Öffnen (kein Schreibzugriff, kein Journal-Wechsel).
        // Kurze/leere Hauptdatei (WAL noch nicht übernommen) → genauer Weg über SQLite.
        val header = headerVersion(dbFile)
        if (header != null && header >= targetVersion) return null
        val old = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            val v = db.version
            if (v in 1 until targetVersion) {
                // WAL vollständig in die Hauptdatei schreiben, damit die Kopie alle Änderungen enthält.
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            }
            v
        }
        if (old !in 1 until targetVersion) return null
        backupDir.mkdirs()
        val target = File(backupDir, backupName(dbFile.name, old))
        val tmp = File(backupDir, target.name + ".tmp")
        dbFile.copyTo(tmp, overwrite = true)
        // Genau eine Kopie: vorherige Sicherungen (auch anderer Versionen) ersetzen.
        backupDir.listFiles { f -> f.name.startsWith(dbFile.name + ".v") && f.name.endsWith(SUFFIX) }?.forEach { it.delete() }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return target
    }
}
