package de.martin.trainingsplan.domain.hint

import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.FollowupState
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.ReminderKind
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.WeekCalc
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * M7 Hinweis-Benachrichtigungen (Kanal `hints` bzw. `activities`, /PF6410/): Morgen-Hinweis (/PF6450/, /LE956/),
 * Wochenauswertung (/PF5870/, /LE870/), offene Max-Tests (/PF5240/, /LE270/) und Nachfrage „fand statt?"
 * (/PF5750/, /LE978/). Alle Zeitpunkte sind deterministisch aus den Fakten berechnet, daher braucht die Planung
 * keinen zusätzlichen Zustand: es wird stets nur der früheste künftige Zeitpunkt als Alarm gestellt
 * (Next-Alarm-Prinzip /PF2210/).
 */
sealed class HintEvent {
    abstract val at: Instant
    abstract val kind: ReminderKind

    /** /PF6450/ Morgen-Hinweis für `date` (entfällt an Pausentagen). */
    data class Morning(val date: LocalDate, override val at: Instant) : HintEvent() {
        override val kind = ReminderKind.MORNING_HINT
    }

    /** /PF5870/ Wochenauswertung für die Woche ab `weekStart`. */
    data class WeeklyReview(val weekStart: LocalDate, override val at: Instant) : HintEvent() {
        override val kind = ReminderKind.WEEKLY_REVIEW
    }

    /** /PF5240/ Max-Test offen (Erinnerung `round` von höchstens 3). */
    data class MaxTestDue(
        val date: LocalDate,
        val exerciseIds: List<String>,
        val round: Int,
        override val at: Instant,
        /** Anhang C: „Nach der Deload-Woche: … neu testen." */
        val afterDeload: Boolean = false,
    ) : HintEvent() {
        override val kind = ReminderKind.MAX_TEST
    }

    /** /PF5750/ Nachfrage „Hat Schwimmen stattgefunden?". */
    data class Followup(val entryId: String, override val at: Instant) : HintEvent() {
        override val kind = ReminderKind.FOLLOWUP
    }
}

/** Fakten für [HintScheduler]. Funktionen statt Listen, damit beliebige Horizonte möglich sind. */
data class HintInput(
    val now: Instant,
    val zone: ZoneId,
    val today: LocalDate,
    val settings: Settings,
    val weekCalc: WeekCalc,
    /** /PF5810/ Pausentag (kein Morgen-Hinweis, keine Max-Test-Erinnerung). */
    val paused: (LocalDate) -> Boolean,
    /** /PF5810/ Wochenauswertung nur, wenn mindestens ein Tag der Woche nicht pausiert war. */
    val weekFullyPaused: (LocalDate) -> Boolean,
    val openRequests: List<MaxTestRequest> = emptyList(),
    val activityEntries: List<ActivityEntry> = emptyList(),
    /** Typische Dauer je Aktivitätsart (Ersatz, falls der Eintrag keine Dauer hat). */
    val typicalDurationMin: (String) -> Int = { 45 },
)

object HintScheduler {
    /** Max-Test-Erinnerung höchstens 3-mal (/PF5240/). */
    const val MAX_TEST_ROUNDS = 3

    /** Verpasste Nachfrage (Gerät aus) wird höchstens so lange nachgeholt. */
    val FOLLOWUP_CATCH_UP: Duration = Duration.ofHours(12)

    private const val HORIZON_DAYS = 15L

    /** Alle künftigen Ereignisse (je Art das früheste, Max-Tests je Datum), aufsteigend. */
    fun upcoming(input: HintInput): List<HintEvent> =
        listOfNotNull(morning(input), weeklyReview(input), maxTest(input), followup(input)).sortedBy { it.at }

    fun next(input: HintInput): HintEvent? = upcoming(input).firstOrNull()

    /**
     * Ereignisse, die zu einem ausgelösten Alarm `plannedAt` gehören (mehrere Arten können zusammenfallen, z. B.
     * Morgen-Hinweis und Max-Test-Erinnerung um 07:00). Das Fenster reicht 61 s zurück, damit nachgeholte Nachfragen
     * (`jetzt + 60 s`) erfasst werden; bereits ausgelieferte Ereignisse filtert der Aufrufer über `reminder_log`.
     */
    fun dueAt(input: HintInput, plannedAt: Instant): List<HintEvent> =
        upcoming(input.copy(now = plannedAt.minusSeconds(61))).filter { !it.at.isAfter(plannedAt) }

    /** Bereits ausgeliefert (gleiche Art und gleicher Sollzeitpunkt im `reminder_log`)? */
    fun alreadyDelivered(e: HintEvent, logs: List<ReminderLogEntry>): Boolean =
        logs.any { it.kind == e.kind && it.plannedAt == e.at }

    fun localInstant(date: LocalDate, minuteOfDay: Int, zone: ZoneId): Instant =
        ZonedDateTime.of(date, LocalTime.of(minuteOfDay / 60, minuteOfDay % 60), zone).toInstant()

    /** /PF6450/ /LE956/ nächster Morgen-Hinweis (nicht an Pausentagen). */
    fun morning(input: HintInput): HintEvent.Morning? {
        val s = input.settings
        if (!s[SettingsCatalog.morningHintEnabled]) return null
        val minute = s[SettingsCatalog.morningHintTime]
        return days(input).firstNotNullOfOrNull { d ->
            val at = localInstant(d, minute, input.zone)
            if (at.isAfter(input.now) && !input.paused(d)) HintEvent.Morning(d, at) else null
        }
    }

