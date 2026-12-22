package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.gtg.TechCheckAnswers
import de.martin.trainingsplan.domain.gtg.TechCheckPolicy
import de.martin.trainingsplan.domain.hint.HintEvent
import de.martin.trainingsplan.domain.hint.HintInput
import de.martin.trainingsplan.domain.hint.HintScheduler
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivitySource
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.AssessmentRef
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.FollowupState
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.stats.Summaries
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

// ============================================================================================
// /PF5050/ Tag tauschen / verschieben (/LF110/)
// ============================================================================================

sealed interface SwapResult {
    /** Getauscht; `warnings` = sichtbare Warnungen der betroffenen Wochen danach (für den Snackbar-Hinweis). */
    data class Ok(val groupId: String, val warnings: List<WarningType>) : SwapResult
    /** Ungültig: Datum in der Vergangenheit, Abstand > 7 Tage, gleiches Datum oder Pausentag. */
    data object Invalid : SwapResult
}

/**
 * /PF5050/ „Tag tauschen" wählt zwei Daten (Abstand ≤ 7 Tage, beide ≥ heute): zwei `day_adjustment`-Zeilen
 * `cause = SWAP` mit gemeinsamer `swap_group_id`; Schock-/Dichteblock-Konfiguration wandert mit dem Tagestyp
 * (`PlanContext.swapPartner`). „Auf morgen verschieben" = Tausch heute ↔ morgen. Rückgängig nimmt beide Zeilen
 * zurück. Warnungen werden sofort neu berechnet und im Ergebnis genannt. Erfüllt /LF110/.
 */
class SwapDaysUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val observeWarnings: ObserveWeekWarningsUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun swap(a: LocalDate, b: LocalDate): SwapResult {
        val today = clock.today()
        if (a == b || a.isBefore(today) || b.isBefore(today) || abs(ChronoUnit.DAYS.between(a, b)) > MAX_DISTANCE_DAYS) return SwapResult.Invalid
        val ctx = observeContext.snapshot(minOf(a, b), maxOf(a, b))
        val ea = ctx.effective(a)
        val eb = ctx.effective(b)
        if (ea.paused || eb.paused || ea.type == null || eb.type == null) return SwapResult.Invalid
        val group = Ids.newId()
        val now = clock.now()
        fun row(d: LocalDate, planned: DayType, newType: DayType) =
            DayAdjustment(Ids.newId(), d, planned, newType, AdjustmentCause.SWAP, null, group, AdjustmentMode.APPLIED, false, false, now)
        planRepo.addAdjustment(row(a, ea.planned, eb.type))
        planRepo.addAdjustment(row(b, eb.planned, ea.type))
        if (a == today || b == today) planRepo.updateTrainingDayCache(observeContext.snapshot(today, today).trainingDaySnapshot(today))
        bus.emit(DomainEvent.DayAdjusted(a))
        bus.emit(DomainEvent.DayAdjusted(b))
        val weeks = setOf(ctx.weekCalc.weekStart(a), ctx.weekCalc.weekStart(b))
        val warnings = weeks.flatMap { w -> runCatching { observeWarnings(w).first() }.getOrDefault(emptyList()) }
            .filter { it.status == WarningStatus.OPEN || it.status == WarningStatus.ACKNOWLEDGED }
            .map { it.type }.distinct()
        return SwapResult.Ok(group, warnings)
    }

    /** „Auf morgen verschieben" (Belastungshinweis „Einheit verschieben", /PF5740/). */
    suspend fun moveToTomorrow(): SwapResult = clock.today().let { swap(it, it.plusDays(1)) }

    /** Rückgängig: alle aktiven SWAP-Zeilen der Gruppe(n) des Datums `undone`. */
    suspend fun undo(date: LocalDate): Boolean {
        if (date.isBefore(clock.today())) return false
        val ctx = observeContext.snapshot(date, date)
        val groups = ctx.adjustmentsOn(date).filter { it.cause == AdjustmentCause.SWAP && it.isActive }.mapNotNull { it.swapGroupId }.toSet()
        if (groups.isEmpty()) return false
        // Der Kontext enthält Anpassungen ±7 Tage (Tauschpartner).
        val rows = (-MAX_DISTANCE_DAYS..MAX_DISTANCE_DAYS).flatMap { ctx.adjustmentsOn(date.plusDays(it)) }
            .filter { it.swapGroupId in groups && it.isActive }
        planRepo.markAdjustmentsUndone(rows.map { it.id }, clock.now())
        rows.map { it.date }.distinct().forEach { bus.emit(DomainEvent.DayAdjusted(it)) }
        return true
    }

    companion object {
        const val MAX_DISTANCE_DAYS = 7L
    }
}

