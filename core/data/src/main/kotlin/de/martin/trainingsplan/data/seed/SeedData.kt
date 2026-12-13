package de.martin.trainingsplan.data.seed

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

/**
 * /PF4430/ Seed-Daten, eingefügt beim Anlegen der DB in einer Transaktion (RoomDatabase.Callback.onCreate):
 * Übungen + Stufen (/PF5570/, /PF5540/), Standardwochenplan (/PF5020/), Boxen (/PF4130/),
 * Aktivitätsarten (/PF5710/), Zeitfenster und Nachtruhe (/PF7942/, /PF7944/), Profil (/PF4110/).
 * Eingebaute Texte als Ressourcen-Schlüssel mit Präfix `res:` (/PF4140/). Feste, lesbare IDs (/PF4010/).
 */
object SeedData {

    const val RES = "res:"

    data class SeedStage(val id: String, val builtinKey: String, val unilateral: Boolean = false) {
        /** Ressourcenbasis, z. B. "stage_push_wall" → stage_push_wall_name/_desc/_tech. */
        val resBase: String get() = id.removePrefix("st-").replace('-', '_').let { "stage_$it" }
    }

    data class SeedExercise(
        val id: String,
        val builtinKey: String,
        val movement: String,
        val gtgCapable: Boolean,
        val gtgEnabled: Boolean,
        val densityCapable: Boolean,
        val sortOrder: Int,
        val currentStageId: String,
        val stages: List<SeedStage>,
    )

    /** /PF5570/ Reihenfolge leicht → schwer. Startstufen: push Boden, pull Rudern (Annahme, s. BAU-STATUS), squat Kniebeugen. */
    val exercises: List<SeedExercise> = listOf(
        SeedExercise(
            "ex-push", "push", "PUSH", gtgCapable = true, gtgEnabled = true, densityCapable = true, sortOrder = 10,
            currentStageId = "st-push-floor",
            stages = listOf(
                SeedStage("st-push-wall", "push.wall"),
                SeedStage("st-push-table", "push.table"),
                SeedStage("st-push-floor", "push.floor"),
                SeedStage("st-push-feet-elevated", "push.feet_elevated"),
                SeedStage("st-push-pause", "push.pause"),
                SeedStage("st-push-close", "push.close"),
                SeedStage("st-push-staggered", "push.staggered"),
                SeedStage("st-push-tempo", "push.tempo"),
            ),
        ),
        SeedExercise(
            "ex-pull", "pull", "PULL", gtgCapable = true, gtgEnabled = true, densityCapable = true, sortOrder = 20,
            currentStageId = "st-pull-row",
            stages = listOf(SeedStage("st-pull-row", "pull.row"), SeedStage("st-pull-pullup", "pull.pullup")),
        ),
        SeedExercise(
            "ex-squat", "squat", "LEGS", gtgCapable = true, gtgEnabled = false, densityCapable = false, sortOrder = 30,
            currentStageId = "st-squat-squat",
            stages = listOf(SeedStage("st-squat-squat", "squat.squat"), SeedStage("st-squat-bss", "squat.bss", unilateral = true)),
        ),
        SeedExercise(
            "ex-bss", "bss", "LEGS", gtgCapable = false, gtgEnabled = false, densityCapable = true, sortOrder = 40,
            currentStageId = "st-bss-bss",
            stages = listOf(SeedStage("st-bss-bss", "bss.bss", unilateral = true)),
        ),
        SeedExercise(
            "ex-jump-squat", "jump_squat", "PLYO", gtgCapable = false, gtgEnabled = false, densityCapable = false, sortOrder = 50,
            currentStageId = "st-jump-squat", stages = listOf(SeedStage("st-jump-squat", "jump_squat.base")),
        ),
        SeedExercise(
            "ex-explosive-pushup", "explosive_pushup", "PLYO", gtgCapable = false, gtgEnabled = false, densityCapable = false,
            sortOrder = 60, currentStageId = "st-explosive-pushup", stages = listOf(SeedStage("st-explosive-pushup", "explosive_pushup.base")),
        ),
        SeedExercise(
            "ex-depth-jump", "depth_jump", "PLYO", gtgCapable = false, gtgEnabled = false, densityCapable = false, sortOrder = 70,
            currentStageId = "st-depth-jump", stages = listOf(SeedStage("st-depth-jump", "depth_jump.base")),
        ),
    )

