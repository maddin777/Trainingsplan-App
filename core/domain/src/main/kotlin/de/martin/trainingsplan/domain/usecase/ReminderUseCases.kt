package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.gtg.AvailabilityCalculator
import de.martin.trainingsplan.domain.gtg.AvailabilityInput
import de.martin.trainingsplan.domain.gtg.GtgReminderPlanner
import de.martin.trainingsplan.domain.gtg.GtgTarget
import de.martin.trainingsplan.domain.gtg.ReminderExercise
import de.martin.trainingsplan.domain.gtg.ReminderPlan
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderKind
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.repo.ActivityBlockRepository
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ReminderConfigRepository
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.DeloadReminderMode
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.time.TimeInterval
import de.martin.trainingsplan.domain.time.ZonedIntervals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Liefert die Eingaben des [AvailabilityCalculator] für ein Datum (/PF5330/). */
class AvailabilityInputSource @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val configRepo: ReminderConfigRepository,
    private val appointmentRepo: AppointmentRepository,
    private val activityRepo: ActivityBlockRepository,
) {
    fun observe(date: LocalDate): Flow<AvailabilityInput> = combine(
        settingsRepo.observe(),
        configRepo.observeWindows(),
        configRepo.observeQuietPeriods(),
        appointmentRepo.observeFixedAppointments(),
        // Vortag mitladen: verschobene Termine (MOVED) können auf `date` zeigen.
        combine(appointmentRepo.observeExceptions(date.minusDays(7), date.plusDays(7)), activityRepo.observeBlocks(date)) { e, a -> e to a },
    ) { settings, windows, quiet, appointments, (exceptions, activities) ->
        AvailabilityInput(windows, settings[SettingsCatalog.remindersWindowMode], quiet, appointments, exceptions, activities)
    }

    suspend fun snapshot(date: LocalDate): AvailabilityInput = observe(date).first()
}

/** Erinnerungsplan eines Tages inkl. Tageswechsel-Zeitpunkt (/PF5340/, /PF5910/). */
data class ReminderDayPlan(
    val date: LocalDate,
    val plan: ReminderPlan,
    /** Nächster Tageswechsel-Alarm (00:00:30 lokaler Zeit des Folgetags). */
    val dayRolloverAt: Instant,
    /** Satz-Erinnerungen insgesamt aus (/LE940/) bzw. heute nicht vorgesehen. */
    val active: Boolean,
)

/**
 * Reine Berechnung des Erinnerungsplans aus allen Fakten (/PF5340/, /PF5370/). Erfüllt /LF270/, /LF290/,
 * /LE940/, /LE958/.
 */
object ReminderPlanning {
    private const val FULL_PCT = 100

    /** /PF5910/ DAY_ROLLOVER um 00:00:30 des Folgetags (bzw. erster gültiger Zeitpunkt danach). */
    fun dayRolloverAt(date: LocalDate, zone: ZoneId): Instant =
        date.plusDays(1).atStartOfDay(zone).toInstant().plusSeconds(30)