// ============================================================================================
// /PF5620/ Deload vorziehen / verschieben (/LF426/)
// ============================================================================================

/** Zustand für die Aktionen in **Woche** (/PF6220/). */
data class DeloadShiftInfo(
    val currentWeek: LocalDate,
    val currentIsDeload: Boolean,
    /** Nächste berechnete Deload-Woche ab der laufenden Woche (innerhalb von 12 Wochen), null = keine. */
    val nextDeloadWeek: LocalDate?,
    val overrides: Map<LocalDate, DeloadOverride>,
) {
    val canPullForward: Boolean get() = !currentIsDeload || nextDeloadWeek != currentWeek
}

/**
 * /PF5620/ „Deload vorziehen" setzt `week_override FORCE_ON` für die laufende oder nächste Woche; „Deload
 * verschieben" setzt `FORCE_OFF` für die berechnete Deload-Woche – durch die Regel `c ≥ n − 1` wird automatisch
 * die Folgewoche Deload. Beide Aktionen sind rückgängig zu machen (Override löschen). Erfüllt /LF426/.
 */
class DeloadShiftUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun info(): DeloadShiftInfo {
        val today = clock.today()
        val ctx = observeContext.snapshot(today, today)
        val current = ctx.weekCalc.weekStart(today)
        val next = (0L until HORIZON_WEEKS).map { current.plusWeeks(it) }.firstOrNull { ctx.isDeload(it) }
        return DeloadShiftInfo(current, ctx.isDeload(current), next, planRepo.observeWeekOverrides().first())
    }

    /** Laufende oder nächste Woche als Deload-Woche. */
    suspend fun pullForward(weekStart: LocalDate): Boolean {
        val i = info()
        if (weekStart != i.currentWeek && weekStart != i.currentWeek.plusWeeks(1)) return false
        planRepo.setWeekOverride(weekStart, DeloadOverride.FORCE_ON)
        bus.emit(DomainEvent.PlanChanged(weekStart))
        return true
    }

    /** Berechnete Deload-Woche (≥ laufende Woche) aussetzen; die Folgewoche wird automatisch Deload. */
    suspend fun postpone(weekStart: LocalDate): Boolean {
        val today = clock.today()
        val ctx = observeContext.snapshot(today, today)
        if (weekStart.isBefore(ctx.weekCalc.weekStart(today)) || !ctx.isDeload(weekStart)) return false
        planRepo.setWeekOverride(weekStart, DeloadOverride.FORCE_OFF)
        bus.emit(DomainEvent.PlanChanged(weekStart))
        return true
    }

    suspend fun undo(weekStart: LocalDate) {
        planRepo.setWeekOverride(weekStart, null)
        bus.emit(DomainEvent.PlanChanged(weekStart))
    }

    companion object {
        const val HORIZON_WEEKS = 12L
    }
}

// ============================================================================================
// /PF5760/ Fremdtermin verschieben (/LF160/)
// ============================================================================================

