package de.martin.trainingsplan.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v2: Protokolltabelle für freie Satzblöcke. Bestehende Daten bleiben unberührt. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `set_log` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `item_key` TEXT NOT NULL, " +
                "`exercise_id` TEXT NOT NULL, `idx` INTEGER NOT NULL, `reps` INTEGER NOT NULL, `completed_at` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_set_log_date_item_key_idx` ON `set_log` (`date`, `item_key`, `idx`)")
    }
}
