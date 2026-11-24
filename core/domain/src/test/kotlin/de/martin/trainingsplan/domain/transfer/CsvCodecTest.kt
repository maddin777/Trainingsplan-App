package de.martin.trainingsplan.domain.transfer

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isTrue
import assertk.assertions.prop
import org.junit.jupiter.api.Test

/** /PF4540/ /PF4550/ CSV-Langformat (RFC 4180, `;`, BOM) und /PF4510/ Feldnamen. */
class CsvCodecTest {

    @Test
    fun `escape quotes separators and newlines`() {
        assertThat(CsvCodec.escape("Rad am Morgen, Beine schwer")).isEqualTo("Rad am Morgen, Beine schwer")
        assertThat(CsvCodec.escape("a;b")).isEqualTo("\"a;b\"")
        assertThat(CsvCodec.escape("er sagte \"nein\"")).isEqualTo("\"er sagte \"\"nein\"\"\"")
        assertThat(CsvCodec.escape("zwei\nZeilen")).isEqualTo("\"zwei\nZeilen\"")
        assertThat(CsvCodec.escape(null)).isEqualTo("")
    }

    @Test
    fun `document round trip with comment, header, bom`() {
        val rows = listOf(
            mapOf("typ" to "TAG", "datum" to "2026-11-16", "notiz" to "Rad; \"hart\"\nmüde"),
            mapOf("typ" to "SATZ_VERTEILT", "id" to "x1", "datum" to "2026-11-16", "uhrzeit" to "07:40:00", "wdh_ist" to "7"),
        )
        val doc = CsvCodec.document(rows)
        assertThat(doc.startsWith(CsvCodec.BOM + TransferFormat.CSV_COMMENT)).isTrue()
        val read = CsvCodec.readRecords(doc)
        assertThat(read.size).isEqualTo(2)
        assertThat(read[0]["notiz"]).isEqualTo("Rad; \"hart\"\nmüde")
        assertThat(read[1]["uhrzeit"]).isEqualTo("07:40:00")
        assertThat(read[1]["strecke_km"]).isEqualTo("")
    }

    @Test
    fun `foreign files and newer versions are rejected`() {
        assertFailure { CsvCodec.readRecords("a;b\n1;2\n") }.isInstanceOf(ImportException::class)
            .prop(ImportException::code).isEqualTo(ImportException.Code.NOT_AN_EXPORT)
        val newer = "# trainingsplan-app-csv;formatVersion=9\r\n" + TransferFormat.CSV_COLUMNS.joinToString(";") + "\r\n"
        assertFailure { CsvCodec.readRecords(newer) }.isInstanceOf(ImportException::class)
            .prop(ImportException::code).isEqualTo(ImportException.Code.NEWER_VERSION)
        // ohne Kommentarzeile: Erkennung über exakte Spaltenköpfe
        val headerOnly = TransferFormat.CSV_COLUMNS.joinToString(";") + "\n" + List(TransferFormat.CSV_COLUMNS.size) { "" }.joinToString(";") { it }.let { "TAG$it" } + "\n"
        assertThat(CsvCodec.readRecords(headerOnly).single()["typ"]).isEqualTo("TAG")
    }

    @Test
    fun `decimals and field names`() {
        assertThat(CsvCodec.parseDecimal("12,5")).isEqualTo(12.5)
        assertThat(CsvCodec.parseDecimal("12.5")).isEqualTo(12.5)
        assertThat(CsvCodec.formatDecimal(12.5)).isEqualTo("12,5")
        assertThat(CsvCodec.formatDecimal(10.0)).isEqualTo("10")
        assertThat(TransferFormat.camel("buffer_before_min")).isEqualTo("bufferBeforeMin")
        assertThat(TransferFormat.snake("loadPullShoulders")).isEqualTo("load_pull_shoulders")
        assertThat(TransferFormat.CSV_COLUMNS.size).isEqualTo(27)
        assertThat(CsvCodec.parse("a;\"b\"\"c\"\r\nd;e").map { it.joinToString("|") }).containsExactly("a|b\"c", "d|e")
    }
}