/**
 * /PF5760/ Fremdtermin für ein Datum (≥ heute) auf neues Datum/Uhrzeit verschieben (`appointment_exception MOVED`).
 * Das ursprüngliche Datum kann dadurch angehoben werden (/PF5790/), das Zieldatum senkt nicht ab, wird aber gesperrt
 * (/PF5330/) und ggf. gewarnt (/LF150/). Wiedereinsetzen = Ausnahme löschen (RestoreAppointmentUseCase).
 */
class MoveAppointmentUseCase @Inject constructor(
    private val appointmentRepo: AppointmentRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(appointmentId: String, date: LocalDate, newDate: LocalDate, newStartMin: Int, newEndMin: Int): Boolean {
        val today = clock.today()
        if (date.isBefore(today) || newDate.isBefore(today)) return false
        if (newStartMin !in 0..1439 || newEndMin !in 1..1440 || newEndMin <= newStartMin) return false
        if (ChronoUnit.DAYS.between(date, newDate) !in -MAX_SHIFT_DAYS..MAX_SHIFT_DAYS) return false
        appointmentRepo.upsertException(
            AppointmentException(Ids.newId(), appointmentId, date, AppointmentExceptionKind.MOVED, newDate, newStartMin, newEndMin),
        )
        bus.emit(DomainEvent.AppointmentsChanged(date))
        if (newDate != date) bus.emit(DomainEvent.AppointmentsChanged(newDate))
        return true
    }

    companion object {
        /** Die Sperrintervall-Berechnung lädt Ausnahmen ±7 Tage (AvailabilityInputSource). */
        const val MAX_SHIFT_DAYS = 7L
    }
}

// ============================================================================================
// /PF5730/ Stoppuhr, /PF5750/ Nachfrage „fand statt?"
// ============================================================================================

/**
 * /PF5730/ /LF520/ Stoppuhr: Start legt einen Eintrag `RUNNING` mit `start_at = jetzt` an (der Timer-Dienst
 * `STOPWATCH` wird von der App gestartet); Stopp setzt Dauer (gerundet, mind. 1 Min) und Status `DONE`, danach öffnet
 * die App das Formular zur Bestätigung.
 */
class StopwatchUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun start(templateId: String): ActivityEntry? {
        val t = activityRepo.observeTemplates().first().firstOrNull { it.id == templateId } ?: return null
        val now = clock.now()
        val entry = ActivityEntry(
            id = Ids.newId(), templateId = t.id, date = clock.today(), startAt = now, zoneId = clock.zone().id,
            durationMin = null, intensity = t.defaultIntensity, status = ActivityStatus.RUNNING, source = ActivitySource.STOPWATCH,
            createdAt = now,
        )
        activityRepo.saveEntry(entry)
        bus.emit(DomainEvent.ActivityChanged(entry.date))
        return entry
    }

    suspend fun stop(entryId: String, elapsedMs: Long): ActivityEntry? {
        val e = activityRepo.getEntry(entryId) ?: return null
        val minutes = ((elapsedMs / 60_000.0).roundToInt()).coerceIn(1, 1440)
        val done = e.copy(durationMin = minutes, status = ActivityStatus.DONE)
        activityRepo.saveEntry(done)
        bus.emit(DomainEvent.ActivityChanged(e.date))
        return done
    }
}

/**
 * /PF5750/ Nachfrage nach geplanter Einheit: „Ja" → DONE, „Nicht stattgefunden" → NOT_HAPPENED (entfernt aus
 * Belastung, nimmt Absenkung zurück). Ohne Antwort bleibt der Eintrag PLANNED (zählt in Auswertungen als
 * stattgefunden) und wird ab dem Folgetag in **Heute** als „unbestätigt" gezeigt. Erfüllt /LF542/, /LF527/.
 */