    fun compute(
        now: Instant,
        zone: ZoneId,
        overview: GtgDayOverview,
        isDeload: Boolean,
        availability: AvailabilityInput,
        logs: List<ReminderLogEntry>,
        statuses: List<DayItemStatus>,
        /** /PF5830/ Faktor eines aktiven reduzierten Modus (gilt auch im Deload-Modus „normal"). */
        reducedPct: Int? = null,
    ): ReminderDayPlan {
        val date = overview.date
        val settings: Settings = overview.settings
        val rollover = dayRolloverAt(date, zone)
        val inactive = ReminderDayPlan(date, ReminderPlan.EMPTY, rollover, active = false)
        if (!settings[SettingsCatalog.remindersEnabled]) return inactive
        if (overview.program.effective.paused || overview.exercises.isEmpty()) return inactive
        val deloadMode = settings[SettingsCatalog.remindersDeloadMode]
        if (isDeload && deloadMode == DeloadReminderMode.OFF) return inactive
        // /PF5370/ „normal" → Erinnerungen für das nicht reduzierte Ziel; „reduziert" → Ziel des Tages.
        val normalTarget = if (isDeload && deloadMode == DeloadReminderMode.NORMAL) {
            GtgTarget.compute(settings, reducedPct ?: FULL_PCT)
        } else {
            null
        }
        val exercises = overview.exercises.map { st ->
            val target = normalTarget?.target ?: st.target.target
            ReminderExercise(
                exerciseId = st.exercise.id,
                remaining = target - st.done,
                lastSetAt = st.lastSetAt,
                lastReminderAt = logs.filter { it.kind == ReminderKind.SET && st.exercise.id in it.exerciseIds }.maxOfOrNull { it.firedAt },
                snoozedUntil = statuses.firstOrNull { it.date == date && it.itemKey == ItemKeys.gtg(st.exercise.id) }?.snoozedUntil,
                skipped = st.isSkipped,
            )
        }
        val available = AvailabilityCalculator.available(date, now, zone, availability)
        val windows = AvailabilityCalculator.windowsFor(date, availability.windows, availability.windowMode)
            .map { ZonedIntervals.of(date, it.startMin, it.endMin, zone) }
        val plan = GtgReminderPlanner.plan(
            now, exercises, available, windows, settings[SettingsCatalog.remindersStrategy], settings[SettingsCatalog.gtgMinGapMin],
        )
        return ReminderDayPlan(date, plan, rollover, active = true)
    }

    /**
     * /PF5350/ „Später": `now + Schlummerdauer`; fällt der Zeitpunkt in Ruhe-/Sperrzeit, wird er auf deren Ende
     * verschoben (wiederholt, bis frei).
     */
    fun snoozeTarget(now: Instant, snoozeMin: Int, blocked: List<TimeInterval>): Instant {
        var t = now.plus(Duration.ofMinutes(snoozeMin.toLong()))
        var guard = 0
        while (guard++ < 50) {
            val hit = blocked.firstOrNull { t in it } ?: return t
            t = hit.end
        }
        return t
    }
}

/**
 * Beobachtet den Erinnerungsplan des heutigen Tages (für Alarmplanung und „nächste Erinnerung um …" in Heute).
 * `ticks` löst eine Neuberechnung aus (z. B. minütlich).
 */
class ObserveReminderPlanUseCase @Inject constructor(
    private val clock: AppClock,
    private val observeGtgDay: ObserveGtgDayUseCase,
    private val observeContext: ObservePlanContextUseCase,
    private val availability: AvailabilityInputSource,
    private val logRepo: ReminderLogRepository,
    private val planRepo: PlanRepository,
) {
    operator fun invoke(date: LocalDate = clock.today(), ticks: Flow<Any> = flowOf(Unit)): Flow<ReminderDayPlan> {
        val dayStart = date.atStartOfDay(clock.zone()).toInstant()
        return combine(
            observeGtgDay(date),
            observeContext(date, date),
            availability.observe(date),
            combine(logRepo.observeSince(dayStart), planRepo.observeItemStatuses(date, date)) { l, s -> l to s },
            ticks,
        ) { overview, ctx, input, (logs, statuses), _ ->
            ReminderPlanning.compute(clock.now(), clock.zone(), overview, ctx.isDeload(date), input, logs, statuses, ctx.reducedPct(date))
        }
    }

    suspend fun snapshot(): ReminderDayPlan = invoke(clock.today()).first()
}

