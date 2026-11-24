package de.martin.trainingsplan.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.activity.LoadConflict
import de.martin.trainingsplan.domain.activity.LoadConflictDetector
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.ReentryDecision
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.pause.ReentrySuggestion
import de.martin.trainingsplan.domain.plan.EffectiveDay
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.AdjustBlockUseCase
import de.martin.trainingsplan.domain.usecase.AutoAdjustmentActionsUseCase
import de.martin.trainingsplan.domain.usecase.ChangeActivityUseCase
import de.martin.trainingsplan.domain.usecase.DecideReentryUseCase
import de.martin.trainingsplan.domain.usecase.DeleteGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.EndPauseUseCase
import de.martin.trainingsplan.domain.usecase.GtgExerciseState
import de.martin.trainingsplan.domain.usecase.LogGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.ObserveGtgDayUseCase
import de.martin.trainingsplan.domain.usecase.ObservePausesUseCase
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.ObserveReminderPlanUseCase
import de.martin.trainingsplan.domain.usecase.ObserveRunningSessionsUseCase
import de.martin.trainingsplan.domain.usecase.ObserveWeekWarningsUseCase
import de.martin.trainingsplan.domain.usecase.PauseOverview
import de.martin.trainingsplan.domain.usecase.QuickActivityUseCase
import de.martin.trainingsplan.domain.usecase.ReminderDayPlan
import de.martin.trainingsplan.domain.usecase.ReminderDelayStats
import de.martin.trainingsplan.domain.usecase.RestoreAppointmentUseCase
import de.martin.trainingsplan.domain.usecase.RunningSession
import de.martin.trainingsplan.domain.usecase.SaveDayNoteUseCase
import de.martin.trainingsplan.domain.usecase.SetItemStatusUseCase
import de.martin.trainingsplan.domain.usecase.SetManualDayTypeUseCase
import de.martin.trainingsplan.domain.usecase.SetWarningStatusUseCase
import de.martin.trainingsplan.domain.usecase.SuspendAppointmentUseCase
import de.martin.trainingsplan.domain.usecase.UndoManualAdjustmentUseCase
import de.martin.trainingsplan.domain.usecase.WarningView
import de.martin.trainingsplan.feature.gtg.GtgEvent
import de.martin.trainingsplan.platform.ReliabilityChecker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Banner einer automatischen Anpassung (/PF5780/, /PF5790/, Anhang C). */
sealed interface AutoBanner {
    data class Lowered(val from: DayType, val to: DayType, val templateNames: List<String>) : AutoBanner
    data class LowerSuggestion(val to: DayType, val templateNames: List<String>) : AutoBanner
    data class Raised(val from: DayType, val to: DayType, val appointmentName: String?) : AutoBanner
    data class RaiseSuggestion(val to: DayType, val appointmentName: String?) : AutoBanner
    data class Reverted(val type: DayType, val templateNames: List<String> = emptyList()) : AutoBanner
}

/** M5-Teil des Heute-Zustands. */
data class TodayM5(
    val templates: List<ActivityTemplate> = emptyList(),
    val activities: List<ActivityEntry> = emptyList(),
    val pauses: PauseOverview? = null,
    val warnings: List<WarningView> = emptyList(),
    val statuses: List<DayItemStatus> = emptyList(),
)