class ActivityFollowupUseCase @Inject constructor(
    private val activityRepo: ActivityRepository,
    private val bus: DomainEventBus,
) {
    /** Benachrichtigung gestellt (einmalig). */
    suspend fun markAsked(entryId: String): ActivityEntry? {
        val e = activityRepo.getEntry(entryId) ?: return null
        if (e.status != ActivityStatus.PLANNED || e.followupState == FollowupState.ASKED || e.followupState == FollowupState.ANSWERED) return null
        val asked = e.copy(followupState = FollowupState.ASKED)
        activityRepo.saveEntry(asked)
        return asked
    }

    suspend fun answer(entryId: String, happened: Boolean): ActivityEntry? {
        val e = activityRepo.getEntry(entryId) ?: return null
        val updated = e.copy(status = if (happened) ActivityStatus.DONE else ActivityStatus.NOT_HAPPENED, followupState = FollowupState.ANSWERED)
        activityRepo.saveEntry(updated)
        bus.emit(DomainEvent.ActivityChanged(e.date))
        return updated
    }

    companion object {
        /** „unbestätigt": PLANNED-Einträge vergangener Tage (/PF5750/). */
        fun unconfirmed(entries: List<ActivityEntry>, today: LocalDate): List<ActivityEntry> =
            entries.filter { it.status == ActivityStatus.PLANNED && it.date.isBefore(today) }.sortedBy { it.date }
    }
}

// ============================================================================================
// /PF5360/ Technik-Check
// ============================================================================================

/**
 * /PF5360/ Technik-Check der verteilten Sätze: fällig nach jedem k-ten Satz (/LE340/) bzw. an leichten Tagen
 * einmal je Übung ab dem zweiten Satz (Status je Übung `TECH_CHECK:<id>`, Block `TECH_CHECK` erledigt, sobald alle
 * aktiven Übungen geprüft sind). Antwort mit Auffälligkeit → Vorschlag „Satzgröße um /LE345/ senken", ein Tipp
 * übernimmt als manuelle Überschreibung (/PF5220/). Reserve wird als `self_assessment AFTER_SESSION` (GTG)
 * gespeichert (/PF5660/). Erfüllt /LF300/, /LF060/, /LF430/.
 */
class TechCheckUseCase @Inject constructor(
    private val observeGtgDay: ObserveGtgDayUseCase,
    private val planRepo: PlanRepository,
    private val sessionRepo: SessionRepository,
    private val setSetSizeOverride: SetSetSizeOverrideUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun isDue(exerciseId: String): Boolean {
        val today = clock.today()
        val o = observeGtgDay(today).first()
        val st = o.exercises.firstOrNull { it.exercise.id == exerciseId } ?: return false
        val block = o.program.blocks.filterIsInstance<ProgramBlock.TechCheck>().firstOrNull()
        val lightDayCheck = block != null && block.status != ItemStatus.SKIPPED_TODAY && block.status != ItemStatus.DROPPED
        val lightDone = planRepo.getItemStatus(today, key(exerciseId))?.status == ItemStatus.DONE
        val s = o.settings
        return TechCheckPolicy.isDue(s[SettingsCatalog.gtgTechCheckMode], s[SettingsCatalog.gtgTechCheckN], st.done, lightDayCheck, lightDone)
    }

    /** Speichert die Antwort; liefert den Vorschlag für die neue Satzgröße (null = kein Vorschlag). */
    suspend fun answer(exerciseId: String, answers: TechCheckAnswers): Int? {
        val today = clock.today()
        val o = observeGtgDay(today).first()
        val st = o.exercises.firstOrNull { it.exercise.id == exerciseId }
        planRepo.setItemStatus(DayItemStatus(today, key(exerciseId), ItemStatus.DONE))
        val checked = o.exercises.map { it.exercise.id }.all { id ->
            id == exerciseId || planRepo.getItemStatus(today, key(id))?.status == ItemStatus.DONE
        }
        if (checked && o.program.blocks.any { it is ProgramBlock.TechCheck }) {
            val existing = planRepo.getItemStatus(today, ItemKeys.TECH_CHECK)
            planRepo.setItemStatus((existing ?: DayItemStatus(today, ItemKeys.TECH_CHECK, ItemStatus.DONE)).copy(status = ItemStatus.DONE))
        }
        answers.rir?.takeIf { it in 0..5 }?.let { rir ->
            val ref = st?.sets?.maxByOrNull { it.performedAt }?.id ?: exerciseId
            sessionRepo.addSessionRir(today, clock.now(), rir, AssessmentRef.GTG, ref)
        }
        bus.emit(DomainEvent.DayAdjusted(today))
        val size = st?.setSize?.value ?: return null
        return TechCheckPolicy.suggestion(answers, size, o.settings[SettingsCatalog.gtgTechCheckReduceBy])
    }

    /** „Technik ok" aus der Folge-Benachrichtigung. */
    suspend fun markOk(exerciseId: String) = answer(exerciseId, TechCheckAnswers(slowLastRep = false, hipSag = false, breathHold = false))

    suspend fun applySuggestion(exerciseId: String, newSize: Int): Boolean = setSetSizeOverride(exerciseId, newSize)

    companion object {
        fun key(exerciseId: String) = "${ItemKeys.TECH_CHECK}:$exerciseId"
    }
}