    /**
     * /PF5870/ /LE870/ nächste Wochenauswertung. Ausgewertet wird die Woche, die am Auswertungstag endet bzw. in
     * ihrer zweiten Hälfte liegt; fällt der Auswertungstag in die ersten fünf Tage einer Woche, wird die Vorwoche
     * ausgewertet (Annahme, z. B. „Montag 08:00" → Vorwoche).
     */
    fun weeklyReview(input: HintInput): HintEvent.WeeklyReview? {
        val s = input.settings
        val dow = DayOfWeek.valueOf(s[SettingsCatalog.reviewDayOfWeek].name)
        val minute = s[SettingsCatalog.reviewTime]
        return days(input).filter { it.dayOfWeek == dow }.firstNotNullOfOrNull { d ->
            val at = localInstant(d, minute, input.zone)
            val week = reviewedWeek(d, input.weekCalc)
            if (at.isAfter(input.now) && !input.weekFullyPaused(week)) HintEvent.WeeklyReview(week, at) else null
        }
    }

    fun reviewedWeek(reviewDay: LocalDate, weekCalc: WeekCalc): LocalDate {
        val ws = weekCalc.weekStart(reviewDay)
        return if (ChronoUnit.DAYS.between(ws, reviewDay) >= 5) ws else ws.minusWeeks(1)
    }

    /**
     * /PF5240/ /LE270/ Offene Anforderung nach N Tagen noch offen → Hinweis, danach alle N Tage erneut, höchstens
     * 3-mal; Zeitpunkt = Uhrzeit des Morgen-Hinweises (Annahme). Nicht an Pausentagen.
     */
    fun maxTest(input: HintInput): HintEvent.MaxTestDue? {
        val n = input.settings[SettingsCatalog.maxTestReminderDays].toLong()
        val minute = input.settings[SettingsCatalog.morningHintTime]
        data class C(val date: LocalDate, val exerciseId: String, val round: Int, val afterDeload: Boolean)
        val candidates = input.openRequests.filter { it.isOpen }.flatMap { r ->
            (1..MAX_TEST_ROUNDS).map { k -> C(r.createdDate.plusDays(n * k), r.exerciseId, k, r.reason == MaxTestReason.AFTER_DELOAD) }
        }.filter { c -> localInstant(c.date, minute, input.zone).isAfter(input.now) && !input.paused(c.date) }
        val first = candidates.minByOrNull { it.date } ?: return null
        val sameDay = candidates.filter { it.date == first.date }
        return HintEvent.MaxTestDue(
            first.date, sameDay.map { it.exerciseId }.distinct(), sameDay.maxOf { it.round }, localInstant(first.date, minute, input.zone),
            afterDeload = sameDay.all { it.afterDeload },
        )
    }

    /**
     * /PF5750/ /LE978/ Nachfrage zu `Beginn + Dauer + Verzögerung` für geplante Einträge mit Uhrzeit, einmalig
     * (`followup_state` NONE/PENDING). Verpasste Zeitpunkte (Gerät aus) werden bis 12 h nachgeholt.
     */
    fun followup(input: HintInput): HintEvent.Followup? {
        val s = input.settings
        if (!s[SettingsCatalog.activitiesEnabled] || !s[SettingsCatalog.activitiesFollowupEnabled]) return null
        val delay = s[SettingsCatalog.activitiesFollowupDelayMin].toLong()
        return input.activityEntries.asSequence()
            .filter { it.status == ActivityStatus.PLANNED && it.startAt != null }
            .filter { it.followupState == FollowupState.NONE || it.followupState == FollowupState.PENDING }
            .mapNotNull { e -> followupTime(e, delay, input.typicalDurationMin(e.templateId))?.let { e to it } }
            .mapNotNull { (e, at) ->
                when {
                    at.isAfter(input.now) -> HintEvent.Followup(e.id, at)
                    Duration.between(at, input.now) <= FOLLOWUP_CATCH_UP -> HintEvent.Followup(e.id, input.now.plusSeconds(60))
                    else -> null
                }
            }
            .minByOrNull { it.at }
    }

    fun followupTime(e: ActivityEntry, delayMin: Long, typicalMin: Int): Instant? =
        e.startAt?.plus(Duration.ofMinutes((e.durationMin ?: typicalMin).toLong() + delayMin))

    private fun days(input: HintInput) = (0..HORIZON_DAYS).map { input.today.plusDays(it) }
}

/**
 * /PF5950/ „Erinnerungen waren unterbrochen": Der Tageswechsel-Alarm (00:00:30) wird bei jedem Auslösen im
 * `reminder_log` vermerkt. Fehlt dieser Eintrag für heute, obwohl der Alarm früher schon funktioniert hat und seit
 * dem Sollzeitpunkt mehr als [GRACE] vergangen ist, wurden die Alarme gelöscht (z. B. „Stopp erzwingen") bzw. nicht
 * ausgelöst. Ergebnis = Datum des letzten protokollierten Tageswechsels (null = keine Unterbrechung).
 */
object ReminderInterruption {
    val GRACE: Duration = Duration.ofHours(3)

    fun detect(rolloverLogs: List<ReminderLogEntry>, now: Instant, zone: ZoneId): LocalDate? {
        val last = rolloverLogs.filter { it.kind == ReminderKind.DAY_ROLLOVER }.maxByOrNull { it.firedAt } ?: return null
        val today = now.atZone(zone).toLocalDate()
        val expected = today.atStartOfDay(zone).toInstant().plusSeconds(30)
        if (now.isBefore(expected.plus(GRACE))) return null
        // Eintrag des heutigen Tageswechsels (verspätet bis kurz nach dem Sollzeitpunkt erlaubt).
        if (!last.firedAt.isBefore(expected.minusSeconds(60))) return null
        return last.firedAt.atZone(zone).toLocalDate()
    }
}
