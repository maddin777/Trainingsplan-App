package de.martin.trainingsplan.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import de.martin.trainingsplan.data.seed.SeedData
import de.martin.trainingsplan.domain.time.AppClock

/**
 * Baut die Datenbank. /PF4430/ Seed beim Anlegen in einer Transaktion. /PF2060/ WAL-Modus.
 * /PF2070/ fallbackToDestructiveMigration ist verboten; Migrationen werden hier registriert.
 * /PF4420/ DB-Kopie vor Migration über [PreMigrationBackup] (M8). TODO(DB v2): Wiederherstellungsmodus.
 */
object DatabaseFactory {

    fun seedCallback(clock: AppClock): RoomDatabase.Callback = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            db.beginTransaction()
            try {
                SeedData.insertAll(db, clock.today(), clock.now().toEpochMilli())
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun create(context: Context, clock: AppClock): TrainingDatabase {
        // /PF4420/ Kopie vor einer Migration (nur wenn die gespeicherte Version kleiner als VERSION ist).
        // Ein Fehler beim Sichern verhindert den Start nicht (die Migration selbst läuft in einer Transaktion).
        runCatching { PreMigrationBackup.ensure(context) }
        return build(context, clock)
    }

    private fun build(context: Context, clock: AppClock): TrainingDatabase =
        Room.databaseBuilder(context, TrainingDatabase::class.java, TrainingDatabase.NAME)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(seedCallback(clock))
            .addMigrations(de.martin.trainingsplan.data.db.migration.MIGRATION_1_2)
            .build()

    fun createInMemory(context: Context, clock: AppClock): TrainingDatabase =
        Room.inMemoryDatabaseBuilder(context, TrainingDatabase::class.java)
            .addCallback(seedCallback(clock))
            .allowMainThreadQueries()
            .build()
}