/** /PF5350/ „Später" → `snoozed_until = now + /LE964/` (Status bleibt erhalten). Erfüllt /LF280/, /LE964/. */
class SnoozeGtgUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val settingsRepo: SettingsRepository,
    private val availability: AvailabilityInputSource,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(exerciseId: String): Instant {
        val today = clock.today()
        val now = clock.now()
        val zone = clock.zone()
        val input = availability.snapshot(today)
        val blocked = AvailabilityCalculator.blocked(today, now, zone, input) +
            AvailabilityCalculator.blocked(today.plusDays(1), now, zone, input)
        val until = ReminderPlanning.snoozeTarget(now, settingsRepo.current()[SettingsCatalog.remindersSnoozeMin], ZonedIntervals.normalize(blocked))
        val key = ItemKeys.gtg(exerciseId)
        val existing = planRepo.getItemStatus(today, key)
        planRepo.setItemStatus((existing ?: DayItemStatus(today, key, ItemStatus.OPEN)).copy(snoozedUntil = until))
        bus.emit(DomainEvent.GtgSnoozed(exerciseId))
        return until
    }
}

/** /PF5760/ /LF160/ Fremdtermin für ein Datum (≥ heute) aussetzen. Anhebung /LF162/ folgt in M5. */
class SuspendAppointmentUseCase @Inject constructor(
    private val appointmentRepo: AppointmentRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(appointmentId: String, date: LocalDate): Boolean {
        if (date.isBefore(clock.today())) return false
        appointmentRepo.upsertException(
            AppointmentException(Ids.newId(), appointmentId, date, AppointmentExceptionKind.SUSPENDED),
        )
        bus.emit(DomainEvent.AppointmentsChanged(date))
        return true
    }
}

/** /PF5760/ Ausnahme entfernen (Termin findet wieder statt). */
class RestoreAppointmentUseCase @Inject constructor(
    private val appointmentRepo: AppointmentRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(appointmentId: String, date: LocalDate): Boolean {
        if (date.isBefore(clock.today())) return false
        appointmentRepo.deleteException(appointmentId, date)
        bus.emit(DomainEvent.AppointmentsChanged(date))
        return true
    }
}

/** /PF2430/ Selbstdiagnose: Verspätung der Satz-Erinnerungen (letzte 7 Tage). */
data class ReminderDelayStats(val count: Int, val medianSec: Long, val maxSec: Long, val over5Min: Int) {
    /** Hinweis in Heute bei > 5 Min Verspätung in mehr als 10 % der Fälle. */
    val showHint: Boolean get() = count > 0 && over5Min * 10 > count

    companion object {
        fun of(entries: List<ReminderLogEntry>): ReminderDelayStats {
            val delays = entries.filter { it.kind == ReminderKind.SET }
                .map { Duration.between(it.plannedAt, it.firedAt).seconds.coerceAtLeast(0) }.sorted()
            if (delays.isEmpty()) return ReminderDelayStats(0, 0, 0, 0)
            return ReminderDelayStats(delays.size, delays[delays.size / 2], delays.last(), delays.count { it > 300 })
        }
    }
}

/** Validierung der Tabellen-Einstellungen /PF7130/–/PF7160/, /PF7942/–/PF7946/. */
object TableValidation {
    fun appointment(a: FixedAppointment): Boolean =
        a.name.trim().length in 1..40 &&
            a.startMin in 0..1439 && a.endMin in 1..1440 && a.endMin > a.startMin &&
            a.startMin % 15 == 0 && a.endMin % 15 == 0 &&
            (!a.active || (a.daysMask and 0x7F) != 0) &&
            a.bufferBeforeMin in 0..300 && a.bufferBeforeMin % 15 == 0 &&
            a.bufferAfterMin in 0..180 && a.bufferAfterMin % 15 == 0

    fun window(w: ReminderWindow, others: List<ReminderWindow>): Boolean {
        if (w.startMin !in 0..1439 || w.endMin !in 1..1440 || w.endMin <= w.startMin) return false
        val sameScope = others.filter { it.id != w.id && it.dayScope == w.dayScope }
        if (sameScope.size >= 8) return false
        return sameScope.none { it.startMin < w.endMin && w.startMin < it.endMin }
    }

    fun quiet(q: QuietPeriod): Boolean =
        q.startMin in 0..1439 && q.endMin in 0..1439 && q.startMin != q.endMin && (q.daysMask and 0x7F) != 0
}