/** /PF6210/ Zustand des Screens **Heute**. */
sealed interface TodayUiState {
    data object Loading : TodayUiState
    data class Content(
        val date: LocalDate,
        val zone: ZoneId,
        val weekNumber: Int,
        val programWeek: Int,
        val effective: EffectiveDay,
        val isDeload: Boolean,
        val blocks: List<ProgramBlock>,
        val gtg: List<GtgExerciseState>,
        val exercises: Map<String, Exercise>,
        val openMaxTests: List<Exercise>,
        val appointments: List<FixedAppointment>,
        val shoulderHint: Boolean,
        val showRecoveryHints: Boolean,
        val note: String?,
        /** M3: ausgesetzte Termine heute (/LF160/). */
        val suspendedAppointmentIds: Set<String> = emptySet(),
        /** M3: „nächste Erinnerung um …" und „noch N Sätze ohne Erinnerung" (/PF5340/). */
        val reminders: ReminderDayPlan? = null,
        /** M4: laufende Einheiten („Einheit fortsetzen", /PF3060/). */
        val running: List<RunningSession> = emptyList(),
        // ---- M5
        /** /LF558/ entfallene Blöcke (eingeklappt, manuell startbar). */
        val dropped: List<ProgramBlock> = emptyList(),
        val banners: List<AutoBanner> = emptyList(),
        val activitiesEnabled: Boolean = true,
        val templates: List<ActivityTemplate> = emptyList(),
        /** Fremdeinheiten des Tages (/LF534/). */
        val activities: List<ActivityEntry> = emptyList(),
        /** /PF5740/ Belastungskonflikte je Block. */
        val conflicts: Map<String, LoadConflict> = emptyMap(),
        val statuses: List<DayItemStatus> = emptyList(),
        val activePause: Pause? = null,
        val reduced: Pause? = null,
        val reentry: ReentrySuggestion? = null,
        val warnings: List<WarningView> = emptyList(),
        /** M7 /PF5750/ geplante Einheiten vergangener Tage ohne Antwort („unbestätigt"). */
        val unconfirmed: List<ActivityEntry> = emptyList(),
        /** M7 /PF5760/ heute stattfindende, aber verschobene Termine (Termin-ID → Ausnahme). */
        val movedAppointments: Map<String, AppointmentException> = emptyMap(),
        /** M7 /PF5760/ auf heute verschobene Termine. */
        val movedIn: List<Pair<FixedAppointment, AppointmentException>> = emptyList(),
    ) : TodayUiState {
        val canUndoManual: Boolean get() = effective.source == DayTypeSource.MANUAL || effective.source == DayTypeSource.SWAP
        fun status(itemKey: String): DayItemStatus? = statuses.firstOrNull { it.itemKey == itemKey }
    }
    data class Error(val message: String) : TodayUiState
}

/** Einmalige Ereignisse für Snackbars in Heute. */
sealed interface TodayEvent {
    data class Gtg(val event: GtgEvent) : TodayEvent
    data class QuickAdded(val entryId: String, val templateName: String) : TodayEvent
    /** M7 /PF5050/ „Auf morgen verschieben" mit Warnungen danach (null = ungültig). */
    data class Moved(val warnings: List<de.martin.trainingsplan.domain.model.WarningType>?) : TodayEvent
}

