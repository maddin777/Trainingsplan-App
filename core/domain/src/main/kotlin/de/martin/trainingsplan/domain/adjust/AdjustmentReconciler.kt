package de.martin.trainingsplan.domain.adjust

import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.settings.AutoMode
import de.martin.trainingsplan.domain.settings.LoweringFloor
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Eingaben des [AdjustmentReconciler] (alle Fakten für Daten ≥ heute). */
data class ReconcileInput(
    val today: LocalDate,
    val zone: ZoneId,
    val now: Instant,
    val settings: Settings,
    /** Geplanter Typ je Datum (/PF5020/, Momentaufnahme berücksichtigt). */
    val plannedType: (LocalDate) -> DayType,
    val entries: List<ActivityEntry>,
    val templates: Map<String, ActivityTemplate>,
    val appointments: List<FixedAppointment>,
    val exceptions: List<AppointmentException>,
    /** Vorhandene automatische Zeilen (AUTO_ACTIVITY / AUTO_APPOINTMENT_CANCEL) mit Datum ≥ heute. */
    val existing: List<DayAdjustment>,
    val newId: () -> String,
)

/** Änderung, die das Repository ausführen soll. */
sealed class AdjustmentChange {
    data class Insert(val adjustment: DayAdjustment) : AdjustmentChange()

    /** Zeile reaktivieren bzw. Werte aktualisieren (gleicher Schlüssel `date, cause, trigger_ref`). */
    data class Update(val adjustment: DayAdjustment) : AdjustmentChange()

    /** Auslöser entfallen → `superseded = 1`. */
    data class Supersede(val id: String) : AdjustmentChange()
}

/**
 * /PF5770/–/PF5800/ Gleicht die automatischen `day_adjustment`-Zeilen mit den aktuellen Fakten ab (idempotent):
 * fehlende anlegen, Zeilen ohne gültigen Auslöser auf `superseded` setzen, rückgängig gemachte Zeilen (`undone`)
 * für denselben Auslöser nie neu anlegen. Vergangene Tage werden nie geändert.
 *
 * - **Absenkung** (/PF5780/, /LF526/, /LF527/): je Fremdeinheit (PLANNED/RUNNING/DONE) eine Zeile
 *   `newType = max(planned − steps, floor)`; keine Zeile bei `steps = 0` oder `planned ≤ floor`; im Voraus
 *   angelegte Einheiten nur bei /LE987/. Modus /LE981/ (AUTO → APPLIED, SUGGEST → SUGGESTED, OFF → keine).
 * - **Anhebung** (/PF5790/, /LF162/): je Ausnahme (SUSPENDED/MOVED) eines aktiven Termins am ursprünglichen Datum
 *   `newType = min(planned + steps, max)`; nicht bei flexibler Fremdeinheit am Tag, anderem stattfindendem Termin
 *   oder geplantem Ruhetag. Modus /LE175/–/LE177/.
 * Die Vorrangregel (Absenkung vor Anhebung, manuell vor automatisch) wertet der [de.martin.trainingsplan.domain.plan.DayTypeResolver] aus.
 */
object AdjustmentReconciler {

    private data class Key(val date: LocalDate, val cause: AdjustmentCause, val ref: String)

    private data class Desired(val key: Key, val original: DayType, val newType: DayType, val mode: AdjustmentMode)

    val AUTO_CAUSES = setOf(AdjustmentCause.AUTO_ACTIVITY, AdjustmentCause.AUTO_APPOINTMENT_CANCEL)

    fun reconcile(input: ReconcileInput): List<AdjustmentChange> {
        val desired = (lowerings(input) + raisings(input)).associateBy { it.key }
        val existing = input.existing.filter { it.cause in AUTO_CAUSES && !it.date.isBefore(input.today) && it.triggerRef != null }
        val byKey = existing.associateBy { Key(it.date, it.cause, it.triggerRef!!) }
        val changes = mutableListOf<AdjustmentChange>()

        for ((key, d) in desired) {
            val row = byKey[key]
            when {
                row == null -> changes += AdjustmentChange.Insert(
                    DayAdjustment(
                        id = input.newId(),
                        date = key.date,
                        originalType = d.original,
                        newType = d.newType,
                        cause = key.cause,
                        triggerRef = key.ref,
                        swapGroupId = null,
                        mode = d.mode,
                        undone = false,
                        superseded = false,
                        createdAt = input.now,
                    ),
                )
                row.undone -> Unit // rückgängig gemacht: für denselben Auslöser nicht neu anlegen
                row.superseded || row.newType != d.newType || row.originalType != d.original || row.mode != d.mode ->
                    changes += AdjustmentChange.Update(
                        row.copy(originalType = d.original, newType = d.newType, mode = d.mode, superseded = false),
                    )
            }
        }
        for ((key, row) in byKey) {
            if (key !in desired && !row.undone && !row.superseded) changes += AdjustmentChange.Supersede(row.id)
        }
        return changes
    }

