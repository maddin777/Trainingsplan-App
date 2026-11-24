package de.martin.trainingsplan.domain.transfer

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.prop
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test

/** /PF4520/ JsonMigrator-Kette und Prüfung der Aufzählungswerte. */
class ImportRulesTest {
    private fun root(v: Int, extra: Map<String, String> = emptyMap()) = JsonObject(
        mapOf("format" to JsonPrimitive(TransferFormat.JSON_FORMAT), "formatVersion" to JsonPrimitive(v)) + extra.mapValues { JsonPrimitive(it.value) },
    )

    @Test
    fun `current version passes unchanged`() {
        val r = root(1)
        assertThat(JsonMigrator().migrate(r)).isEqualTo(r)
    }

    @Test
    fun `chain migrates step by step and updates formatVersion`() {
        val steps: Map<Int, (JsonObject) -> JsonObject> = mapOf(
            1 to { o -> JsonObject(o + ("a" to JsonPrimitive("v2"))) },
            2 to { o -> JsonObject(o + ("b" to JsonPrimitive((o["a"]?.jsonPrimitive?.content ?: "v2-datei") + "→v3"))) },
        )
        val out = JsonMigrator(steps, current = 3).migrate(root(1))
        assertThat(out["formatVersion"]!!.jsonPrimitive.intOrNull).isEqualTo(3)
        assertThat(out["b"]!!.jsonPrimitive.content).isEqualTo("v2→v3")
        assertThat(JsonMigrator(steps, current = 3).migrate(root(2))["a"]).isNull()
    }

    @Test
    fun `newer or broken versions and missing steps are rejected`() {
        assertFailure { JsonMigrator().migrate(root(2)) }.isInstanceOf(ImportException::class)
            .prop(ImportException::code).isEqualTo(ImportException.Code.NEWER_VERSION)
        assertFailure { JsonMigrator().migrate(root(0)) }.isInstanceOf(ImportException::class)
            .prop(ImportException::code).isEqualTo(ImportException.Code.NOT_AN_EXPORT)
        assertFailure { JsonMigrator(emptyMap(), current = 2).migrate(root(1)) }.isInstanceOf(ImportException::class)
    }

    @Test
    fun `enum values are checked per table and column`() {
        assertThat(ImportEnums.check("training_day", "planned_type", "HEAVY", 1)).isNull()
        assertThat(ImportEnums.check("training_day", "effective_type", null, 1)).isNull()
        assertThat(ImportEnums.check("training_day", "planned_type", "SUPERHEAVY", 4)).isNotNull()
            .isEqualTo("Tabelle training_day, Zeile 4, Feld plannedType: unbekannter Wert „SUPERHEAVY“")
        assertThat(ImportEnums.check("activity_entry", "status", "RUNNING", 1)).isNull()
        assertThat(ImportEnums.check("gtg_set", "planned_reps", "x", 1)).isNull() // keine Aufzählung
    }
}
