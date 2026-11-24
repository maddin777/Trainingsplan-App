package de.martin.trainingsplan.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** /PF4250/ Geltungsbereich eines Zeitfensters (/LE942/). */
enum class DayScope {
    ALL, WEEKDAY, WEEKEND, MON, TUE, WED, THU, FRI, SAT, SUN;

    fun matches(dow: DayOfWeek): Boolean = when (this) {
        ALL -> true
        WEEKDAY -> dow.value <= 5
        WEEKEND -> dow.value >= 6
        else -> ordinal - MON.ordinal + 1 == dow.value
    }

    companion object {
        fun of(dow: DayOfWeek): DayScope = entries[MON.ordinal + dow.value - 1]
    }
}

/** /PF4250/ Zeitfenster für Satz-Erinnerungen (Beginn < Ende, nicht über Mitternacht). */
data class ReminderWindow(
    val id: String,
    val dayScope: DayScope,
    val startMin: Int,
    val endMin: Int,
    val label: String? = null,
    val sortOrder: Int = 0,
)

enum class QuietKind { NIGHT, CUSTOM }

/** /PF4250/ Ruhezeit; darf über Mitternacht gehen (start > end). `daysMask` bezieht sich auf den Beginntag. */
data class QuietPeriod(
    val id: String,
    val kind: QuietKind,
    val daysMask: Int,
    val startMin: Int,
    val endMin: Int,
    val label: String? = null,
) {
    fun startsOn(dow: DayOfWeek): Boolean = (daysMask and (1 shl (dow.value - 1))) != 0
    val crossesMidnight: Boolean get() = endMin <= startMin
}

enum class AppointmentExceptionKind { SUSPENDED, MOVED }

/** /PF4130/ Ausnahme eines festen Termins für ein (ursprüngliches) Datum. */
data class AppointmentException(
    val id: String,
    val appointmentId: String,
    val date: LocalDate,
    val kind: AppointmentExceptionKind,
    val newDate: LocalDate? = null,
    val newStartMin: Int? = null,
    val newEndMin: Int? = null,
    val reason: String? = null,
)

/** /PF4320/ Status einer Fremdeinheit (Tabelle ab M5 befüllt). */
enum class ActivityStatus { PLANNED, RUNNING, DONE, NOT_HAPPENED }

/**
 * Sperr-relevante Sicht auf eine flexible Fremdeinheit (/PF5330/). Die Erfassung selbst folgt in M5;
 * der [de.martin.trainingsplan.domain.gtg.AvailabilityCalculator] wertet sie bereits aus.
 */
data class ActivityBlock(
    val startAt: Instant?,
    val durationMin: Int?,
    val status: ActivityStatus,
    val bufferBeforeMin: Int,
    val bufferAfterMin: Int,
    val typicalDurationMin: Int,
)

/** /PF4370/ Art eines Erinnerungs-Protokolleintrags. */
enum class ReminderKind { SET, DAY_ROLLOVER, MORNING_HINT, WEEKLY_REVIEW, MAX_TEST, FOLLOWUP }

enum class ReminderAction { DONE, SNOOZE, SKIP_TODAY }

/** /PF4370/ */
data class ReminderLogEntry(
    val id: String,
    val kind: ReminderKind,
    val plannedAt: Instant,
    val firedAt: Instant,
    val exerciseIds: List<String>,
    val action: ReminderAction? = null,
    val actionAt: Instant? = null,
)