    private fun lowerings(input: ReconcileInput): List<Desired> {
        val s = input.settings
        if (!s[SettingsCatalog.activitiesEnabled]) return emptyList()
        val mode = s[SettingsCatalog.activitiesTodayLowering].toAdjustmentMode() ?: return emptyList()
        val floor = when (s[SettingsCatalog.activitiesLoweringFloor]) {
            LoweringFloor.LIGHT -> DayType.LIGHT
            LoweringFloor.REST -> DayType.REST
        }
        val lowerForPlanned = s[SettingsCatalog.activitiesLowerForPlanned]
        return input.entries.mapNotNull { e ->
            if (!e.counts || e.date.isBefore(input.today)) return@mapNotNull null
            val template = input.templates[e.templateId] ?: return@mapNotNull null
            val createdOn = LocalDate.ofInstant(e.createdAt, input.zone)
            if (createdOn.isBefore(e.date) && !lowerForPlanned) return@mapNotNull null
            val steps = template.loweringSteps
            val planned = input.plannedType(e.date)
            if (steps <= 0 || planned.level <= floor.level) return@mapNotNull null
            val newType = planned.lowered(steps, floor)
            if (newType.level >= planned.level) return@mapNotNull null
            Desired(Key(e.date, AdjustmentCause.AUTO_ACTIVITY, e.id), planned, newType, mode)
        }
    }

    private fun raisings(input: ReconcileInput): List<Desired> {
        val s = input.settings
        val mode = s[SettingsCatalog.cancelRaiseMode].toAdjustmentMode() ?: return emptyList()
        val steps = s[SettingsCatalog.cancelRaiseSteps]
        val max = s[SettingsCatalog.cancelRaiseMaxType]
        val byId = input.appointments.associateBy { it.id }
        return input.exceptions.mapNotNull { ex ->
            val d = ex.date
            if (d.isBefore(input.today)) return@mapNotNull null
            val appt = byId[ex.appointmentId] ?: return@mapNotNull null
            if (!appt.occursOn(d.dayOfWeek)) return@mapNotNull null
            // (a) flexible Fremdeinheit am Tag → keine Anhebung
            if (input.entries.any { it.date == d && it.counts }) return@mapNotNull null
            // (b) anderer fester Termin findet weiterhin statt (regulär ohne Ausnahme oder hierher verschoben)
            if (appointmentTakesPlace(d, input.appointments, input.exceptions, except = appt.id)) return@mapNotNull null
            val planned = input.plannedType(d)
            // (c) Ruhetage werden nicht angehoben (Annahme /OP270/)
            if (planned == DayType.REST) return@mapNotNull null
            val newType = planned.raised(steps, max)
            if (newType.level <= planned.level) return@mapNotNull null
            Desired(Key(d, AdjustmentCause.AUTO_APPOINTMENT_CANCEL, ex.id), planned, newType, mode)
        }
    }

    /** Findet an `date` ein fester Termin statt (regulär ohne Ausnahme oder dorthin verschoben)? */
    fun appointmentTakesPlace(
        date: LocalDate,
        appointments: List<FixedAppointment>,
        exceptions: List<AppointmentException>,
        except: String? = null,
    ): Boolean = appointments.filter { it.active && it.id != except }.any { a ->
        val regular = a.occursOn(date.dayOfWeek) && exceptions.none { it.appointmentId == a.id && it.date == date }
        val movedHere = exceptions.any {
            it.appointmentId == a.id && it.kind == de.martin.trainingsplan.domain.model.AppointmentExceptionKind.MOVED && it.newDate == date
        }
        regular || movedHere
    }

    private fun AutoMode.toAdjustmentMode(): AdjustmentMode? = when (this) {
        AutoMode.AUTO -> AdjustmentMode.APPLIED
        AutoMode.SUGGEST -> AdjustmentMode.SUGGESTED
        AutoMode.OFF -> null
    }
}