    const val TEMPLATE_ID = "wt-seed"
    const val BOXING_ID = "appt-boxing"

    /** /PF5020/ Standardwochenplan; ISO-Wochentag → (Typ, Schock, Dichte-Modus, Dichte, Dichte-Alternative). */
    val weekPlan: List<Array<Any?>> = listOf(
        arrayOf(1, "HEAVY", "ex-jump-squat", "NONE", null, null),
        // Beine nur Mo (Schock) und Sa (BSS): Dienstag Oberkörper-Dichteblock, So wechselt Push/Pull.
        arrayOf(2, "MEDIUM", null, "ALTERNATE", "ex-pull", "ex-push"),
        arrayOf(3, "LIGHT", null, "NONE", null, null),
        arrayOf(4, "REST", null, "NONE", null, null),
        arrayOf(5, "LIGHT", null, "NONE", null, null),
        arrayOf(6, "HEAVY", "ex-explosive-pushup", "NONE", null, null),
        arrayOf(7, "MEDIUM", null, "ALTERNATE", "ex-push", "ex-pull"),
    )

    data class SeedActivity(
        val id: String,
        val key: String,
        val icon: String,
        val color: Int,
        val legs: String,
        val push: String,
        val pullShoulders: String,
        val core: String,
        val endurance: String,
        val lowering: Int,
        val sortOrder: Int,
    )

    /** /PF5710/ Aktivitätsarten inkl. „Boxen (Zusatzeinheit)". */
    val activities: List<SeedActivity> = listOf(
        SeedActivity("act-swimming", "swimming", "swim", 0xFF0288D1.toInt(), "LIGHT", "LIGHT", "MEDIUM", "LIGHT", "MEDIUM", 1, 10),
        SeedActivity("act-cycling", "cycling", "bike", 0xFF7CB342.toInt(), "MEDIUM", "NONE", "NONE", "NONE", "MEDIUM", 1, 20),
        SeedActivity("act-running", "running", "run", 0xFFF4511E.toInt(), "MEDIUM", "NONE", "NONE", "LIGHT", "HIGH", 1, 30),
        SeedActivity("act-hiking", "hiking", "hike", 0xFF6D4C41.toInt(), "LIGHT", "NONE", "NONE", "NONE", "LIGHT", 0, 40),
        SeedActivity("act-other", "other", "other", 0xFF757575.toInt(), "LIGHT", "LIGHT", "LIGHT", "LIGHT", "LIGHT", 1, 50),
        SeedActivity("act-boxing", "boxing_extra", "boxing", 0xFFC62828.toInt(), "NONE", "HIGH", "MEDIUM", "MEDIUM", "HIGH", 1, 60),
    )

    /** /PF7942/ Zeitfenster ALL: 07:00–08:00, 11:30–12:30, 15:00–16:30, 18:00–19:00. */
    val reminderWindows: List<Pair<Int, Int>> = listOf(420 to 480, 690 to 750, 900 to 990, 1080 to 1140)

    /** Bitmaske Mi + Fr (Bit 0 = Mo). */
    const val BOXING_DAYS_MASK = (1 shl 2) or (1 shl 4)
    const val ALL_DAYS_MASK = 0b111_1111

    private fun SupportSQLiteDatabase.put(table: String, vararg pairs: Pair<String, Any?>) {
        val cv = ContentValues()
        pairs.forEach { (k, v) ->
            when (v) {
                null -> cv.putNull(k)
                is String -> cv.put(k, v)
                is Int -> cv.put(k, v)
                is Long -> cv.put(k, v)
                is Boolean -> cv.put(k, if (v) 1 else 0)
                else -> error("Typ nicht unterstützt: $k")
            }
        }
        insert(table, SQLiteDatabase.CONFLICT_ABORT, cv)
    }

    // ------------------------------------------------------------------ /PF7002/ Gruppe zurücksetzen (Tabellenwerte)