// ============================================================================================
// Zähler eines laufenden Schock-Satzes sofort speichern (/PF3060/)
// ============================================================================================

/**
 * /PF3060/ Der Zwischenstand eines laufenden Schock-Satzes wird bei jedem Tipp gespeichert (interner Schlüssel
 * `shock.liveCounter` = „sessionId|satzNr|wdh"), damit er nach Prozessende/Neustart wiederhergestellt wird; bei
 * Satzende wird er gelöscht. Abweichung: kein unvollständiger `shock_set` (Spalte `ended_by` ist Pflicht und die
 * Satzanzahl bestimmt den Ablauf).
 */
class ShockLiveCounterUseCase @Inject constructor(private val settingsRepo: SettingsRepository) {
    suspend fun save(session: ShockSession, reps: Int) {
        settingsRepo.set(SettingsCatalog.shockLiveCounter, "${session.id}|${session.sets.size + 1}|$reps")
    }

    suspend fun clear() {
        settingsRepo.set(SettingsCatalog.shockLiveCounter, null)
    }

    /** Wiederhergestellter Zähler, wenn er zum laufenden Satz der Sitzung gehört. */
    suspend fun restore(session: ShockSession): Int? = parse(settingsRepo.current()[SettingsCatalog.shockLiveCounter], session)

    companion object {
        fun parse(raw: String?, session: ShockSession): Int? {
            val parts = raw?.split('|') ?: return null
            if (parts.size != 3 || parts[0] != session.id || parts[1].toIntOrNull() != session.sets.size + 1) return null
            return parts[2].toIntOrNull()?.takeIf { it in 0..100 }
        }
    }
}

// ============================================================================================
// /PF7002/ Gruppe zurücksetzen inkl. Tabellenwerte
// ============================================================================================

/** /PF5020/ Standardwochenplan (Seed): Mo S · Di M · Mi L · Do R · Fr L · Sa S · So M. */
object WeekPlanDefaults {
    fun days(): List<de.martin.trainingsplan.domain.model.TemplateDay> = listOf(
        de.martin.trainingsplan.domain.model.TemplateDay(java.time.DayOfWeek.MONDAY, DayType.HEAVY, shockExerciseId = "ex-jump-squat"),
        de.martin.trainingsplan.domain.model.TemplateDay(
            java.time.DayOfWeek.TUESDAY, DayType.MEDIUM, densityMode = de.martin.trainingsplan.domain.model.DensityMode.FIXED, densityExerciseId = "ex-bss",
        ),
        de.martin.trainingsplan.domain.model.TemplateDay(java.time.DayOfWeek.WEDNESDAY, DayType.LIGHT),
        de.martin.trainingsplan.domain.model.TemplateDay(java.time.DayOfWeek.THURSDAY, DayType.REST),
        de.martin.trainingsplan.domain.model.TemplateDay(java.time.DayOfWeek.FRIDAY, DayType.LIGHT),
        de.martin.trainingsplan.domain.model.TemplateDay(java.time.DayOfWeek.SATURDAY, DayType.HEAVY, shockExerciseId = "ex-explosive-pushup"),
        de.martin.trainingsplan.domain.model.TemplateDay(
            java.time.DayOfWeek.SUNDAY, DayType.MEDIUM, densityMode = de.martin.trainingsplan.domain.model.DensityMode.ALTERNATE,
            densityExerciseId = "ex-push", densityAltExerciseId = "ex-pull",
        ),
    )
}

