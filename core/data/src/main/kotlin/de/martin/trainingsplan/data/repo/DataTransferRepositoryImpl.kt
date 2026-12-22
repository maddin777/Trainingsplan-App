package de.martin.trainingsplan.data.repo

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.seed.SeedData
import de.martin.trainingsplan.domain.repo.DataTransferRepository
import de.martin.trainingsplan.domain.settings.ExportScope
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.transfer.CsvCodec
import de.martin.trainingsplan.domain.transfer.ImportException
import de.martin.trainingsplan.domain.transfer.ImportKind
import de.martin.trainingsplan.domain.transfer.ImportPreview
import de.martin.trainingsplan.domain.transfer.ImportEnums
import de.martin.trainingsplan.domain.transfer.ImportReport
import de.martin.trainingsplan.domain.transfer.JsonMigrator
import de.martin.trainingsplan.domain.transfer.TransferFormat
import de.martin.trainingsplan.domain.usecase.Ids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF4510/–/PF4550/ /PF6360/ Export, Import und „Alle Daten löschen". Arbeitet generisch über die Tabellen des
 * Schemas (Spaltennamen → camelCase), damit alle Tabellen aus Kap. 4.2 (außer `timer_state`, `reminder_log`)
 * vollständig und ohne Einzel-Mapper exportiert werden. Schreibvorgänge laufen in **einer** Transaktion mit
 * zurückgestellten Fremdschlüsseln und `PRAGMA foreign_key_check` vor dem Commit; bei Fehlern bleibt der Bestand
 * unverändert. Erfüllt /LF482/, /LF484/, /LF490/, /LF540/, /LD160/, /LQ130/.
 */