    private fun cv(vararg pairs: Pair<String, Any?>) = ContentValues().apply {
        pairs.forEach { (k, v) ->
            when (v) {
                null -> putNull(k)
                is String -> put(k, v)
                is Int -> put(k, v)
                is Long -> put(k, v)
                is Boolean -> put(k, if (v) 1 else 0)
                else -> error("Typ nicht unterstützt: $k")
            }
        }
    }

    /** Aktualisiert die Zeile `id` bzw. legt sie an (kein REPLACE: Fremdschlüssel der Einträge bleiben erhalten). */
    private fun SupportSQLiteDatabase.upsertRow(table: String, id: String, values: ContentValues, createdAt: Long) {
        if (update(table, SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(id)) == 0) {
            values.put("id", id)
            values.put("created_at", createdAt)
            insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
        }
    }

    /** G14: eingebaute Aktivitätsarten auf Seed-Werte (/PF5710/); eigene Arten optional deaktivieren. */
    fun resetActivities(db: SupportSQLiteDatabase, now: Long, deactivateCustom: Boolean) {
        activities.forEach { a ->
            db.upsertRow(
                "activity_template", a.id,
                cv(
                    "builtin_key" to a.key, "name" to "${RES}activity_${a.key}", "icon_key" to a.icon, "color_argb" to a.color,
                    "load_legs" to a.legs, "load_push" to a.push, "load_pull_shoulders" to a.pullShoulders, "load_core" to a.core,
                    "load_endurance" to a.endurance, "typical_duration_min" to 45, "default_intensity" to "MEDIUM", "buffer_before_min" to 60,
                    "buffer_after_min" to 0, "lowering_steps" to a.lowering, "active" to true, "sort_order" to a.sortOrder, "updated_at" to now,
                ),
                now,
            )
        }
        if (deactivateCustom) {
            db.execSQL("UPDATE activity_template SET active = 0, updated_at = ? WHERE builtin_key IS NULL", arrayOf<Any?>(now))
        }
    }

    /** G02: Boxen-Termin auf Seed-Werte (/PF7110/–/PF7150/); weitere Termine optional deaktivieren. */
    fun resetAppointments(db: SupportSQLiteDatabase, now: Long, deactivateCustom: Boolean) {
        db.upsertRow(
            "fixed_appointment", BOXING_ID,
            cv(
                "name" to "${RES}appointment_boxing", "active" to true, "days_mask" to BOXING_DAYS_MASK, "start_min" to 19 * 60,
                "end_min" to 20 * 60 + 30, "buffer_before_min" to 120, "buffer_after_min" to 0, "sort_order" to 10, "updated_at" to now,
            ),
            now,
        )
        if (deactivateCustom) db.execSQL("UPDATE fixed_appointment SET active = 0, updated_at = ? WHERE id <> ?", arrayOf<Any?>(now, BOXING_ID))
    }

    /**
     * G13: Zeitfenster „Alle Tage" und Nachtruhe auf Seed-Werte (/PF7942/, /PF7944/). Zeitfenster/Ruhezeiten haben
     * keine Aktiv-Spalte – eigene Zeilen werden daher bei `removeCustom` gelöscht.
     */
    fun resetReminderConfig(db: SupportSQLiteDatabase, now: Long, removeCustom: Boolean) {
        val seedIds = reminderWindows.indices.map { "rw-${it + 1}" }
        if (removeCustom) {
            db.execSQL("DELETE FROM reminder_window WHERE id NOT IN (${seedIds.joinToString { "?" }})", seedIds.toTypedArray())
            db.execSQL("DELETE FROM quiet_period WHERE kind = 'CUSTOM'")
        }
        reminderWindows.forEachIndexed { i, (start, end) ->
            db.upsertRow(
                "reminder_window", seedIds[i],
                cv("day_scope" to "ALL", "start_min" to start, "end_min" to end, "label" to null, "sort_order" to (i + 1) * 10, "updated_at" to now),
                now,
            )
        }
        db.upsertRow(
            "quiet_period", "qp-night",
            cv("kind" to "NIGHT", "days_mask" to ALL_DAYS_MASK, "start_min" to 22 * 60, "end_min" to 7 * 60, "label" to null, "updated_at" to now),
            now,
        )
    }

