package de.martin.trainingsplan.feature.week

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.plan.EffectiveDay
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.time.WeekCalc
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.SetManualDayTypeUseCase
import de.martin.trainingsplan.domain.usecase.UndoManualAdjustmentUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

data class WeekDayRow(
    val date: LocalDate,
    val effective: EffectiveDay,
    val isToday: Boolean,
    val editable: Boolean,
    val appointments: List<FixedAppointment>,
    val suspendedIds: Set<String> = emptySet(),
    /** M6: Erledigungsgrad (/PF5860/), null = Ruhe/Pause/Zukunft. */
    val completion: Double? = null,
    /** M5: Fremdeinheiten des Tages (/LF534/). */
    val activities: List<de.martin.trainingsplan.domain.model.ActivityEntry> = emptyList(),
    val hasWarning: Boolean = false,
    /** M7: Ausnahmen der Termine an diesem Datum (SUSPENDED/MOVED). */
    val exceptions: List<de.martin.trainingsplan.domain.model.AppointmentException> = emptyList(),
    /** M7: auf dieses Datum verschobene Termine (/PF5760/). */
    val movedIn: List<Pair<FixedAppointment, de.martin.trainingsplan.domain.model.AppointmentException>> = emptyList(),
) {
    val canUndo: Boolean get() = editable && (effective.source == DayTypeSource.MANUAL || effective.source == DayTypeSource.SWAP)
}

/** Einmalige Rückmeldungen in Woche (Snackbar). */
sealed interface WeekEvent {
    data class Swapped(val warnings: List<de.martin.trainingsplan.domain.model.WarningType>) : WeekEvent
    data object Invalid : WeekEvent
    data object Done : WeekEvent
}

/** /PF6220/ Zustand **Woche**. */
sealed interface WeekUiState {
    data object Loading : WeekUiState
    data class Content(
        val weekStart: LocalDate,
        val weekNumber: Int,
        val programWeek: Int,
        val isDeload: Boolean,
        val rows: List<WeekDayRow>,
        val isCurrentWeek: Boolean,
        val warnings: List<de.martin.trainingsplan.domain.usecase.WarningView> = emptyList(),
        val templates: List<de.martin.trainingsplan.domain.model.ActivityTemplate> = emptyList(),
        /** /LF536/ Wochenübersicht der Fremdbelastung mit Vorwoche (nur Information, /LF530/). */
        val activityTotals: de.martin.trainingsplan.domain.stats.ActivityTotals = de.martin.trainingsplan.domain.stats.ActivityTotals.EMPTY,
        val activityTotalsPrev: de.martin.trainingsplan.domain.stats.ActivityTotals = de.martin.trainingsplan.domain.stats.ActivityTotals.EMPTY,
        val activitiesEnabled: Boolean = true,
    ) : WeekUiState
}