@Singleton
class DataTransferRepositoryImpl @Inject constructor(
    private val db: TrainingDatabase,
    private val clock: AppClock,
    @ApplicationContext private val context: Context,
) : DataTransferRepository {

    private val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase
    private val json = Json { prettyPrint = true }

    // ============================================================================ Export JSON

    override suspend fun exportJson(scope: ExportScope, from: LocalDate?, to: LocalDate?): String = withContext(Dispatchers.IO) {
        buildExport(scope, from, to).let { json.encodeToString(JsonObject.serializer(), it) }
    }

    private fun buildExport(scope: ExportScope, from: LocalDate?, to: LocalDate?): JsonObject {
        val range = if (scope == ExportScope.RANGE && from != null && to != null) from to to else null
        val tables = when (scope) {
            ExportScope.FULL -> EXPORT_TABLES
            ExportScope.RANGE, ExportScope.LOGS_ONLY -> EXPORT_TABLES.filter { it in LOG_TABLES || it in MASTER_TABLES }
        }
        val tableJson = tables.associateWith { t ->
            val filter = if (range != null && t in LOG_TABLES) rangeFilter(t) else null
            val args: Array<Any?> = if (filter != null) Array(filter.second) { i -> if (i % 2 == 0) range!!.first.toString() else range!!.second.toString() } else emptyArray()
            dump(t, filter?.first, args)
        }
        return JsonObject(
            mapOf(
                "format" to JsonPrimitive(TransferFormat.JSON_FORMAT),
                "formatVersion" to JsonPrimitive(TransferFormat.JSON_FORMAT_VERSION),
                "schemaVersion" to JsonPrimitive(TrainingDatabase.VERSION),
                "appVersion" to JsonPrimitive(appVersion()),
                "exportedAt" to JsonPrimitive(clock.now().toString()),
                "zoneId" to JsonPrimitive(clock.zone().id),
                "scope" to JsonPrimitive(scope.name),
                "range" to (range?.let { JsonObject(mapOf("from" to JsonPrimitive(it.first.toString()), "to" to JsonPrimitive(it.second.toString()))) } ?: JsonNull),
                "settings" to settingsJson(),
                "tables" to JsonObject(tableJson),
            ),
        )
    }

    /** Alle Einstellungen inkl. ausgeschriebener Defaults (/PF4510/). */
    private fun settingsJson(): JsonObject {
        val raw = query("SELECT `key`, value FROM app_setting").use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }
        return JsonObject(
            SettingsCatalog.all.associate { k ->
                val stored = raw[k.key]?.takeIf { k.decodeOrNull(it) != null }
                k.key to Json.parseToJsonElement(stored ?: k.encodeAny(k.default))
            },
        )
    }

    private fun dump(table: String, where: String?, args: Array<Any?>): JsonArray {
        val q = "SELECT * FROM $table" + (where?.let { " WHERE $it" } ?: "")
        return query(q, args).use { c ->
            val rows = mutableListOf<JsonElement>()
            while (c.moveToNext()) {
                rows += JsonObject(
                    (0 until c.columnCount).associate { i ->
                        TransferFormat.camel(c.getColumnName(i)) to when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> JsonNull
                            Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
                            Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
                            else -> JsonPrimitive(c.getString(i))
                        }
                    },
                )
            }
            JsonArray(rows)
        }
    }

    // ============================================================================ Export CSV

    override suspend fun exportCsv(): String = withContext(Dispatchers.IO) { CsvCodec.document(csvRows()) }

    @SuppressLint("DiscouragedApi")
    private fun text(raw: String?): String? {
        if (raw == null) return null
        if (!raw.startsWith(SeedData.RES)) return raw
        val name = raw.removePrefix(SeedData.RES)
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        return if (id != 0) context.getString(id) else name
    }

    private fun localTime(epoch: Long?, zone: String?): Pair<String?, String?> {
        if (epoch == null) return null to zone
        val z = runCatching { ZoneId.of(zone ?: clock.zone().id) }.getOrDefault(clock.zone())
        return TIME.format(Instant.ofEpochMilli(epoch).atZone(z)) to z.id
    }

    private fun csvRows(): List<Map<String, String?>> {
        val rows = mutableListOf<Map<String, String?>>()
        val zone = clock.zone().id
        fun Cursor.s(col: String): String? = getColumnIndex(col).takeIf { it >= 0 && !isNull(it) }?.let { getString(it) }
        fun Cursor.l(col: String): Long? = getColumnIndex(col).takeIf { it >= 0 && !isNull(it) }?.let { getLong(it) }

        query("SELECT * FROM training_day ORDER BY date").use { c ->
            while (c.moveToNext()) rows += mapOf(
                "typ" to "TAG", "datum" to c.s("date"), "zeitzone" to zone, "tagestyp" to (c.s("effective_type") ?: "PAUSE"),
                "deload" to c.s("is_deload"), "status" to c.s("completion")?.toDoubleOrNull()?.let { CsvCodec.formatDecimal(it * 100) + " %" },
                "notiz" to c.s("note"),
            )
        }
        query(
            "SELECT m.*, e.name AS ex_name, e.movement AS mv, s.name AS st_name FROM max_test m " +
                "JOIN exercise e ON e.id = m.exercise_id LEFT JOIN exercise_stage s ON s.id = m.stage_id ORDER BY m.performed_at",
        ).use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("performed_at"), c.s("zone_id"))
                rows += mapOf(
                    "typ" to "MAX_TEST", "id" to c.s("id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z, "uebung" to text(c.s("ex_name")),
                    "stufe" to text(c.s("st_name")), "bewegung" to c.s("mv"), "wdh_ist" to c.s("clean_reps"), "satzgroesse" to c.s("computed_set_size"),
                    "status" to c.s("reason"),
                )
            }
        }
        query(
            "SELECT g.*, e.name AS ex_name, e.movement AS mv, s.name AS st_name FROM gtg_set g JOIN exercise e ON e.id = g.exercise_id " +
                "LEFT JOIN exercise_stage s ON s.id = g.stage_id ORDER BY g.performed_at",
        ).use { c ->
            val counter = mutableMapOf<String, Int>()
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("performed_at"), c.s("zone_id"))
                val n = counter.merge("${c.s("date")}|${c.s("exercise_id")}", 1, Int::plus)
                rows += mapOf(
                    "typ" to "SATZ_VERTEILT", "id" to c.s("id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z, "uebung" to text(c.s("ex_name")),
                    "stufe" to text(c.s("st_name")), "bewegung" to c.s("mv"), "satz_nr" to n.toString(), "wdh_geplant" to c.s("planned_reps"),
                    "wdh_ist" to c.s("actual_reps"), "satzgroesse" to c.s("planned_reps"), "reserve" to c.s("rir"),
                )
            }
        }
        query(
            "SELECT r.id, r.rung, r.reps_target, r.reps_done, r.completed_at, l.ladder_index, m.movement, ls.id AS sid, ls.date, ls.zone_id, " +
                "e.name AS ex_name, s.name AS st_name FROM ladder_rung r JOIN ladder l ON l.id = r.ladder_id JOIN ladder_movement m ON m.id = l.movement_id " +
                "JOIN ladder_session ls ON ls.id = m.session_id JOIN exercise e ON e.id = m.exercise_id LEFT JOIN exercise_stage s ON s.id = m.stage_id " +
                "ORDER BY r.completed_at",
        ).use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("completed_at"), c.s("zone_id"))
                rows += mapOf(
                    "typ" to "LEITER_SPROSSE", "id" to c.s("id"), "eltern_id" to c.s("sid"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "uebung" to text(c.s("ex_name")), "stufe" to text(c.s("st_name")), "bewegung" to c.s("movement"), "leiter_nr" to c.s("ladder_index"),
                    "sprosse" to c.s("rung"), "wdh_geplant" to c.s("reps_target"), "wdh_ist" to c.s("reps_done"),
                )
            }
        }
        query(
            "SELECT x.*, m.movement, ls.id AS sid, ls.date FROM ladder_reduction x JOIN ladder_movement m ON m.id = x.movement_id " +
                "JOIN ladder_session ls ON ls.id = m.session_id ORDER BY x.created_at",
        ).use { c ->
            while (c.moveToNext()) rows += mapOf(
                "typ" to "LEITER_REDUKTION", "id" to c.s("id"), "eltern_id" to c.s("sid"), "datum" to c.s("date"), "zeitzone" to zone,
                "bewegung" to c.s("movement"), "leiter_nr" to c.s("ladder_index"), "sprosse" to c.s("at_rung"), "wdh_geplant" to c.s("old_top"),
                "wdh_ist" to c.s("new_top"),
            )
        }
        query(
            "SELECT b.*, e.name AS ex_name, e.movement AS mv, s.name AS st_name FROM density_block b JOIN exercise e ON e.id = b.exercise_id " +
                "LEFT JOIN exercise_stage s ON s.id = b.stage_id ORDER BY b.created_at",
        ).use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("started_at"), c.s("zone_id"))
                rows += mapOf(
                    "typ" to "DICHTEBLOCK", "id" to c.s("id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z, "uebung" to text(c.s("ex_name")),
                    "stufe" to text(c.s("st_name")), "bewegung" to c.s("mv"), "wdh_ist" to c.s("valid_sets"), "dauer_s" to (c.s("duration_actual_s") ?: c.s("duration_planned_s")),
                    "satzgroesse" to c.s("set_size"), "reserve" to c.s("rir"), "status" to c.s("status"),
                )
            }
        }
        query("SELECT x.*, b.date, b.zone_id FROM density_set x JOIN density_block b ON b.id = x.block_id ORDER BY x.at").use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("at"), c.s("zone_id"))
                rows += mapOf(
                    "typ" to "DICHTEBLOCK_SATZ", "id" to c.s("id"), "eltern_id" to c.s("block_id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "satz_nr" to c.s("idx"), "zaehlt" to c.s("counts"), "dauer_s" to c.l("elapsed_ms")?.let { (it / 1000).toString() },
                )
            }
        }
        query(
            "SELECT x.*, s.date, s.zone_id, s.reps_target, e.name AS ex_name FROM shock_set x JOIN shock_session s ON s.id = x.session_id " +
                "JOIN exercise e ON e.id = s.exercise_id ORDER BY x.completed_at",
        ).use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("completed_at"), c.s("zone_id"))
                rows += mapOf(
                    "typ" to "SCHOCK_SATZ", "id" to c.s("id"), "eltern_id" to c.s("session_id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "uebung" to text(c.s("ex_name")), "bewegung" to "PLYO", "satz_nr" to c.s("idx"), "wdh_geplant" to c.s("reps_target"),
                    "wdh_ist" to c.s("reps"), "dauer_s" to c.s("rest_actual_s"), "status" to c.s("ended_by"),
                )
            }
        }
        query("SELECT x.*, s.date FROM bss_set x JOIN bss_session s ON s.id = x.session_id ORDER BY x.completed_at").use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("completed_at"), zone)
                rows += mapOf(
                    "typ" to "BSS_SATZ", "id" to c.s("id"), "eltern_id" to c.s("session_id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "uebung" to text("res:exercise_bss"), "bewegung" to "LEGS", "satz_nr" to c.s("idx"), "seite" to c.s("side"), "wdh_ist" to c.s("reps"),
                )
            }
        }
        query("SELECT x.*, e.name AS ex_name, e.movement AS ex_movement FROM set_log x JOIN exercise e ON e.id = x.exercise_id ORDER BY x.completed_at").use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("completed_at"), zone)
                rows += mapOf(
                    "typ" to "SATZBLOCK_SATZ", "id" to c.s("id"), "eltern_id" to c.s("item_key"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "uebung" to text(c.s("ex_name")), "bewegung" to c.s("ex_movement"), "satz_nr" to c.s("idx"), "wdh_ist" to c.s("reps"),
                )
            }
        }
        query("SELECT * FROM self_assessment ORDER BY recorded_at").use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("recorded_at"), zone)
                val joints = listOfNotNull(c.s("elbows")?.let { "Ellbogen $it" }, c.s("chest")?.let { "Brust $it" }, c.s("shoulders")?.let { "Schultern $it" })
                rows += mapOf(
                    "typ" to "SELBSTEINSCHAETZUNG", "id" to c.s("id"), "eltern_id" to c.s("ref_id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "reserve" to c.s("rir"), "status" to c.s("context"), "notiz" to (joints + listOfNotNull(c.s("note"))).joinToString(" · ").ifEmpty { null },
                )
            }
        }
        query("SELECT a.*, t.name AS t_name FROM activity_entry a JOIN activity_template t ON t.id = a.template_id ORDER BY a.date, a.start_at").use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("start_at"), c.s("zone_id"))
                rows += mapOf(
                    "typ" to "FREMDEINHEIT", "id" to c.s("id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z,
                    "dauer_s" to c.l("duration_min")?.let { (it * 60).toString() }, "aktivitaet" to text(c.s("t_name")), "intensitaet" to c.s("intensity"),
                    "anstrengung" to c.s("effort"), "strecke_km" to c.l("distance_m")?.let { CsvCodec.formatDecimal(it / 1000.0) },
                    "status" to c.s("status"), "notiz" to c.s("note"),
                )
            }
        }
        query(
            "SELECT p.*, e.name AS ex_name, s.name AS st_name FROM progression_change p JOIN exercise e ON e.id = p.exercise_id " +
                "LEFT JOIN exercise_stage s ON s.id = p.new_stage_id ORDER BY p.changed_at",
        ).use { c ->
            while (c.moveToNext()) {
                val (t, z) = localTime(c.l("changed_at"), zone)
                rows += mapOf(
                    "typ" to "STUFENWECHSEL", "id" to c.s("id"), "datum" to c.s("date"), "uhrzeit" to t, "zeitzone" to z, "uebung" to text(c.s("ex_name")),
                    "stufe" to text(c.s("st_name")), "status" to c.s("reason"), "notiz" to c.s("note"),
                )
            }
        }
        query("SELECT * FROM day_adjustment ORDER BY date, created_at").use { c ->
            while (c.moveToNext()) {
                val state = when {
                    c.l("undone") == 1L -> "UNDONE"
                    c.l("superseded") == 1L -> "SUPERSEDED"
                    else -> c.s("mode")
                }
                rows += mapOf(
                    "typ" to "TAGESANPASSUNG", "id" to c.s("id"), "eltern_id" to c.s("trigger_ref"), "datum" to c.s("date"), "zeitzone" to zone,
                    "tagestyp" to c.s("new_type"), "status" to "${c.s("cause")}/$state", "notiz" to "${c.s("original_type")} → ${c.s("new_type")}",
                )
            }
        }
        query("SELECT * FROM pause ORDER BY start_date").use { c ->
            while (c.moveToNext()) rows += mapOf(
                "typ" to "PAUSE", "id" to c.s("id"), "datum" to c.s("start_date"), "zeitzone" to zone, "status" to "${c.s("kind")}/${c.s("reason_category")}",
                "satzgroesse" to c.s("volume_factor_pct"),
                "notiz" to listOfNotNull(c.s("end_date")?.let { "bis $it" }, c.s("reason")).joinToString(" · ").ifEmpty { null },
            )
        }
        return rows
    }

    // ============================================================================ Import

    override suspend fun preview(content: String): ImportPreview = withContext(Dispatchers.IO) {
        checkSize(content)
        if (looksLikeJson(content)) {
            val root = parseExport(content)
            val tables = validateTables(root)
            val dates = tables.values.flatten().mapNotNull { (it["date"] as? JsonPrimitive)?.contentOrNull?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() } }
            ImportPreview(
                kind = if (scopeOf(root) == ExportScope.FULL) ImportKind.JSON_FULL else ImportKind.JSON_MERGE,
                counts = tables.mapValues { it.value.size }.filterValues { it > 0 },
                from = dates.minOrNull(),
                to = dates.maxOrNull(),
                exportedAt = (root["exportedAt"] as? JsonPrimitive)?.contentOrNull,
            )
        } else {
            val records = CsvCodec.readRecords(content)
            val dates = records.mapNotNull { r -> r["datum"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
            ImportPreview(ImportKind.CSV, records.groupingBy { it["typ"].orEmpty() }.eachCount(), dates.minOrNull(), dates.maxOrNull())
        }
    }

    override suspend fun import(content: String): ImportReport = withContext(Dispatchers.IO) {
        checkSize(content)
        if (activeTimer()) throw ImportException(ImportException.Code.TIMER_RUNNING)
        val report = if (looksLikeJson(content)) {
            val root = parseExport(content)
            val tables = validateTables(root)
            backupBeforeImport()
            if (scopeOf(root) == ExportScope.FULL) importFull(root, tables) else importMerge(tables)
        } else {
            val records = CsvCodec.readRecords(content)
            backupBeforeImport()
            CsvImporter(sql, clock, ::text).import(records, db)
        }
        report
    }

    private fun checkSize(content: String) {
        if (content.length > TransferFormat.MAX_IMPORT_BYTES) throw ImportException(ImportException.Code.TOO_LARGE)
    }

    private fun looksLikeJson(content: String) = content.trimStart('﻿', ' ', '\n', '\r', '\t').startsWith("{")

    private fun parseExport(content: String): JsonObject {
        val root = runCatching { Json.parseToJsonElement(content.trimStart('﻿')).jsonObject }
            .getOrElse { throw ImportException(ImportException.Code.NOT_AN_EXPORT) }
        if ((root["format"] as? JsonPrimitive)?.contentOrNull != TransferFormat.JSON_FORMAT) throw ImportException(ImportException.Code.NOT_AN_EXPORT)
        // /PF4520/ (3) neuere Version → Abbruch; ältere → In-Memory-Migration über die JsonMigrator-Kette (v1→v2→…).
        return JsonMigrator().migrate(root)
    }

    private fun scopeOf(root: JsonObject): ExportScope =
        (root["scope"] as? JsonPrimitive)?.contentOrNull?.let { s -> ExportScope.entries.firstOrNull { it.name == s } } ?: ExportScope.FULL

    private data class Column(val name: String, val type: String, val notNull: Boolean, val hasDefault: Boolean)

    private fun columns(table: String): Map<String, Column> = query("PRAGMA table_info(`$table`)").use { c ->
        buildMap {
            while (c.moveToNext()) {
                val name = c.getString(c.getColumnIndexOrThrow("name"))
                put(
                    name,
                    Column(
                        name, c.getString(c.getColumnIndexOrThrow("type")).uppercase(), c.getInt(c.getColumnIndexOrThrow("notnull")) == 1,
                        !c.isNull(c.getColumnIndexOrThrow("dflt_value")),
                    ),
                )
            }
        }
    }

    /** /PF4520/ (4) Validierung aller Zeilen: bekannte Tabelle, bekannte Spalten, Pflichtfelder, Typen. */
    private fun validateTables(root: JsonObject): Map<String, List<JsonObject>> {
        val tables = root["tables"] as? JsonObject ?: throw ImportException(ImportException.Code.NOT_AN_EXPORT)
        return tables.entries.associate { (name, value) ->
            if (name !in EXPORT_TABLES) throw ImportException(ImportException.Code.INVALID_ROW, "Tabelle $name unbekannt")
            val cols = columns(name)
            val rows = (value as? JsonArray ?: throw ImportException(ImportException.Code.INVALID_ROW, "Tabelle $name")).mapIndexed { i, el ->
                val row = el as? JsonObject ?: throw ImportException(ImportException.Code.INVALID_ROW, "Tabelle $name, Zeile ${i + 1}")
                row.forEach { (field, v) ->
                    val col = cols[TransferFormat.snake(field)]
                        ?: throw ImportException(ImportException.Code.INVALID_ROW, "Tabelle $name, Zeile ${i + 1}, Feld $field unbekannt")
                    if (!typeOk(col, v)) throw ImportException(ImportException.Code.INVALID_ROW, "Tabelle $name, Zeile ${i + 1}, Feld $field")
                    // Aufzählungswerte (/PF4520/ (4)): unbekannte Werte → Abbruch statt Fallback im Betrieb
                    val text = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ImportEnums.check(name, col.name, text, i + 1)?.let { throw ImportException(ImportException.Code.INVALID_ROW, it) }
                }
                cols.values.filter { it.notNull && !it.hasDefault }.forEach { col ->
                    val v = row[TransferFormat.camel(col.name)]
                    if (v == null || v is JsonNull) {
                        throw ImportException(ImportException.Code.INVALID_ROW, "Tabelle $name, Zeile ${i + 1}, Feld ${TransferFormat.camel(col.name)} fehlt")
                    }
                }
                row
            }
            name to rows
        }
    }

    private fun typeOk(col: Column, v: JsonElement): Boolean {
        if (v is JsonNull) return !col.notNull
        val p = v as? JsonPrimitive ?: return false
        return when {
            col.type.startsWith("INT") -> p.longOrNull != null || p.booleanOrNull != null
            col.type == "REAL" -> p.doubleOrNull != null
            else -> p.isString
        }
    }

    private fun values(row: JsonObject): ContentValues = ContentValues().apply {
        row.forEach { (field, v) ->
            val col = TransferFormat.snake(field)
            when {
                v is JsonNull -> putNull(col)
                v is JsonPrimitive && v.isString -> put(col, v.content)
                v is JsonPrimitive && v.booleanOrNull != null -> put(col, if (v.booleanOrNull == true) 1 else 0)
                v is JsonPrimitive && v.longOrNull != null -> put(col, v.longOrNull)
                v is JsonPrimitive && v.doubleOrNull != null -> put(col, v.doubleOrNull)
            }
        }
    }

    /** /PF4530/ scope = FULL → Ersetzen (Nutzertabellen leeren, alles aus der Datei, Einstellungen vollständig). */
    private fun importFull(root: JsonObject, tables: Map<String, List<JsonObject>>): ImportReport {
        val inserted = mutableMapOf<String, Int>()
        db.tx {
            val s = sql
            s.execSQL("PRAGMA defer_foreign_keys = ON")
            DELETE_ORDER.forEach { s.execSQL("DELETE FROM $it") }
            s.execSQL("DELETE FROM app_setting")
            EXPORT_TABLES.forEach { t ->
                val rows = tables[t].orEmpty()
                rows.forEach { r -> s.insert(t, SQLiteDatabase.CONFLICT_ABORT, values(r)) }
                if (rows.isNotEmpty()) inserted[t] = rows.size
            }
            val settings = root["settings"] as? JsonObject
            val now = clock.now().toEpochMilli()
            settings?.forEach { (k, v) ->
                val key = SettingsCatalog.find(k) ?: return@forEach
                val raw = v.toString()
                if (key.decodeOrNull(raw) != null) {
                    s.insert("app_setting", SQLiteDatabase.CONFLICT_REPLACE, ContentValues().apply {
                        put("key", k)
                        put("value", raw)
                        put("updated_at", now)
                    })
                }
            }
            val violations = fkViolations(s)
            if (violations.isNotEmpty()) {
                throw ImportException(ImportException.Code.CONSTRAINT, violations.take(3).joinToString { "${it.first} (Zeile ${it.second})" })
            }
        }
        return ImportReport(ImportKind.JSON_FULL, inserted)
    }

    /** /PF4530/ RANGE/LOGS_ONLY → Zusammenführen: vorhandene id gewinnt; Zeilen ohne Stammdaten werden verworfen. */
    private fun importMerge(tables: Map<String, List<JsonObject>>): ImportReport {
        val inserted = mutableMapOf<String, Int>()
        val skipped = mutableMapOf<String, Int>()
        val rejected = mutableMapOf<String, Int>()
        db.tx {
            val s = sql
            s.execSQL("PRAGMA defer_foreign_keys = ON")
            EXPORT_TABLES.forEach { t ->
                tables[t].orEmpty().forEach { r ->
                    val id = s.insert(t, SQLiteDatabase.CONFLICT_IGNORE, values(r))
                    if (id == -1L) skipped.merge(t, 1, Int::plus) else inserted.merge(t, 1, Int::plus)
                }
            }
            // Zeilen mit fehlenden Verweisen verwerfen (Kaskade über mehrere Durchläufe)
            repeat(6) {
                val v = fkViolations(s)
                if (v.isEmpty()) return@tx
                v.forEach { (table, rowid) ->
                    s.execSQL("DELETE FROM $table WHERE rowid = ?", arrayOf<Any?>(rowid))
                    rejected.merge(table, 1, Int::plus)
                    inserted.merge(table, -1, Int::plus)
                }
            }
            if (fkViolations(s).isNotEmpty()) throw ImportException(ImportException.Code.CONSTRAINT)
        }
        return ImportReport(ImportKind.JSON_MERGE, inserted.filterValues { it > 0 }, skipped, rejected)
    }

    private fun fkViolations(s: SupportSQLiteDatabase): List<Pair<String, Long>> = s.query("PRAGMA foreign_key_check").use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
    }

    private fun activeTimer(): Boolean = query("SELECT COUNT(*) FROM timer_state WHERE state IN ('RUNNING', 'PAUSED')").use { c ->
        c.moveToFirst() && c.getInt(0) > 0
    }

    /** /PF4520/ (6) Sicherung des aktuellen Bestands als `pre-import-<zeit>.json` (app-intern, letzte 3 behalten). */
    private fun backupBeforeImport() {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val stamp = STAMP.format(clock.now().atZone(clock.zone()))
        File(dir, "pre-import-$stamp.json").writeText(json.encodeToString(JsonObject.serializer(), buildExport(ExportScope.FULL, null, null)))
        dir.listFiles { f -> f.name.startsWith("pre-import-") }?.sortedByDescending { it.name }?.drop(3)?.forEach { it.delete() }
    }

    // ============================================================================ Löschen / Pflege

    override suspend fun deleteAll() = withContext(Dispatchers.IO) {
        db.tx {
            val s = sql
            s.execSQL("PRAGMA defer_foreign_keys = ON")
            (DELETE_ORDER + listOf("app_setting", "timer_state", "reminder_log")).forEach { s.execSQL("DELETE FROM $it") }
            SeedData.insertAll(s, clock.today(), clock.now().toEpochMilli())
        }
        File(context.filesDir, "backups").listFiles()?.forEach { it.delete() }
        Unit
    }

    override suspend fun cleanupReminderLog(before: Instant): Int = db.reminderLogDao().deleteBefore(before.toEpochMilli())

    private fun query(q: String, args: Array<Any?> = emptyArray()): Cursor = sql.query(SimpleSQLiteQuery(q, args))

    private fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"

    companion object {
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** Exportierte Tabellen (/PF4510/: alle aus 4.2 außer `timer_state`, `reminder_log`; Einstellungen separat). */
        val EXPORT_TABLES = listOf(
            "user_profile", "week_template", "week_template_day", "fixed_appointment", "appointment_exception",
            "exercise", "exercise_stage", "max_test_request", "max_test", "progression_change",
            "training_day", "day_item_status", "gtg_set",
            "ladder_session", "ladder_movement", "ladder", "ladder_rung", "ladder_reduction",
            "density_block", "density_set", "shock_session", "shock_set", "bss_session", "bss_set", "set_log",
            "self_assessment", "week_review", "warning_event", "reminder_window", "quiet_period",
            "activity_template", "activity_entry", "pause", "day_adjustment", "week_override",
        )

        /**
         * Löschreihenfolge: Kinder vor Eltern. RESTRICT-Fremdschlüssel greifen sofort (auch mit defer_foreign_keys),
         * daher Wochenplan-Tage (Verweis auf Übungen) zuerst.
         */
        val DELETE_ORDER: List<String> by lazy {
            val first = listOf("week_template_day", "week_template")
            first + EXPORT_TABLES.reversed().filter { it !in first }
        }

        /** Stammdaten, die bei RANGE/LOGS_ONLY für die Verweise mitgeliefert werden (/PF4530/). */
        val MASTER_TABLES = setOf("exercise", "exercise_stage", "activity_template", "fixed_appointment")

        val LOG_TABLES = setOf(
            "appointment_exception", "max_test_request", "max_test", "progression_change", "training_day", "day_item_status", "gtg_set",
            "ladder_session", "ladder_movement", "ladder", "ladder_rung", "ladder_reduction", "density_block", "density_set",
            "shock_session", "shock_set", "bss_session", "bss_set", "set_log", "self_assessment", "week_review", "warning_event",
            "activity_entry", "pause", "day_adjustment", "week_override",
        )

        /** WHERE-Klausel je Protokolltabelle für RANGE (Platzhalter abwechselnd from/to) und Anzahl Platzhalter. */
        fun rangeFilter(table: String): Pair<String, Int>? = when (table) {
            "training_day", "day_item_status", "gtg_set", "max_test", "progression_change", "ladder_session", "density_block",
            "shock_session", "bss_session", "set_log", "self_assessment", "warning_event", "activity_entry", "day_adjustment", "appointment_exception" ->
                "date BETWEEN ? AND ?" to 2
            "max_test_request" -> "created_date BETWEEN ? AND ?" to 2
            "week_review", "week_override" -> "week_start BETWEEN ? AND ?" to 2
            "pause" -> "start_date >= ? AND start_date <= ?" to 2
            "ladder_movement" -> "session_id IN (SELECT id FROM ladder_session WHERE date BETWEEN ? AND ?)" to 2
            "ladder", "ladder_reduction" ->
                "movement_id IN (SELECT m.id FROM ladder_movement m JOIN ladder_session s ON s.id = m.session_id WHERE s.date BETWEEN ? AND ?)" to 2
            "ladder_rung" -> "ladder_id IN (SELECT l.id FROM ladder l JOIN ladder_movement m ON m.id = l.movement_id " +
                "JOIN ladder_session s ON s.id = m.session_id WHERE s.date BETWEEN ? AND ?)" to 2
            "density_set" -> "block_id IN (SELECT id FROM density_block WHERE date BETWEEN ? AND ?)" to 2
            "shock_set" -> "session_id IN (SELECT id FROM shock_session WHERE date BETWEEN ? AND ?)" to 2
            "bss_set" -> "session_id IN (SELECT id FROM bss_session WHERE date BETWEEN ? AND ?)" to 2
            else -> null
        }
    }
}