    /** Fügt alle Seed-Daten ein. Muss innerhalb einer Transaktion aufgerufen werden. */
    fun insertAll(db: SupportSQLiteDatabase, today: LocalDate, now: Long) {
        val ts = arrayOf("created_at" to now, "updated_at" to now)
        db.put(
            "user_profile", "id" to "profile", "display_name" to null, "program_start_date" to today.toString(),
            "onboarding_completed_at" to null, "disclaimer_accepted_at" to null, *ts,
        )

        // Übungen zuerst ohne aktuelle Stufe, dann Stufen, dann aktuelle Stufe setzen (zyklischer Fremdschlüssel).
        exercises.forEach { e ->
            db.put(
                "exercise", "id" to e.id, "builtin_key" to e.builtinKey, "name" to "${RES}exercise_${e.builtinKey}",
                "movement" to e.movement, "current_stage_id" to null, "active" to true, "gtg_capable" to e.gtgCapable,
                "gtg_enabled" to e.gtgEnabled, "density_capable" to e.densityCapable, "set_size_override" to null,
                "set_size_override_at" to null, "sort_order" to e.sortOrder, "is_builtin" to true, *ts,
            )
        }
        exercises.forEach { e ->
            e.stages.forEachIndexed { idx, s ->
                db.put(
                    "exercise_stage", "id" to s.id, "exercise_id" to e.id, "order_index" to idx,
                    "name" to "$RES${s.resBase}_name", "short_description" to "$RES${s.resBase}_desc",
                    "technique_notes" to "$RES${s.resBase}_tech", "unilateral" to s.unilateral,
                    "builtin_key" to s.builtinKey, "active" to true, *ts,
                )
            }
        }
        exercises.forEach { e ->
            db.execSQL("UPDATE exercise SET current_stage_id = ? WHERE id = ?", arrayOf<Any?>(e.currentStageId, e.id))
        }

        db.put("week_template", "id" to TEMPLATE_ID, "valid_from" to today.toString(), *ts)
        weekPlan.forEach { d ->
            db.put(
                "week_template_day", "template_id" to TEMPLATE_ID, "day_of_week" to d[0], "day_type" to d[1],
                "shock_exercise_id" to d[2], "density_mode" to d[3], "density_exercise_id" to d[4], "density_alt_exercise_id" to d[5],
            )
        }

        db.put(
            "fixed_appointment", "id" to BOXING_ID, "name" to "${RES}appointment_boxing", "active" to true,
            "days_mask" to BOXING_DAYS_MASK, "start_min" to 19 * 60, "end_min" to 20 * 60 + 30,
            "buffer_before_min" to 120, "buffer_after_min" to 0, "sort_order" to 10, *ts,
        )

        activities.forEach { a ->
            db.put(
                "activity_template", "id" to a.id, "builtin_key" to a.key, "name" to "${RES}activity_${a.key}",
                "icon_key" to a.icon, "color_argb" to a.color, "load_legs" to a.legs, "load_push" to a.push,
                "load_pull_shoulders" to a.pullShoulders, "load_core" to a.core, "load_endurance" to a.endurance,
                "typical_duration_min" to 45, "default_intensity" to "MEDIUM", "buffer_before_min" to 60,
                "buffer_after_min" to 0, "lowering_steps" to a.lowering, "active" to true, "sort_order" to a.sortOrder, *ts,
            )
        }

        reminderWindows.forEachIndexed { i, (start, end) ->
            db.put(
                "reminder_window", "id" to "rw-${i + 1}", "day_scope" to "ALL", "start_min" to start, "end_min" to end,
                "label" to null, "sort_order" to (i + 1) * 10, *ts,
            )
        }
        db.put(
            "quiet_period", "id" to "qp-night", "kind" to "NIGHT", "days_mask" to ALL_DAYS_MASK,
            "start_min" to 22 * 60, "end_min" to 7 * 60, "label" to null, *ts,
        )
    }
}