/**
 * /PF7002/ „Gruppe auf Standard zurücksetzen": Skalare löschen, Tabellenwerte auf Seed (Repository), Wochenplan (G01)
 * als neue Vorlage mit Standardbelegung „gilt ab" nach /LE095/. Eigene Zusatzzeilen werden nur nach Rückfrage
 * deaktiviert (`deactivateCustomRows`). Löst `SettingsChanged` aus.
 */
class ResetSettingsGroupUseCase @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val saveWeekTemplate: SaveWeekTemplateUseCase,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(group: de.martin.trainingsplan.domain.settings.SettingGroup, deactivateCustomRows: Boolean) {
        settingsRepo.resetGroup(group, deactivateCustomRows)
        if (group == de.martin.trainingsplan.domain.settings.SettingGroup.WEEK_PLAN) {
            saveWeekTemplate(WeekPlanDefaults.days(), settingsRepo.current()[SettingsCatalog.changeAppliesFrom])
        }
        bus.emit(DomainEvent.SettingsChanged)
        if (group == de.martin.trainingsplan.domain.settings.SettingGroup.ACTIVITIES) bus.emit(DomainEvent.ActivityChanged(null))
        if (group == de.martin.trainingsplan.domain.settings.SettingGroup.APPOINTMENTS) bus.emit(DomainEvent.AppointmentsChanged(null))
        if (group == de.martin.trainingsplan.domain.settings.SettingGroup.REMINDERS) bus.emit(DomainEvent.ReminderConfigChanged)
    }

    companion object {
        /** Gruppen mit Tabellenwerten, bei denen nach eigenen Zusatzzeilen gefragt wird. */
        val TABLE_GROUPS = setOf(
            de.martin.trainingsplan.domain.settings.SettingGroup.APPOINTMENTS,
            de.martin.trainingsplan.domain.settings.SettingGroup.REMINDERS,
            de.martin.trainingsplan.domain.settings.SettingGroup.ACTIVITIES,
        )
    }
}

// ============================================================================================
// Hinweis-Benachrichtigungen (/PF6450/, /PF6460/) und Inhalte
// ============================================================================================

/** Baut die Fakten für den [HintScheduler] aus den Repositories. */
class HintPlanningUseCase @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val maxTestRepo: MaxTestRepository,
    private val activityRepo: ActivityRepository,
    private val clock: AppClock,
) {
    suspend fun input(now: Instant = clock.now()): HintInput {
        val today = clock.today()
        val ctx = observeContext.snapshot(today.minusDays(14), today.plusDays(HORIZON))
        val templates = activityRepo.observeTemplates().first().associateBy { it.id }
        return HintInput(
            now = now,
            zone = clock.zone(),
            today = today,
            settings = settingsRepo.current(),
            weekCalc = ctx.weekCalc,
            paused = { d -> ctx.activePause(d) != null },
            weekFullyPaused = { w -> (0L..6L).all { ctx.activePause(w.plusDays(it)) != null } },
            openRequests = maxTestRepo.observeOpenRequests().first(),
            activityEntries = activityRepo.entriesFrom(today.minusDays(1)),
            typicalDurationMin = { id -> templates[id]?.typicalDurationMin ?: 45 },
        )
    }

    suspend fun next(): HintEvent? = HintScheduler.next(input())

    suspend fun dueAt(plannedAt: Instant): List<HintEvent> = HintScheduler.dueAt(input(), plannedAt)

    companion object {
        const val HORIZON = 21L
    }
}

