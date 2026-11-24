package de.martin.trainingsplan.domain.transfer

import java.time.LocalDate

/** Art einer Import-Datei (/PF4520/, /PF4530/, /PF4550/). */
enum class ImportKind { JSON_FULL, JSON_MERGE, CSV }

/** Zusammenfassung vor der Bestätigung (/PF4520/ Schritt 5). */
data class ImportPreview(
    val kind: ImportKind,
    val counts: Map<String, Int>,
    val from: LocalDate?,
    val to: LocalDate?,
    val exportedAt: String? = null,
)

/** Ergebnisbericht (/PF4530/): eingefügt / übersprungen / verworfen je Tabelle bzw. Typ. */
data class ImportReport(
    val kind: ImportKind,
    val inserted: Map<String, Int>,
    val skipped: Map<String, Int> = emptyMap(),
    val rejected: Map<String, Int> = emptyMap(),
    val messages: List<String> = emptyList(),
) {
    val insertedTotal: Int get() = inserted.values.sum()
    val skippedTotal: Int get() = skipped.values.sum()
    val rejectedTotal: Int get() = rejected.values.sum()
}

/** Fehler in Schritt (1)–(4) bzw. (7) von /PF4520/; der Bestand bleibt unverändert. Nennt Tabelle, Zeile, Feld. */
class ImportException(val code: Code, detail: String = "") : Exception(if (detail.isEmpty()) code.name else "${code.name}: $detail") {
    val detail: String = detail

    enum class Code { NOT_AN_EXPORT, NEWER_VERSION, TOO_LARGE, INVALID_ROW, CONSTRAINT, TIMER_RUNNING }
}

/** Formatkonstanten (/PF4510/, /PF4540/). */
object TransferFormat {
    const val JSON_FORMAT = "trainingsplan-app-export"
    const val JSON_FORMAT_VERSION = 1
    const val CSV_FORMAT_VERSION = 1
    const val CSV_COMMENT = "# trainingsplan-app-csv;formatVersion=1"
    const val MAX_IMPORT_BYTES = 50L * 1024 * 1024

    /** Spalten des CSV-Langformats in fester Reihenfolge (/PF4540/). */
    val CSV_COLUMNS = listOf(
        "typ", "id", "eltern_id", "datum", "uhrzeit", "zeitzone", "uebung", "stufe", "bewegung", "leiter_nr", "sprosse",
        "satz_nr", "seite", "wdh_geplant", "wdh_ist", "zaehlt", "dauer_s", "satzgroesse", "reserve", "tagestyp", "deload",
        "aktivitaet", "intensitaet", "anstrengung", "strecke_km", "status", "notiz",
    )

    /** snake_case-Spalte → camelCase-Feld (/PF4510/). */
    fun camel(column: String): String = buildString {
        var upper = false
        column.forEach { c ->
            if (c == '_') {
                upper = true
            } else {
                append(if (upper) c.uppercaseChar() else c)
                upper = false
            }
        }
    }

    /** camelCase-Feld → snake_case-Spalte. */
    fun snake(field: String): String = buildString {
        field.forEach { c -> if (c.isUpperCase()) append('_').append(c.lowercaseChar()) else append(c) }
    }

    fun jsonFileName(stamp: String) = "trainingsplan-export-$stamp.json"
    fun csvFileName(stamp: String) = "trainingsplan-protokoll-$stamp.csv"
}

/**
 * /PF4540/ /PF4550/ CSV (RFC 4180) mit `;` als Trennzeichen und `"` als Feldbegrenzer, UTF-8 mit BOM.
 * Dezimaltrennzeichen beim Schreiben `,`, beim Lesen `,` und `.`.
 */
object CsvCodec {
    const val BOM = "﻿"
    private const val SEP = ';'

    fun escape(value: String?): String {
        if (value == null) return ""
        val needsQuote = value.any { it == SEP || it == '"' || it == '\n' || it == '\r' } || value.startsWith(" ") || value.endsWith(" ")
        return if (needsQuote) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    fun line(values: List<String?>): String = values.joinToString(SEP.toString()) { escape(it) }

    /** Vollständiges Dokument: BOM, Kommentarzeile, Kopf, Datenzeilen; Zeilenende CRLF (RFC 4180). */
    fun document(rows: List<Map<String, String?>>): String = buildString {
        append(BOM)
        append(TransferFormat.CSV_COMMENT).append("\r\n")
        append(line(TransferFormat.CSV_COLUMNS)).append("\r\n")
        rows.forEach { r -> append(line(TransferFormat.CSV_COLUMNS.map { r[it] })).append("\r\n") }
    }

    /** Zerlegt CSV-Text in Zeilen von Feldern (Anführungszeichen, eingebettete Zeilenumbrüche). */
    fun parse(text: String): List<List<String>> {
        val src = text.removePrefix(BOM)
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (!(row.size == 1 && row[0].isEmpty())) rows.add(row)
            row = mutableListOf()
        }
        while (i < src.length) {
            val c = src[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < src.length && src[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        quoted = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> quoted = true
                    SEP -> endField()
                    '\r' -> Unit
                    '\n' -> endRow()
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Liest eine CSV-Datei dieses Formats: Kommentarzeile optional, Kopf muss exakt passen. */
    fun readRecords(text: String): List<Map<String, String>> {
        val rows = parse(text).toMutableList()
        if (rows.isNotEmpty() && rows[0].firstOrNull()?.startsWith("#") == true) {
            val comment = rows.removeAt(0).joinToString(";")
            if (!comment.startsWith("# trainingsplan-app-csv")) throw ImportException(ImportException.Code.NOT_AN_EXPORT)
            val version = Regex("formatVersion=(\\d+)").find(comment)?.groupValues?.get(1)?.toIntOrNull() ?: 1
            if (version > TransferFormat.CSV_FORMAT_VERSION) throw ImportException(ImportException.Code.NEWER_VERSION)
        }
        val header = rows.removeFirstOrNull() ?: throw ImportException(ImportException.Code.NOT_AN_EXPORT)
        if (header.map { it.trim() } != TransferFormat.CSV_COLUMNS) throw ImportException(ImportException.Code.NOT_AN_EXPORT, "Spaltenköpfe")
        return rows.mapIndexed { idx, r ->
            if (r.size != header.size) throw ImportException(ImportException.Code.INVALID_ROW, "Zeile ${idx + 3}: ${r.size} Felder")
            header.zip(r).toMap()
        }
    }

    /** Zahl mit `,` oder `.` als Dezimaltrennzeichen. */
    fun parseDecimal(value: String?): Double? = value?.trim()?.takeIf { it.isNotEmpty() }?.replace(',', '.')?.toDoubleOrNull()

    fun formatDecimal(value: Double): String = "%.2f".format(java.util.Locale.ROOT, value).trimEnd('0').trimEnd('.').replace('.', ',')
}
