package de.martin.trainingsplan.domain.warning

import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.WarningEvent
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.settings.PreventsRestDayFrom
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import java.time.Instant
import java.time.LocalDate

/** Fakten eines Tages für die Warnregeln (effektiver Typ nach /PF5120/). */
data class WarningDay(
    val date: LocalDate,
    /** null = pausiert. */
    val effectiveType: DayType?,
    val paused: Boolean,
    /** SHOCK-Block im effektiven Programm (nicht ausgelassen). */
    val shockPlanned: Boolean,
    /** Abgeschlossene/ausgeführte Schock-Einheit (≥ 1 Satz). */
    val shockDone: Boolean,
    /** Ein fester Fremdtermin findet statt. */
    val appointment: Boolean,
    val activities: List<ActivityEntry>,
    /** Gespeicherte Reserve-Werte (0–5) des Tages. */
    val rirValues: List<Int>,
)

/** Erkannte Warnung (noch ohne Lebenszyklus). */
data class DetectedWarning(
    val type: WarningType,
    val date: LocalDate,
    val weekStart: LocalDate,
    val dedupeKey: String,
    val context: Map<String, String> = emptyMap(),
)

/** Änderung am Warnbestand. */
sealed class WarningChange {
    data class Insert(val event: WarningEvent) : WarningChange()
    data class SetStatus(val id: String, val status: WarningStatus, val resolvedAt: Instant?) : WarningChange()
}

/**
 * /PF5670/ /PF5680/ Warnregeln auf Basis effektiver Tagestypen inkl. geplanter Zukunftstage. Warnungen blockieren
 * nie. Für Pausentage werden keine Warnungen erzeugt, außer /LE998/ ist ein. Jede Regel einzeln abschaltbar.
 * **Keine Gesamtbelastungsgrenze** (/LF530/): keine Regel summiert Training und Fremdeinheiten.
 * Erfüllt /LF440/, /LF450/, /LF460/, /LF150/, /LF462/, /LF528/, /LE830/–/LE850/, /LE982/, /LE984/, /LE998/.
 */
object WarningEngine {

    /**
     * @param weekStart Beginn der ausgewerteten Woche; [days] muss den Vortag, die 7 Wochentage und den Folgetag
     *   enthalten (fehlende Tage werden ignoriert).
     */
    fun detect(weekStart: LocalDate, days: List<WarningDay>, settings: Settings): List<DetectedWarning> {
        val byDate = days.associateBy { it.date }
        val week = (0L..6L).mapNotNull { byDate[weekStart.plusDays(it)] }
        val duringPause = settings[SettingsCatalog.pauseWarningsDuringPause]
        fun suppressed(d: WarningDay) = d.paused && !duringPause
        val out = mutableListOf<DetectedWarning>()

        // CONSECUTIVE_HEAVY: hard(d) ∧ hard(d+1), auch über die Wochengrenze (Vortag … Folgetag).
        if (settings[SettingsCatalog.warnConsecutiveHeavy]) {
            val countHard = settings[SettingsCatalog.warnHardActivityCountsAsHeavy]
            fun hard(d: WarningDay) = d.effectiveType == DayType.HEAVY ||
                (countHard && d.activities.any { it.counts && it.intensity == Intensity.HARD })
            for (offset in -1L..6L) {
                val a = byDate[weekStart.plusDays(offset)] ?: continue
                val b = byDate[a.date.plusDays(1)] ?: continue
                if (suppressed(a) || suppressed(b)) continue
                if (hard(a) && hard(b)) {
                    out += DetectedWarning(WarningType.CONSECUTIVE_HEAVY, a.date, weekStart, "CONSECUTIVE_HEAVY:${a.date}")
                }
            }
        }

        // SHOCK_LIMIT: Wochenzahl (/PF5520/) > /LE610/.
        if (settings[SettingsCatalog.warnShockLimit]) {
            val count = week.count { !suppressed(it) && (it.shockDone || it.shockPlanned) }
            val max = settings[SettingsCatalog.shockMaxPerWeek]
            if (count > max) {
                out += DetectedWarning(
                    WarningType.SHOCK_LIMIT, weekStart, weekStart, "SHOCK_LIMIT:$weekStart",
                    mapOf("count" to count.toString(), "max" to max.toString()),
                )
            }
        }

        // NO_REST_DAY: kein Tag mit rest(d) (nur bei vollständiger Woche).
        if (settings[SettingsCatalog.warnNoRestDay] && week.size == 7 && week.none { suppressed(it) }) {
            val from = settings[SettingsCatalog.activitiesPreventsRestDayFrom]
            fun blocksRest(e: ActivityEntry) = e.counts && when (from) {
                PreventsRestDayFrom.NEVER -> false
                PreventsRestDayFrom.MEDIUM -> e.intensity != Intensity.LIGHT
                PreventsRestDayFrom.HARD -> e.intensity == Intensity.HARD
            }
            fun rest(d: WarningDay) = (d.effectiveType == DayType.REST || d.paused) && d.activities.none(::blocksRest)
            if (week.none(::rest)) out += DetectedWarning(WarningType.NO_REST_DAY, weekStart, weekStart, "NO_REST_DAY:$weekStart")
        }

        // HEAVY_ON_APPOINTMENT_DAY: HEAVY oder SHOCK-Block an einem Tag mit stattfindendem festen Termin.
        if (settings[SettingsCatalog.warnHeavyOnAppointment]) {
            week.filter { !suppressed(it) && it.appointment && (it.effectiveType == DayType.HEAVY || it.shockPlanned) }.forEach {
                out += DetectedWarning(WarningType.HEAVY_ON_APPOINTMENT_DAY, it.date, weekStart, "HEAVY_ON_APPOINTMENT_DAY:${it.date}")
            }
        }

        // ZERO_RIR: eine gespeicherte Reserve = 0.
        if (settings[SettingsCatalog.warnZeroRir]) {
            week.filter { !suppressed(it) && 0 in it.rirValues }.forEach {
                out += DetectedWarning(WarningType.ZERO_RIR, it.date, weekStart, "ZERO_RIR:${it.date}")
            }
        }
        return out
    }

    /**
     * /PF5680/ Lebenszyklus: neu erkannt → OPEN; erneut erkannt nach RESOLVED → OPEN; IGNORED bleibt;
     * Bedingung entfallen (OPEN/ACKNOWLEDGED) → RESOLVED. Betrachtet nur Warnungen der Woche [weekStart].
     */
    fun lifecycle(
        weekStart: LocalDate,
        detected: List<DetectedWarning>,
        existing: List<WarningEvent>,
        now: Instant,
        newId: () -> String,
        contextJson: (Map<String, String>) -> String,
    ): List<WarningChange> {
        val byKey = existing.associateBy { it.dedupeKey }
        val changes = mutableListOf<WarningChange>()
        val detectedKeys = detected.map { it.dedupeKey }.toSet()
        detected.forEach { w ->
            val e = byKey[w.dedupeKey]
            when {
                e == null -> changes += WarningChange.Insert(
                    WarningEvent(newId(), w.type, w.date, w.weekStart, w.dedupeKey, contextJson(w.context), WarningStatus.OPEN, now),
                )
                e.status == WarningStatus.RESOLVED -> changes += WarningChange.SetStatus(e.id, WarningStatus.OPEN, null)
            }
        }
        existing.filter { it.weekStart == weekStart && it.dedupeKey !in detectedKeys && it.visible }.forEach {
            changes += WarningChange.SetStatus(it.id, WarningStatus.RESOLVED, now)
        }
        return changes
    }
}