/** Inhalt des Morgen-Hinweises (/PF6450/, Anhang C); Texte formatiert die Plattform. */
data class MorningHintContent(
    val date: LocalDate,
    val type: DayType,
    val shockExerciseId: String?,
    val ladder: Boolean,
    val bss: Boolean,
    val densityExerciseId: String?,
    val techCheck: Boolean,
    /** Satzziel je Übung (verteilte Sätze), null = keine. */
    val gtgSets: Int?,
    val setExerciseIds: List<String> = emptyList(),
)

/** /PF6450/ „Heute: SCHWER – Schock (Jumpsquats), Leitern, Split Squats · 8 Sätze je Übung über den Tag". */
class MorningHintUseCase @Inject constructor(private val observeContext: ObservePlanContextUseCase) {
    suspend operator fun invoke(date: LocalDate): MorningHintContent? {
        val ctx = observeContext.snapshot(date, date)
        val p = ctx.program(date)
        val type = p.effective.type ?: return null
        val active = p.blocks.filter { it.status != ItemStatus.SKIPPED_TODAY }
        return MorningHintContent(
            date = date,
            type = type,
            shockExerciseId = active.filterIsInstance<ProgramBlock.Shock>().firstOrNull()?.exerciseId,
            ladder = active.any { it is ProgramBlock.Ladder },
            bss = active.any { it is ProgramBlock.Bss },
            densityExerciseId = active.filterIsInstance<ProgramBlock.Density>().firstOrNull()?.exerciseId,
            techCheck = active.any { it is ProgramBlock.TechCheck },
            setExerciseIds = active.filterIsInstance<ProgramBlock.SetBlock>().map { it.exerciseId },
            gtgSets = p.gtg?.items?.firstOrNull()?.target?.target,
        )
    }
}

/** Inhalt der Wochenauswertungs-Benachrichtigung (Anhang C: „6 von 7 Tagen erledigt · Dichteblock +2 Sätze"). */
data class WeeklyReviewSummary(val weekStart: LocalDate, val doneDays: Int, val totalDays: Int, val densityDiff: Int?)

/**
 * /PF5870/ Kurzfassung für die Benachrichtigung: „erledigt" = Tag mit Erledigungsgrad 100 % oder Ruhetag
 * (nicht pausiert, bis heute); Bezugsgröße = nicht pausierte Tage. Dichteblock-Differenz = gültige Sätze der Woche
 * gegenüber der Vorwoche (null, wenn in beiden Wochen keine Blöcke). Annahme.
 */
class WeeklyReviewSummaryUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
    private val observeLogs: ObserveTrainingLogsUseCase,
    private val clock: AppClock,
) {
    suspend operator fun invoke(weekStart: LocalDate): WeeklyReviewSummary {
        val end = weekStart.plusDays(6)
        val today = clock.today()
        val ctx = observeContext.snapshot(weekStart.minusDays(7), end)
        val logs = observeLogs.snapshot(weekStart.minusDays(7), end)
        val days = HistoryAssembler.days(ctx, weekStart, minOf(end, today), today, logs).filter { !it.paused }
        val done = days.count { it.effective == DayType.REST || (it.completion ?: 0.0) >= 0.999 }
        val thisWeek = Summaries.of(weekStart, end, logs, emptyMap())
        val prevWeek = Summaries.of(weekStart.minusDays(7), weekStart.minusDays(1), logs, emptyMap())
        val diff = if (thisWeek.densitySets.isEmpty() && prevWeek.densitySets.isEmpty()) null
        else thisWeek.densitySets.values.sum() - prevWeek.densitySets.values.sum()
        return WeeklyReviewSummary(weekStart, done, (0L..6L).count { ctx.activePause(weekStart.plusDays(it)) == null }, diff)
    }
}
