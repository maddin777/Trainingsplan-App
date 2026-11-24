package de.martin.trainingsplan.domain.transfer

import de.martin.trainingsplan.domain.model.ActivitySource
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.AssessmentContext
import de.martin.trainingsplan.domain.model.AssessmentRef
import de.martin.trainingsplan.domain.model.DayScope
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.FollowupState
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.LadderStatus
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.PauseOrigin
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.ProgressionReason
import de.martin.trainingsplan.domain.model.QuietKind
import de.martin.trainingsplan.domain.model.ReentryDecision
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.model.Side
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.settings.CountersMode
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.PullVariant
import de.martin.trainingsplan.domain.settings.Rounding
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * /PF4520/ (3) In-Memory-Migration älterer Export-Dateien über eine Kette `v → v+1` bis zur aktuellen
 * `formatVersion`. Jeder Schritt erhält das Wurzelobjekt der Version `v` und liefert das der Version `v+1`;
 * `formatVersion` wird danach fortgeschrieben. Neuere Dateien → Abbruch „mit neuerer App-Version erstellt".
 * Derzeit existiert nur Version 1 (leere Kette); die Mechanik ist getestet.
 */
class JsonMigrator(
    private val steps: Map<Int, (JsonObject) -> JsonObject> = STEPS,
    private val current: Int = TransferFormat.JSON_FORMAT_VERSION,
) {
    fun migrate(root: JsonObject): JsonObject {
        val version = (root["formatVersion"] as? JsonPrimitive)?.intOrNull ?: throw ImportException(ImportException.Code.NOT_AN_EXPORT)
        if (version < 1) throw ImportException(ImportException.Code.NOT_AN_EXPORT, "formatVersion $version")
        if (version > current) throw ImportException(ImportException.Code.NEWER_VERSION)
        var r = root
        var v = version
        while (v < current) {
            val step = steps[v] ?: throw ImportException(ImportException.Code.NOT_AN_EXPORT, "keine Migration für formatVersion $v")
            r = step(r)
            v++
            r = JsonObject(r + ("formatVersion" to JsonPrimitive(v)))
        }
        return r
    }

    companion object {
        /** Migrationsschritte je Ausgangsversion (v1 ist aktuell → keine Schritte). */
        val STEPS: Map<Int, (JsonObject) -> JsonObject> = emptyMap()
    }
}

/**
 * /PF4520/ (4) Erlaubte Aufzählungswerte je Tabelle und Spalte (snake_case, wie im Schema). Unbekannte Werte führen
 * beim Import zum Abbruch mit „Tabelle, Zeile, Feld" statt später im Betrieb still auf einen Fallback zu fallen.
 */
object ImportEnums {
    private fun <E : Enum<E>> v(entries: List<E>): Set<String> = entries.map { it.name }.toSet()

    private val dayType = v(DayType.entries)
    private val load = v(LoadLevel.entries)
    private val sessionStatus = v(SessionStatus.entries)

    val RULES: Map<String, Map<String, Set<String>>> = mapOf(
        "week_template_day" to mapOf("day_type" to dayType, "density_mode" to v(DensityMode.entries)),
        "appointment_exception" to mapOf("kind" to v(AppointmentExceptionKind.entries)),
        "exercise" to mapOf("movement" to v(Movement.entries)),
        "max_test" to mapOf("reason" to v(MaxTestReason.entries), "input_mode" to v(InputMode.entries), "rounding_used" to v(Rounding.entries)),
        "max_test_request" to mapOf("reason" to v(MaxTestReason.entries)),
        "progression_change" to mapOf("reason" to v(ProgressionReason.entries)),
        "training_day" to mapOf("planned_type" to dayType, "effective_type" to dayType),
        "day_item_status" to mapOf("status" to v(ItemStatus.entries)),
        "gtg_set" to mapOf("source" to v(SetSource.entries)),
        "ladder_session" to mapOf("order_mode" to v(LadderOrder.entries), "status" to sessionStatus),
        "ladder_movement" to mapOf("movement" to v(Movement.entries), "pull_variant" to v(PullVariant.entries)),
        "ladder" to mapOf("status" to v(LadderStatus.entries)),
        "density_block" to mapOf("status" to sessionStatus),
        "shock_session" to mapOf("status" to sessionStatus),
        "shock_set" to mapOf("ended_by" to v(ShockSetEnd.entries)),
        "bss_session" to mapOf("status" to sessionStatus),
        "bss_set" to mapOf("side" to v(Side.entries)),
        "self_assessment" to mapOf("context" to v(AssessmentContext.entries), "ref_type" to v(AssessmentRef.entries)),
        "warning_event" to mapOf("type" to v(WarningType.entries), "status" to v(WarningStatus.entries)),
        "reminder_window" to mapOf("day_scope" to v(DayScope.entries)),
        "quiet_period" to mapOf("kind" to v(QuietKind.entries)),
        "activity_template" to mapOf(
            "load_legs" to load, "load_push" to load, "load_pull_shoulders" to load, "load_core" to load, "load_endurance" to load,
            "default_intensity" to v(Intensity.entries),
        ),
        "activity_entry" to mapOf(
            "intensity" to v(Intensity.entries), "status" to v(ActivityStatus.entries), "source" to v(ActivitySource.entries),
            "followup_state" to v(FollowupState.entries),
        ),
        "pause" to mapOf(
            "kind" to v(PauseKind.entries), "reason_category" to v(PauseReason.entries), "origin" to v(PauseOrigin.entries),
            "reentry_decision" to v(ReentryDecision.entries), "counters_mode" to v(CountersMode.entries),
        ),
        "day_adjustment" to mapOf(
            "original_type" to dayType, "new_type" to dayType, "cause" to v(AdjustmentCause.entries), "mode" to v(AdjustmentMode.entries),
        ),
        "week_override" to mapOf("deload" to v(DeloadOverride.entries)),
    )

    /** null = Wert erlaubt (oder Spalte ohne Aufzählung); sonst Fehlermeldung „Tabelle t, Zeile n, Feld f: Wert". */
    fun check(table: String, column: String, value: String?, rowNumber: Int): String? {
        val allowed = RULES[table]?.get(column) ?: return null
        if (value == null || value in allowed) return null
        return "Tabelle $table, Zeile $rowNumber, Feld ${TransferFormat.camel(column)}: unbekannter Wert „$value“"
    }
}