/**
 * /PF6220/ Woche: Wochennummer, Zeitraum, Deload, sieben Tageszeilen (geplant → effektiv), feste Termine,
 * Wochenwechsel, Tagestyp je Datum ≥ heute ändern (/PF5060/). Erfüllt /LB020/, /LF030/, /LF420/, /LF550/.
 * M5/M6: Fremdeinheiten, Warnliste, Fremdbelastung (/LF536/), Erledigungsgrad, Schnellaktion. TODO(M7): Tag tauschen,
 * Deload vorziehen/verschieben, Fremdtermin verschieben.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WeekViewModel @Inject constructor(
    private val clock: AppClock,
    settingsRepo: SettingsRepository,
    observeContext: ObservePlanContextUseCase,
    appointmentRepo: AppointmentRepository,
    private val setManualDayType: SetManualDayTypeUseCase,
    private val undoManualAdjustment: UndoManualAdjustmentUseCase,
    private val suspendAppointment: de.martin.trainingsplan.domain.usecase.SuspendAppointmentUseCase,
    private val restoreAppointment: de.martin.trainingsplan.domain.usecase.RestoreAppointmentUseCase,
    private val observeHistory: de.martin.trainingsplan.domain.usecase.ObserveHistoryUseCase,
    private val observeWarnings: de.martin.trainingsplan.domain.usecase.ObserveWeekWarningsUseCase,
    private val activityRepo: de.martin.trainingsplan.domain.repo.ActivityRepository,
    private val quickActivity: de.martin.trainingsplan.domain.usecase.QuickActivityUseCase,
    private val setWarningStatus: de.martin.trainingsplan.domain.usecase.SetWarningStatusUseCase,
    // M7
    private val swapDays: de.martin.trainingsplan.domain.usecase.SwapDaysUseCase,
    private val deloadShift: de.martin.trainingsplan.domain.usecase.DeloadShiftUseCase,
    private val moveAppointment: de.martin.trainingsplan.domain.usecase.MoveAppointmentUseCase,
) : ViewModel() {

    private val offset = MutableStateFlow(0L)

    /** M7 /PF5620/ Deload vorziehen/verschieben (aktualisiert bei jeder Zustandsänderung). */
    val deloadInfo = MutableStateFlow<de.martin.trainingsplan.domain.usecase.DeloadShiftInfo?>(null)

    private val _events = kotlinx.coroutines.channels.Channel<WeekEvent>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val events: kotlinx.coroutines.flow.Flow<WeekEvent> = _events.receiveAsFlow()

    fun today(): LocalDate = clock.today()

    private fun refreshDeload() = viewModelScope.launch { deloadInfo.value = runCatching { deloadShift.info() }.getOrNull() }

    /** /PF5050/ Zwei Tage tauschen; Warnungen danach im Snackbar. */
    fun swap(a: LocalDate, b: LocalDate) = viewModelScope.launch {
        when (val r = runCatching { swapDays.swap(a, b) }.getOrNull()) {
            is de.martin.trainingsplan.domain.usecase.SwapResult.Ok -> _events.send(WeekEvent.Swapped(r.warnings))
            else -> _events.send(WeekEvent.Invalid)
        }
    }

    fun pullDeloadForward(weekStart: LocalDate) = viewModelScope.launch {
        _events.send(if (runCatching { deloadShift.pullForward(weekStart) }.getOrDefault(false)) WeekEvent.Done else WeekEvent.Invalid)
        refreshDeload()
    }

    fun postponeDeload(weekStart: LocalDate) = viewModelScope.launch {
        _events.send(if (runCatching { deloadShift.postpone(weekStart) }.getOrDefault(false)) WeekEvent.Done else WeekEvent.Invalid)
        refreshDeload()
    }

    fun undoDeloadOverride(weekStart: LocalDate) = viewModelScope.launch {
        runCatching { deloadShift.undo(weekStart) }
        refreshDeload()
    }

    /** /PF5760/ Fremdtermin für ein Datum verschieben (neues Datum/Uhrzeit). */
    fun move(appointmentId: String, date: LocalDate, newDate: LocalDate, startMin: Int, endMin: Int) = viewModelScope.launch {
        _events.send(if (runCatching { moveAppointment(appointmentId, date, newDate, startMin, endMin) }.getOrDefault(false)) WeekEvent.Done else WeekEvent.Invalid)
    }

    private val weekStart = combine(offset, settingsRepo.observe()) { off, settings ->
        val wc = WeekCalc(DayOfWeek.of(settings[SettingsCatalog.firstDayOfWeek].isoDay))
        wc.weekStart(clock.today()).plusWeeks(off)
    }.distinctUntilChanged()

    val state: StateFlow<WeekUiState> = weekStart.flatMapLatest { ws ->
        val m6 = combine(
            observeHistory(ws, ws.plusDays(6)),
            observeWarnings(ws),
            activityRepo.observeTemplates(),
            activityRepo.observeEntries(ws.minusDays(7), ws.minusDays(1)),
        ) { h, w, t, prev -> WeekExtras(h, w, t, prev) }
        // ±7 Tage: verschobene Termine (MOVED) können in diese Woche hinein- bzw. herauszeigen.
        combine(observeContext(ws, ws.plusDays(6)), appointmentRepo.observeFixedAppointments(), appointmentRepo.observeExceptions(ws.minusDays(7), ws.plusDays(13)), m6) { ctx, appointments, exceptions, x ->
            val today = clock.today()
            val days = ctx.weekCalc.weekDays(ws)
            WeekUiState.Content(
                weekStart = ws,
                weekNumber = ctx.weekCalc.displayWeekNumber(ws),
                programWeek = ctx.weekCalc.programWeek(ws, ctx.programStart),
                isDeload = ctx.isDeload(ws),
                rows = days.map { d ->
                    WeekDayRow(
                        date = d,
                        effective = ctx.effective(d),
                        isToday = d == today,
                        editable = !d.isBefore(today),
                        appointments = appointments.filter { it.occursOn(d.dayOfWeek) },
                        suspendedIds = exceptions.filter { it.date == d }.map { it.appointmentId }.toSet(),
                        completion = x.history.firstOrNull { it.date == d }?.completion,
                        activities = x.history.firstOrNull { it.date == d }?.activities.orEmpty(),
                        hasWarning = x.warnings.any { it.date == d },
                        exceptions = exceptions.filter { it.date == d },
                        movedIn = exceptions.filter {
                            it.kind == de.martin.trainingsplan.domain.model.AppointmentExceptionKind.MOVED && it.newDate == d
                        }.mapNotNull { ex -> appointments.firstOrNull { it.id == ex.appointmentId }?.let { it to ex } },
                    )
                },
                isCurrentWeek = !today.isBefore(ws) && !today.isAfter(ws.plusDays(6)),
                warnings = x.warnings,
                templates = x.templates,
                activityTotals = de.martin.trainingsplan.domain.stats.ActivityTotals.of(
                    x.history.flatMap { it.activities }.filter { countActivity(ctx, it) }, x.templates.associateBy { it.id },
                ),
                activityTotalsPrev = de.martin.trainingsplan.domain.stats.ActivityTotals.of(x.previous.filter { countActivity(ctx, it) }, x.templates.associateBy { it.id }),
                activitiesEnabled = ctx.settings[SettingsCatalog.activitiesEnabled],
            ) as WeekUiState
        }
    }.onEach { refreshDeload() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeekUiState.Loading)

    private data class WeekExtras(
        val history: List<de.martin.trainingsplan.domain.usecase.HistoryDay>,
        val warnings: List<de.martin.trainingsplan.domain.usecase.WarningView>,
        val templates: List<de.martin.trainingsplan.domain.model.ActivityTemplate>,
        val previous: List<de.martin.trainingsplan.domain.model.ActivityEntry>,
    )

    /** /LE990/ Fremdeinheiten aus Deload-Wochen zählen in der Wochenübersicht nur, wenn eingeschaltet. */
    private fun countActivity(ctx: de.martin.trainingsplan.domain.plan.PlanContext, e: de.martin.trainingsplan.domain.model.ActivityEntry): Boolean =
        ctx.settings[SettingsCatalog.activitiesCountInDeload] || !ctx.isDeload(e.date)

    /** /LB370/ Schnellaktion „Heute: Fremdeinheit" auch in Woche. */
    fun quick(templateId: String) = viewModelScope.launch { runCatching { quickActivity(templateId) } }

    fun setWarning(w: de.martin.trainingsplan.domain.usecase.WarningView, st: de.martin.trainingsplan.domain.model.WarningStatus) =
        viewModelScope.launch { runCatching { setWarningStatus(w, st) } }

    fun previousWeek() = offset.update { it - 1 }
    fun nextWeek() = offset.update { it + 1 }
    fun currentWeek() { offset.value = 0 }

    fun setDayType(date: LocalDate, type: DayType) = viewModelScope.launch { runCatching { setManualDayType(date, type) } }
    /** Rückgängig: manuelle Anpassung bzw. Tausch (beide Tage, /PF5050/). */
    fun undo(date: LocalDate) = viewModelScope.launch {
        runCatching { if (!undoManualAdjustment(date)) swapDays.undo(date) }
    }

    /** /LF160/ /PF5760/ Fremdtermin für ein Datum aussetzen bzw. wieder einsetzen. */
    fun setSuspended(appointmentId: String, date: LocalDate, suspended: Boolean) = viewModelScope.launch {
        runCatching { if (suspended) suspendAppointment(appointmentId, date) else restoreAppointment(appointmentId, date) }
    }
}