/** Termin speichern (/LE110/–/LE160/), validiert. */
class SaveAppointmentUseCase @Inject constructor(
    private val appointmentRepo: AppointmentRepository,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(a: FixedAppointment): Boolean {
        if (!TableValidation.appointment(a)) return false
        appointmentRepo.saveAppointment(a)
        bus.emit(DomainEvent.AppointmentsChanged(null))
        return true
    }
}

/** Zeitfenster/Ruhezeiten speichern bzw. löschen (/LE942/–/LE946/), validiert. */
class SaveReminderConfigUseCase @Inject constructor(
    private val configRepo: ReminderConfigRepository,
    private val bus: DomainEventBus,
) {
    suspend fun saveWindow(w: ReminderWindow): Boolean {
        if (!TableValidation.window(w, configRepo.observeWindows().first())) return false
        configRepo.saveWindow(w)
        bus.emit(DomainEvent.ReminderConfigChanged)
        return true
    }

    /** Das letzte Fenster eines Geltungsbereichs bleibt erhalten (1–8 Fenster je Bereich). */
    suspend fun deleteWindow(id: String): Boolean {
        val all = configRepo.observeWindows().first()
        val w = all.firstOrNull { it.id == id } ?: return false
        if (all.count { it.dayScope == w.dayScope } <= 1) return false
        configRepo.deleteWindow(id)
        bus.emit(DomainEvent.ReminderConfigChanged)
        return true
    }

    suspend fun saveQuiet(q: QuietPeriod): Boolean {
        if (!TableValidation.quiet(q)) return false
        configRepo.saveQuietPeriod(q)
        bus.emit(DomainEvent.ReminderConfigChanged)
        return true
    }

    suspend fun deleteQuiet(id: String) {
        configRepo.deleteQuietPeriod(id)
        bus.emit(DomainEvent.ReminderConfigChanged)
    }
}

/**
 * /PF5910/ Tageswechsel: legt die `training_day`-Zeilen für heute und alle übersprungenen Tage an (idempotent,
 * höchstens 31 Tage rückwirkend). /PF5240/ Beim ersten Tag nach einer Deload-Woche (neu angelegte Zeile am
 * Wochenbeginn) und /LE240/ = ein: `max_test_request (AFTER_DELOAD)` je GtG- und Dichteblock-Übung.
 * Befristete Pausen enden automatisch über ihr Enddatum; Reconciler und Neuplanung folgen in der Pipeline
 * (`PlanCoordinator.run()`).
 */
class DayRolloverUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val ensureTrainingDay: EnsureTrainingDayUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
    private val observeContext: ObservePlanContextUseCase,
    private val maxTestRepo: de.martin.trainingsplan.domain.repo.MaxTestRepository,
) {
    suspend operator fun invoke(emitEvent: Boolean = true) {
        val today = clock.today()
        val latest = planRepo.latestTrainingDayDate()
        var d = if (latest == null || !latest.isBefore(today)) today else maxOf(latest.plusDays(1), today.minusDays(MAX_BACKFILL))
        while (!d.isAfter(today)) {
            val created = planRepo.getTrainingDay(d) == null
            ensureTrainingDay(d)
            if (created) runCatching { afterDeload(d) }
            d = d.plusDays(1)
        }
        if (emitEvent) bus.emit(DomainEvent.DayRolledOver(today))
    }

    /** /PF5240/ erster Tag einer Woche, deren Vorwoche Deload war. */
    private suspend fun afterDeload(d: LocalDate) {
        val ctx = observeContext.snapshot(d.minusDays(7), d)
        if (!ctx.settings[SettingsCatalog.maxTestAfterDeload]) return
        if (ctx.weekCalc.weekStart(d) != d || !ctx.isDeload(d.minusDays(1))) return
        MaxTestPlanning.request(ctx, d, de.martin.trainingsplan.domain.model.MaxTestReason.AFTER_DELOAD, maxTestRepo)
    }

    companion object {
        const val MAX_BACKFILL = 31L
    }
}