/** Transaktion über Room (Invalidierung der Flows beim Commit); Ausnahme → Rollback. */
@Suppress("DEPRECATION")
internal inline fun TrainingDatabase.tx(block: () -> Unit) {
    beginTransaction()
    try {
        block()
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}

/**
 * /PF4550/ CSV-Import (Zusammenführen) für alle Protokolltypen: SATZ_VERTEILT, MAX_TEST, FREMDEINHEIT, DICHTEBLOCK
 * und DICHTEBLOCK_SATZ (Elternblock muss existieren bzw. vorher in der Datei stehen), LEITER_SPROSSE, SCHOCK_SATZ,
 * BSS_SATZ (Elternsitzung über `eltern_id`, sonst erste Sitzung des Datums; fehlt sie, wird sie als abgeschlossen
 * angelegt), SELBSTEINSCHAETZUNG (nur Reserve/Notiz) und TAG (nur Notiz). Übung/Stufe/Aktivität über Namen oder id;
 * nicht auflösbar → verworfen. Zeilen mit vorhandener id → übersprungen; ohne id → Dublettenprüfung über den
 * natürlichen Schlüssel (Typ, Datum/Uhrzeit, Übung, Satz-Nr./Sprosse). LEITER_REDUKTION, STUFENWECHSEL,
 * TAGESANPASSUNG und PAUSE sind laut /PF4550/ keine Import-Typen und werden verworfen.
 */
internal class CsvImporter(
    private val s: SupportSQLiteDatabase,
    private val clock: AppClock,
    private val text: (String?) -> String?,
) {
    private val inserted = mutableMapOf<String, Int>()
    private val skipped = mutableMapOf<String, Int>()
    private val rejected = mutableMapOf<String, Int>()
    private val messages = mutableListOf<String>()
    private var bssId: String? = null

    private fun lookup(q: String): Map<String, String> = s.query(q).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(1), c.getString(0)) }
    }

    fun import(records: List<Map<String, String>>, db: TrainingDatabase): ImportReport {
        db.tx {
            s.execSQL("PRAGMA defer_foreign_keys = ON")
            val exercises = lookup("SELECT id, name FROM exercise").let { m -> m + m.mapKeys { text(it.key) ?: it.key } + m.values.associateWith { it } }
            val currentStage = s.query("SELECT id, current_stage_id FROM exercise").use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
            }
            val stages = s.query("SELECT id, exercise_id, name FROM exercise_stage").use { c ->
                buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), text(c.getString(2)))) }
            }
            val templates = lookup("SELECT id, name FROM activity_template").let { m -> m + m.mapKeys { text(it.key) ?: it.key } + m.values.associateWith { it } }
            bssId = firstId("SELECT id FROM exercise WHERE builtin_key = 'bss'")
            val now = clock.now().toEpochMilli()
            records.forEachIndexed { i, r ->
                val typ = r["typ"].orEmpty()
                runCatching { importRow(typ, r, exercises, currentStage, stages, templates, now) }.onFailure {
                    rejected.merge(typ, 1, Int::plus)
                    if (messages.size < 20) messages += "Zeile ${i + 3} ($typ): ${it.message}"
                }
            }
        }
        return ImportReport(ImportKind.CSV, inserted, skipped, rejected, messages)
    }

    private fun exists(table: String, id: String): Boolean = s.query("SELECT 1 FROM $table WHERE id = ?", arrayOf(id)).use { it.moveToFirst() }

    private fun instant(r: Map<String, String>): Pair<Long?, String> {
        val zone = r["zeitzone"]?.takeIf { it.isNotBlank() }?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: clock.zone()
        val date = LocalDate.parse(r["datum"]!!)
        val time = r["uhrzeit"]?.takeIf { it.isNotBlank() }?.let { java.time.LocalTime.parse(it) } ?: return null to zone.id
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli() to zone.id
    }

    private fun importRow(
        typ: String,
        r: Map<String, String>,
        exercises: Map<String, String>,
        currentStage: Map<String, String?>,
        stages: List<Triple<String, String, String?>>,
        templates: Map<String, String>,
        now: Long,
    ) {
        val date = r["datum"]?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it).toString() } ?: error("datum fehlt")
        val id = r["id"]?.takeIf { it.isNotBlank() }
        fun resolveExercise() = exercises[r["uebung"].orEmpty()] ?: error("Übung „${r["uebung"]}“ unbekannt")
        fun resolveStage(ex: String) = stages.firstOrNull { it.second == ex && (it.third == r["stufe"] || it.first == r["stufe"]) }?.first
            ?: currentStage[ex] ?: error("Stufe unbekannt")
        when (typ) {
            "SATZ_VERTEILT" -> {
                val ex = resolveExercise()
                val (at, zone) = instant(r)
                val time = at ?: error("uhrzeit fehlt")
                if (id != null && exists("gtg_set", id)) return skip(typ)
                val dup = s.query("SELECT 1 FROM gtg_set WHERE exercise_id = ? AND performed_at = ?", arrayOf(ex, time)).use { it.moveToFirst() }
                if (dup) return skip(typ)
                val reps = r["wdh_ist"]?.toIntOrNull() ?: error("wdh_ist")
                insert("gtg_set", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("date", date); put("performed_at", time); put("zone_id", zone)
                    put("exercise_id", ex); put("stage_id", resolveStage(ex)); put("planned_reps", r["wdh_geplant"]?.toIntOrNull() ?: reps)
                    put("actual_reps", reps); put("below_min_gap", 0); r["reserve"]?.toIntOrNull()?.let { put("rir", it) }
                    put("source", "IMPORT"); put("created_at", now); put("updated_at", now)
                })
            }
            "MAX_TEST" -> {
                val ex = resolveExercise()
                val (at, zone) = instant(r)
                if (id != null && exists("max_test", id)) return skip(typ)
                val reps = r["wdh_ist"]?.toIntOrNull()?.coerceIn(0, 500) ?: error("wdh_ist")
                val dup = s.query("SELECT 1 FROM max_test WHERE exercise_id = ? AND date = ? AND clean_reps = ?", arrayOf(ex, date, reps)).use { it.moveToFirst() }
                if (id == null && dup) return skip(typ)
                insert("max_test", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("exercise_id", ex); put("stage_id", resolveStage(ex)); put("date", date)
                    put("performed_at", at ?: LocalDate.parse(date).atStartOfDay(clock.zone()).toInstant().toEpochMilli()); put("zone_id", zone)
                    put("clean_reps", reps); put("percent_used", 50); put("rounding_used", "FLOOR")
                    put("computed_set_size", r["satzgroesse"]?.toIntOrNull() ?: maxOf(1, reps / 2)); put("reason", "MANUAL")
                    put("input_mode", "NUMBER"); putNull("request_id"); put("created_at", now); put("updated_at", now)
                })
            }
            "FREMDEINHEIT" -> {
                val t = templates[r["aktivitaet"].orEmpty()] ?: error("Aktivität „${r["aktivitaet"]}“ unbekannt")
                val (at, zone) = instant(r)
                if (id != null && exists("activity_entry", id)) return skip(typ)
                val dup = s.query(
                    "SELECT 1 FROM activity_entry WHERE template_id = ? AND date = ? AND IFNULL(start_at, -1) = ?", arrayOf(t, date, at ?: -1L),
                ).use { it.moveToFirst() }
                if (id == null && dup) return skip(typ)
                val intensity = r["intensitaet"]?.takeIf { it in setOf("LIGHT", "MEDIUM", "HARD") } ?: "MEDIUM"
                val status = r["status"]?.takeIf { it in setOf("PLANNED", "RUNNING", "DONE", "NOT_HAPPENED") } ?: "DONE"
                insert("activity_entry", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("template_id", t); put("date", date)
                    if (at != null) put("start_at", at) else putNull("start_at")
                    put("zone_id", zone); r["dauer_s"]?.toIntOrNull()?.let { put("duration_min", it / 60) }
                    put("intensity", intensity); r["anstrengung"]?.toIntOrNull()?.let { put("effort", it) }
                    CsvCodec.parseDecimal(r["strecke_km"])?.let { put("distance_m", (it * 1000).toInt()) }
                    r["notiz"]?.takeIf { it.isNotBlank() }?.let { put("note", it) }
                    put("status", status); put("source", "IMPORT"); put("followup_state", "NONE"); put("created_at", now); put("updated_at", now)
                })
            }
            "SELBSTEINSCHAETZUNG" -> {
                if (id != null && exists("self_assessment", id)) return skip(typ)
                val (at, _) = instant(r)
                insert("self_assessment", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("date", date); put("recorded_at", at ?: now)
                    put("context", r["status"]?.takeIf { it in setOf("REST_DAY", "WEEKLY_REVIEW", "DAILY", "AFTER_SESSION") } ?: "DAILY")
                    r["reserve"]?.toIntOrNull()?.let { put("rir", it.coerceIn(0, 5)) }
                    r["notiz"]?.takeIf { it.isNotBlank() }?.let { put("note", it) }
                    put("created_at", now); put("updated_at", now)
                })
            }
            "TAG" -> {
                val note = r["notiz"]?.takeIf { it.isNotBlank() } ?: return skip(typ)
                val existing = s.query("SELECT note FROM training_day WHERE date = ?", arrayOf(date)).use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else null }
                when {
                    existing == null -> rejected.merge(typ, 1, Int::plus).also { messages += "TAG $date: kein Trainingstag vorhanden" }
                    existing.isNotEmpty() -> skip(typ)
                    else -> {
                        s.execSQL("UPDATE training_day SET note = ?, updated_at = ? WHERE date = ?", arrayOf<Any?>(note.take(2000), now, date))
                        inserted.merge(typ, 1, Int::plus)
                    }
                }
            }
            "DICHTEBLOCK" -> {
                val ex = resolveExercise()
                val (at, zone) = instant(r)
                if (id != null && exists("density_block", id)) return skip(typ)
                if (id == null && at != null && has("SELECT 1 FROM density_block WHERE exercise_id = ? AND started_at = ?", ex, at)) return skip(typ)
                val dur = r["dauer_s"]?.toIntOrNull()?.takeIf { it > 0 } ?: error("dauer_s")
                insert("density_block", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("date", date); put("exercise_id", ex); put("stage_id", resolveStage(ex))
                    put("set_size", r["satzgroesse"]?.toIntOrNull()?.coerceIn(1, 30) ?: 5); put("per_side", if (ex == bssId) 1 else 0)
                    put("duration_planned_s", dur); put("duration_actual_s", dur)
                    if (at != null) { put("started_at", at); put("ended_at", at + dur * 1000L) } else { putNull("started_at"); putNull("ended_at") }
                    put("zone_id", zone); put("status", r["status"]?.takeIf { it in SESSION_STATUS } ?: "COMPLETED"); put("tempo_enabled", 0)
                    put("valid_sets", r["wdh_ist"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0); putNull("prev_block_id"); putNull("prev_valid_sets")
                    r["reserve"]?.toIntOrNull()?.let { put("rir", it.coerceIn(0, 5)) }
                    put("created_at", now); put("updated_at", now)
                })
            }
            "DICHTEBLOCK_SATZ" -> {
                val parent = r["eltern_id"]?.takeIf { it.isNotBlank() } ?: error("eltern_id fehlt")
                if (!exists("density_block", parent)) error("Dichteblock $parent fehlt")
                if (id != null && exists("density_set", id)) return skip(typ)
                val idx = r["satz_nr"]?.toIntOrNull() ?: error("satz_nr")
                if (id == null && has("SELECT 1 FROM density_set WHERE block_id = ? AND idx = ?", parent, idx)) return skip(typ)
                val (at, _) = instant(r)
                insert("density_set", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("block_id", parent); put("idx", idx)
                    put("elapsed_ms", (r["dauer_s"]?.toLongOrNull() ?: 0L) * 1000L); put("at", at ?: dayStart(date))
                    put("counts", if (r["zaehlt"]?.trim() == "0") 0 else 1); put("after_end", 0)
                })
            }
            "LEITER_SPROSSE" -> {
                val ex = resolveExercise()
                val movement = r["bewegung"]?.takeIf { it == "PUSH" || it == "PULL" } ?: error("bewegung")
                val ladderNr = r["leiter_nr"]?.toIntOrNull() ?: error("leiter_nr")
                val rung = r["sprosse"]?.toIntOrNull()?.takeIf { it in 1..20 } ?: error("sprosse")
                val (at, zone) = instant(r)
                if (id != null && exists("ladder_rung", id)) return skip(typ)
                val sessionId = r["eltern_id"]?.takeIf { it.isNotBlank() } ?: firstId("SELECT id FROM ladder_session WHERE date = ? ORDER BY started_at", date) ?: Ids.newId()
                if (!exists("ladder_session", sessionId)) {
                    s.insert("ladder_session", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                        put("id", sessionId); put("date", date); put("started_at", at ?: dayStart(date)); if (at != null) put("ended_at", at) else putNull("ended_at")
                        put("zone_id", zone); put("order_mode", "ALTERNATE"); put("status", "COMPLETED"); putNull("rir"); put("created_at", now); put("updated_at", now)
                    })
                }
                val stage = resolveStage(ex)
                val movementId = firstId("SELECT id FROM ladder_movement WHERE session_id = ? AND movement = ?", sessionId, movement)?.also {
                    s.execSQL(
                        "UPDATE ladder_movement SET top_rung_planned = MAX(top_rung_planned, ?), ladders_planned = MAX(ladders_planned, ?) WHERE id = ?",
                        arrayOf<Any?>(rung, ladderNr, it),
                    )
                } ?: Ids.newId().also { mid ->
                    s.insert("ladder_movement", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                        put("id", mid); put("session_id", sessionId); put("movement", movement); put("exercise_id", ex); put("stage_id", stage)
                        if (movement == "PULL") put("pull_variant", if (stage.contains("pullup")) "PULLUP" else "ROW") else putNull("pull_variant")
                        put("top_rung_planned", rung); put("ladders_planned", ladderNr)
                    })
                }
                val ladderId = firstId("SELECT id FROM ladder WHERE movement_id = ? AND ladder_index = ?", movementId, ladderNr)?.also {
                    s.execSQL("UPDATE ladder SET top_rung_target = MAX(top_rung_target, ?) WHERE id = ?", arrayOf<Any?>(rung, it))
                } ?: Ids.newId().also { lid ->
                    s.insert("ladder", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                        put("id", lid); put("movement_id", movementId); put("ladder_index", ladderNr); put("top_rung_target", rung); put("status", "DONE")
                    })
                }
                if (id == null && has("SELECT 1 FROM ladder_rung WHERE ladder_id = ? AND rung = ?", ladderId, rung)) return skip(typ)
                insert("ladder_rung", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("ladder_id", ladderId); put("rung", rung)
                    put("reps_target", r["wdh_geplant"]?.toIntOrNull() ?: rung); put("reps_done", r["wdh_ist"]?.toIntOrNull()?.coerceAtLeast(0) ?: rung)
                    put("completed_at", at ?: dayStart(date))
                })
            }
            "SCHOCK_SATZ" -> {
                val ex = resolveExercise()
                val idx = r["satz_nr"]?.toIntOrNull()?.takeIf { it >= 1 } ?: error("satz_nr")
                val (at, zone) = instant(r)
                if (id != null && exists("shock_set", id)) return skip(typ)
                val sessionId = r["eltern_id"]?.takeIf { it.isNotBlank() }
                    ?: firstId("SELECT id FROM shock_session WHERE date = ? AND exercise_id = ? ORDER BY started_at", date, ex) ?: Ids.newId()
                if (!exists("shock_session", sessionId)) {
                    s.insert("shock_session", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                        put("id", sessionId); put("date", date); put("exercise_id", ex); put("stage_id", resolveStage(ex)); putNull("easing")
                        put("sets_planned", idx); put("reps_target", r["wdh_geplant"]?.toIntOrNull()?.coerceIn(1, 20) ?: 5); put("rest_s", 90)
                        put("started_at", at ?: dayStart(date)); if (at != null) put("ended_at", at) else putNull("ended_at")
                        put("zone_id", zone); put("status", "COMPLETED"); put("created_at", now); put("updated_at", now)
                    })
                } else {
                    s.execSQL("UPDATE shock_session SET sets_planned = MAX(sets_planned, ?) WHERE id = ?", arrayOf<Any?>(idx, sessionId))
                }
                if (id == null && has("SELECT 1 FROM shock_set WHERE session_id = ? AND idx = ?", sessionId, idx)) return skip(typ)
                insert("shock_set", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("session_id", sessionId); put("idx", idx)
                    put("reps", r["wdh_ist"]?.toIntOrNull()?.coerceIn(0, 100) ?: error("wdh_ist"))
                    put("ended_by", r["status"]?.takeIf { it in SHOCK_END } ?: "MANUAL")
                    r["dauer_s"]?.toIntOrNull()?.let { put("rest_actual_s", it) } ?: putNull("rest_actual_s")
                    put("completed_at", at ?: dayStart(date))
                })
            }
            "BSS_SATZ" -> {
                val bss = bssId ?: error("Übung BSS fehlt")
                val side = r["seite"]?.takeIf { it == "LEFT" || it == "RIGHT" } ?: error("seite")
                val idx = r["satz_nr"]?.toIntOrNull()?.takeIf { it >= 1 } ?: error("satz_nr")
                val (at, _) = instant(r)
                if (id != null && exists("bss_set", id)) return skip(typ)
                val sessionId = r["eltern_id"]?.takeIf { it.isNotBlank() } ?: firstId("SELECT id FROM bss_session WHERE date = ? ORDER BY started_at", date) ?: Ids.newId()
                if (!exists("bss_session", sessionId)) {
                    s.insert("bss_session", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                        put("id", sessionId); put("date", date); put("stage_id", currentStage[bss] ?: error("Stufe BSS fehlt"))
                        put("sets_planned", idx); putNull("reps_target"); putNull("rir"); put("status", "COMPLETED")
                        put("started_at", at ?: dayStart(date)); if (at != null) put("ended_at", at) else putNull("ended_at")
                        put("created_at", now); put("updated_at", now)
                    })
                }
                if (id == null && has("SELECT 1 FROM bss_set WHERE session_id = ? AND side = ? AND idx = ?", sessionId, side, idx)) return skip(typ)
                s.execSQL("UPDATE bss_session SET sets_planned = MAX(sets_planned, ?) WHERE id = ?", arrayOf<Any?>(idx, sessionId))
                insert("bss_set", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("session_id", sessionId); put("side", side); put("idx", idx)
                    put("reps", r["wdh_ist"]?.toIntOrNull()?.coerceIn(0, 100) ?: error("wdh_ist")); put("completed_at", at ?: dayStart(date))
                })
            }
            "SATZBLOCK_SATZ" -> {
                val itemKey = r["eltern_id"]?.takeIf { it.startsWith("SET:") } ?: error("eltern_id")
                val exerciseId = itemKey.removePrefix("SET:").substringBeforeLast('#')
                if (!exists("exercise", exerciseId)) error("uebung")
                val idx = r["satz_nr"]?.toIntOrNull()?.takeIf { it >= 1 } ?: error("satz_nr")
                val (at, _) = instant(r)
                if (id != null && exists("set_log", id)) return skip(typ)
                if (has("SELECT 1 FROM set_log WHERE date = ? AND item_key = ? AND idx = ?", date, itemKey, idx)) return skip(typ)
                insert("set_log", typ, ContentValues().apply {
                    put("id", id ?: Ids.newId()); put("date", date); put("item_key", itemKey); put("exercise_id", exerciseId); put("idx", idx)
                    put("reps", r["wdh_ist"]?.toIntOrNull()?.coerceIn(0, 100) ?: error("wdh_ist")); put("completed_at", at ?: dayStart(date))
                })
            }
            // /PF4550/: LEITER_REDUKTION, STUFENWECHSEL, TAGESANPASSUNG, PAUSE sind keine Protokolltypen des CSV-Imports.
            else -> error("Typ wird beim CSV-Import nicht unterstützt (nur JSON)")
        }
    }

    private fun has(q: String, vararg args: Any?): Boolean = s.query(q, args).use { it.moveToFirst() }

    private fun firstId(q: String, vararg args: Any?): String? = s.query(q, args).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun dayStart(date: String): Long = LocalDate.parse(date).atStartOfDay(clock.zone()).toInstant().toEpochMilli()

    private fun skip(typ: String) {
        skipped.merge(typ, 1, Int::plus)
    }

    companion object {
        val SESSION_STATUS = setOf("RUNNING", "COMPLETED", "ABORTED")
        val SHOCK_END = setOf("EXPLOSIVENESS_LOST", "TARGET_REACHED", "MANUAL")
    }

    private fun insert(table: String, typ: String, cv: ContentValues) {
        s.insert(table, SQLiteDatabase.CONFLICT_ABORT, cv)
        inserted.merge(typ, 1, Int::plus)
    }
}