/**
 * /PF6210/ Heute: Tagestyp, Kennzeichen, Banner (Anpassung mit „Rückgängig", Pause, Wiedereinstieg), Fremdtermin,
 * Fremdeinheiten mit Belastungshinweis, Blockliste mit Ein-Tipp-Abhaken und entfallenen Blöcken, Warnkarten, Notiz,
 * Schnellaktion „Heute: Fremdeinheit" und „Training pausieren". /PF3030/ Lesefluss über Use Cases.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val clock: AppClock,
    observeGtgDay: ObserveGtgDayUseCase,
    private val observeContext: ObservePlanContextUseCase,
    maxTestRepo: MaxTestRepository,
    exerciseRepo: ExerciseRepository,
    appointmentRepo: AppointmentRepository,
    private val logGtgSet: LogGtgSetUseCase,
    private val deleteGtgSet: DeleteGtgSetUseCase,
    private val setManualDayType: SetManualDayTypeUseCase,
    private val undoManualAdjustment: UndoManualAdjustmentUseCase,
    private val setItemStatus: SetItemStatusUseCase,
    private val saveDayNote: SaveDayNoteUseCase,
    private val observeReminders: ObserveReminderPlanUseCase,
    private val observeRunning: ObserveRunningSessionsUseCase,
    private val suspendAppointment: SuspendAppointmentUseCase,
    private val restoreAppointment: RestoreAppointmentUseCase,
    private val reliabilityChecker: ReliabilityChecker,
    logRepo: ReminderLogRepository,
    activityRepo: ActivityRepository,
    planRepo: PlanRepository,
    observePauses: ObservePausesUseCase,
    private val observeWarnings: ObserveWeekWarningsUseCase,
    private val quickActivityUc: QuickActivityUseCase,
    private val changeActivity: ChangeActivityUseCase,
    private val autoActions: AutoAdjustmentActionsUseCase,
    private val endPauseUc: EndPauseUseCase,
    private val decideReentryUc: DecideReentryUseCase,
    private val setWarningStatus: SetWarningStatusUseCase,
    private val adjustBlock: AdjustBlockUseCase,
    // M7
    private val swapDays: de.martin.trainingsplan.domain.usecase.SwapDaysUseCase,
    private val followup: de.martin.trainingsplan.domain.usecase.ActivityFollowupUseCase,
    techCheckUseCase: de.martin.trainingsplan.domain.usecase.TechCheckUseCase,
    // M8
    private val waveHintUc: de.martin.trainingsplan.domain.hint.WaveHintUseCase,
    private val moveAppointmentUc: de.martin.trainingsplan.domain.usecase.MoveAppointmentUseCase,
) : ViewModel() {

    /** M8 /PF5690/ Wellen-Hinweis: Anzahl übererfüllter Tage (null = nicht anzeigen). */
    val waveHint = MutableStateFlow<Int?>(null)

    fun refreshWaveHint() = viewModelScope.launch {
        waveHint.value = runCatching {
            if (waveHintUc.shouldShow()) de.martin.trainingsplan.domain.hint.WaveHintPolicy.overloadedDays(clock.today(), waveHintUc.facts()).size else null
        }.getOrNull()
    }

    fun acknowledgeWaveHint() = viewModelScope.launch {
        runCatching { waveHintUc.acknowledge() }
        waveHint.value = null
    }

    /** M8 /PF5760/ Termin verschieben auch in **Heute** (gleicher Dialog und Use Case wie in Woche). */
    fun moveAppointment(appointmentId: String, newDate: LocalDate, startMin: Int, endMin: Int) = viewModelScope.launch {
        val ok = runCatching { moveAppointmentUc(appointmentId, clock.today(), newDate, startMin, endMin) }.getOrDefault(false)
        if (!ok) _events.send(TodayEvent.Moved(null))
    }

    fun today(): LocalDate = clock.today()

    /** M7 /PF5360/ Technik-Check nach dem Ein-Tipp-Abhaken. */
    val techCheck = de.martin.trainingsplan.feature.gtg.TechCheckState(techCheckUseCase, viewModelScope)

    /** M7 /PF5950/ „Erinnerungen waren unterbrochen" (Lücke im `reminder_log`), wegklickbar bis zum nächsten Start. */
    private val interruptionDismissed = MutableStateFlow(false)
    val interruptedSince: StateFlow<LocalDate?> = combine(
        // Aufbewahrung des reminder_log: 90 Tage – auch lange Unterbrechungen werden erkannt.
        logRepo.observeSince(clock.now().minus(java.time.Duration.ofDays(90))),
        interruptionDismissed,
    ) { logs, dismissed ->
        if (dismissed) null else de.martin.trainingsplan.domain.hint.ReminderInterruption.detect(logs, clock.now(), clock.zone())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismissInterruption() {
        interruptionDismissed.value = true
    }

    /** Tageswechsel bei geöffneter App: „heute" wird minütlich neu bestimmt (zusätzlich DAY_ROLLOVER-Alarm, M3). */
    private val minutes: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(60_000)
        }
    }
    private val today: Flow<LocalDate> = flow {
        while (true) {
            emit(clock.today())
            delay(60_000)
        }
    }.distinctUntilChanged()

    /** /PF2330/ Zuverlässigkeit (beim Fortsetzen aktualisiert). */
    val reliability = MutableStateFlow(reliabilityChecker.check())
    fun refreshReliability() {
        reliability.value = reliabilityChecker.check()
    }

    fun notificationSettingsIntent() = reliabilityChecker.notificationSettingsIntent()

    /** /PF2430/ Hinweis bei > 5 Min Verspätung in > 10 % der Fälle (letzte 7 Tage). */
    val delays: StateFlow<ReminderDelayStats> = logRepo.observeSince(clock.now().minus(java.time.Duration.ofDays(7)))
        .map { ReminderDelayStats.of(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReminderDelayStats(0, 0, 0, 0))

    val state: StateFlow<TodayUiState> = today.flatMapLatest { date ->
        val extras = combine(
            // ±7 Tage: auf heute verschobene Termine (MOVED, /PF5760/)
            appointmentRepo.observeExceptions(date.minusDays(7), date.plusDays(7)),
            observeReminders(date, minutes),
            observeRunning(date),
        ) { ex, rem, run -> Triple(ex, rem, run) }
        val weekWarnings = observeContext(date, date).map { it.weekCalc.weekStart(date) }.distinctUntilChanged().flatMapLatest { observeWarnings(it) }
        val m5 = combine(
            activityRepo.observeTemplates(),
            // M7: 7 Tage zurück für „unbestätigt" (/PF5750/)
            activityRepo.observeEntries(date.minusDays(7), date),
            observePauses(date),
            weekWarnings,
            planRepo.observeItemStatuses(date, date),
        ) { t, a, p, w, st -> TodayM5(t, a, p, w, st.filter { it.date == date }) }
        combine(
            combine(observeGtgDay(date), observeContext(date, date)) { g, c -> g to c },
            maxTestRepo.observeOpenRequests(),
            combine(exerciseRepo.observeExercises(), appointmentRepo.observeFixedAppointments()) { e, a -> e to a },
            extras,
            m5,
        ) { (gtg, ctx), requests, (exercises, appointments), (exceptions, reminders, running), m ->
            val byId = exercises.associateBy { it.id }
            val program = gtg.program
            val templates = m.templates.associateBy { it.id }
            val activitiesEnabled = ctx.settings[SettingsCatalog.activitiesEnabled]
            val todayEntries = m.activities.filter { it.date == date }
            val conflicts = if (activitiesEnabled && ctx.settings[SettingsCatalog.activitiesLoadConflictHint]) {
                LoadConflictDetector.detect(date, program.blocks, byId, m.activities, templates).associateBy { it.itemKey }
            } else {
                emptyMap()
            }
            TodayUiState.Content(
                date = date,
                zone = clock.zone(),
                weekNumber = ctx.weekCalc.displayWeekNumber(date),
                programWeek = ctx.weekCalc.programWeek(date, ctx.programStart),
                effective = program.effective,
                isDeload = program.isDeload,
                blocks = program.blocks,
                gtg = gtg.exercises,
                exercises = byId,
                openMaxTests = requests.map { it.exerciseId }.distinct().mapNotNull { byId[it] },
                appointments = appointments.filter { it.occursOn(date.dayOfWeek) },
                shoulderHint = ctx.settings[SettingsCatalog.appointmentsShoulderHint],
                showRecoveryHints = ctx.settings[SettingsCatalog.uiShowRecoveryHints],
                note = ctx.trainingDay(date)?.note,
                suspendedAppointmentIds = exceptions.filter {
                    it.date == date && it.kind == de.martin.trainingsplan.domain.model.AppointmentExceptionKind.SUSPENDED
                }.map { it.appointmentId }.toSet(),
                movedAppointments = exceptions.filter {
                    it.date == date && it.kind == de.martin.trainingsplan.domain.model.AppointmentExceptionKind.MOVED
                }.associateBy { it.appointmentId },
                movedIn = exceptions.filter {
                    it.kind == de.martin.trainingsplan.domain.model.AppointmentExceptionKind.MOVED && it.newDate == date && it.date != date
                }.mapNotNull { ex -> appointments.firstOrNull { it.id == ex.appointmentId && it.active }?.let { it to ex } },
                reminders = reminders,
                running = running,
                dropped = program.dropped,
                banners = banners(program.effective, ctx.adjustmentsOn(date), m.activities, templates, appointments, exceptions),
                activitiesEnabled = activitiesEnabled,
                templates = m.templates,
                activities = todayEntries,
                conflicts = conflicts,
                statuses = m.statuses,
                activePause = m.pauses?.activePause,
                reduced = m.pauses?.activeReduced,
                reentry = m.pauses?.reentry,
                warnings = m.warnings,
                unconfirmed = if (activitiesEnabled) de.martin.trainingsplan.domain.usecase.ActivityFollowupUseCase.unconfirmed(m.activities, date) else emptyList(),
            ) as TodayUiState
        }
    }.catch { emit(TodayUiState.Error(it.message ?: "")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState.Loading)

    private fun banners(
        eff: EffectiveDay,
        adjustments: List<DayAdjustment>,
        entries: List<ActivityEntry>,
        templates: Map<String, ActivityTemplate>,
        appointments: List<FixedAppointment>,
        exceptions: List<AppointmentException>,
    ): List<AutoBanner> {
        if (eff.paused) return emptyList()
        val out = mutableListOf<AutoBanner>()
        fun names(rows: List<DayAdjustment>) = rows.mapNotNull { a -> entries.firstOrNull { it.id == a.triggerRef }?.let { templates[it.templateId]?.name } }.distinct()
        fun appointmentName(rows: List<DayAdjustment>) = rows.firstNotNullOfOrNull { a ->
            exceptions.firstOrNull { it.id == a.triggerRef }?.let { ex -> appointments.firstOrNull { it.id == ex.appointmentId }?.name }
        }
        val lowering = adjustments.filter { it.cause == AdjustmentCause.AUTO_ACTIVITY }
        val raising = adjustments.filter { it.cause == AdjustmentCause.AUTO_APPOINTMENT_CANCEL }
        val activeLow = lowering.filter { it.isActive }
        when (eff.source) {
            DayTypeSource.AUTO_ACTIVITY -> out += AutoBanner.Lowered(eff.planned, eff.type ?: eff.planned, names(activeLow))
            DayTypeSource.AUTO_APPOINTMENT_CANCEL -> out += AutoBanner.Raised(eff.planned, eff.type ?: eff.planned, appointmentName(raising.filter { it.isActive }))
            else -> Unit
        }
        val suggestedLow = lowering.filter { it.mode == AdjustmentMode.SUGGESTED && !it.undone && !it.superseded }
        if (suggestedLow.isNotEmpty() && eff.source == DayTypeSource.PLAN) out += AutoBanner.LowerSuggestion(suggestedLow.minOf { it.newType }, names(suggestedLow))
        val suggestedRaise = raising.filter { it.mode == AdjustmentMode.SUGGESTED && !it.undone && !it.superseded }
        if (suggestedRaise.isNotEmpty() && eff.source == DayTypeSource.PLAN) {
            out += AutoBanner.RaiseSuggestion(suggestedRaise.maxOf { it.newType }, appointmentName(suggestedRaise))
        }
        val reverted = lowering.filter { it.superseded && !it.undone && it.mode == AdjustmentMode.APPLIED }
        if (activeLow.isEmpty() && reverted.isNotEmpty() && eff.source == DayTypeSource.PLAN) {
            // Anhang C: „Radfahren hat nicht stattgefunden – Tagestyp wieder schwer."
            out += AutoBanner.Reverted(eff.planned, names(reverted))
        }
        return out
    }

    private val _events = Channel<TodayEvent>(Channel.BUFFERED)
    val events: Flow<TodayEvent> = _events.receiveAsFlow()

    private val noteDrafts = MutableSharedFlow<Pair<LocalDate, String>>(extraBufferCapacity = 16)

    init {
        // /PF5890/ Notiz sofort speichern, Debounce 500 ms
        viewModelScope.launch {
            noteDrafts.debounce(500).collect { (date, text) -> runCatching { saveDayNote(date, text) } }
        }
    }

    fun logSet(exerciseId: String) = viewModelScope.launch {
        val r = runCatching { logGtgSet(exerciseId) }.getOrNull()
        _events.send(TodayEvent.Gtg(if (r == null) GtgEvent.SaveFailed else GtgEvent.Logged(r)))
        if (r != null) techCheck.afterLogged(exerciseId)
    }

    /** M7 /PF5740/ „Einheit verschieben" → Tausch heute ↔ morgen (/PF5050/). */
    fun moveToTomorrow() = viewModelScope.launch {
        val r = runCatching { swapDays.moveToTomorrow() }.getOrNull()
        _events.send(TodayEvent.Moved((r as? de.martin.trainingsplan.domain.usecase.SwapResult.Ok)?.warnings))
    }

    /** M7 /PF5750/ Antwort auf „fand statt?" für unbestätigte Einträge. */
    fun answerFollowup(entryId: String, happened: Boolean) = viewModelScope.launch { runCatching { followup.answer(entryId, happened) } }

    fun undoSet(setId: String) = viewModelScope.launch { runCatching { deleteGtgSet(setId) } }

    fun setDayType(type: DayType) = viewModelScope.launch { runCatching { setManualDayType(clock.today(), type) } }

    fun undoDayType() = viewModelScope.launch {
        runCatching { if (!undoManualAdjustment(clock.today())) swapDays.undo(clock.today()) }
    }

    fun setBlockSkipped(itemKey: String, skipped: Boolean) = viewModelScope.launch {
        runCatching { setItemStatus(clock.today(), itemKey, if (skipped) ItemStatus.SKIPPED_TODAY else ItemStatus.OPEN) }
    }

    /** /LF160/ Fremdtermin heute aussetzen bzw. wieder einsetzen. */
    fun setAppointmentSuspended(appointmentId: String, suspended: Boolean) = viewModelScope.launch {
        runCatching {
            if (suspended) suspendAppointment(appointmentId, clock.today()) else restoreAppointment(appointmentId, clock.today())
        }
    }

    fun onNoteChanged(date: LocalDate, text: String) {
        noteDrafts.tryEmit(date to text)
    }

    // ---- M5

    /** /PF6470/ Schnellaktion „Heute: Fremdeinheit" (ein Tipp, Absenkung über die Pipeline). */
    fun quickActivity(t: ActivityTemplate) = viewModelScope.launch {
        val e = runCatching { quickActivityUc(t.id) }.getOrNull() ?: return@launch
        _events.send(TodayEvent.QuickAdded(e.id, t.name))
    }

    /** „Rückgängig" der Schnellaktion: Eintrag löschen → Absenkung wird zurückgenommen (superseded). */
    fun undoQuickActivity(entryId: String) = viewModelScope.launch { runCatching { changeActivity.delete(entryId) } }

    fun undoAuto(cause: AdjustmentCause) = viewModelScope.launch { runCatching { autoActions.undo(clock.today(), cause) } }
    fun acceptSuggestion(cause: AdjustmentCause) = viewModelScope.launch { runCatching { autoActions.acceptSuggestion(clock.today(), cause) } }
    fun dismissSuggestion(cause: AdjustmentCause) = viewModelScope.launch { runCatching { autoActions.dismissSuggestion(clock.today(), cause) } }

    fun endPause(p: Pause) = viewModelScope.launch { runCatching { endPauseUc(p.id) } }

    fun decideReentry(s: ReentrySuggestion, d: ReentryDecision, pct: Int, days: Int) = viewModelScope.launch {
        runCatching { decideReentryUc(s.pauseId, d, pct, days, s.maxTest) }
    }

    fun setWarning(w: WarningView, status: WarningStatus) = viewModelScope.launch { runCatching { setWarningStatus(w, status) } }

    fun replaceExercise(itemKey: String, exerciseId: String?) = viewModelScope.launch { runCatching { adjustBlock.replaceExercise(clock.today(), itemKey, exerciseId) } }

    fun reduceBlock(itemKey: String, reduce: Boolean) = viewModelScope.launch {
        runCatching { adjustBlock.reduceVolume(clock.today(), itemKey, if (reduce) AdjustBlockUseCase.REDUCED_BLOCK_PCT else null) }
    }
}
