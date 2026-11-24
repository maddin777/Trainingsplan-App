package de.martin.trainingsplan.feature.gtg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.settings.AskReps
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.DeleteGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.GtgDayOverview
import de.martin.trainingsplan.domain.usecase.LogGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.ObserveGtgDayUseCase
import de.martin.trainingsplan.domain.usecase.SkipGtgTodayUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** /PF6230/ Zustand **Verteilte Sätze**. */
sealed interface GtgUiState {
    data object Loading : GtgUiState
    data class Content(val overview: GtgDayOverview, val zone: ZoneId, val askReps: Boolean) : GtgUiState
}

/**
 * /PF6230/ Verteilte Sätze: Abhaken (1 Tipp), abweichende Wdh. (langer Druck bzw. /LE350/ = immer),
 * Rückgängig (Snackbar 5 s und je Satz „löschen"), Mindestabstand-Countdown, „Heute auslassen".
 * Erfüllt /LB030/, /LF250/, /LF260/, /LF290/, /LF310/.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GtgViewModel @Inject constructor(
    private val clock: AppClock,
    observeGtgDay: ObserveGtgDayUseCase,
    private val logGtgSet: LogGtgSetUseCase,
    private val deleteGtgSet: DeleteGtgSetUseCase,
    private val skipGtgToday: SkipGtgTodayUseCase,
    techCheckUseCase: de.martin.trainingsplan.domain.usecase.TechCheckUseCase,
) : ViewModel() {

    /** M7 /PF5360/ Technik-Check nach dem Abhaken bzw. manuell. */
    val techCheck = TechCheckState(techCheckUseCase, viewModelScope)

    /** Sekundentakt aus der AppClock für Countdown und Tageswechsel (/PF2080/). */
    val now: StateFlow<Instant> = flow {
        while (true) {
            emit(clock.now())
            delay(1_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.now())

    val state: StateFlow<GtgUiState> = now.map { clock.today() }.distinctUntilChanged().flatMapLatest { date ->
        observeGtgDay(date).map { o ->
            GtgUiState.Content(o, clock.zone(), o.settings[SettingsCatalog.gtgAskReps] == AskReps.ALWAYS) as GtgUiState
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GtgUiState.Loading)

    private val _events = Channel<GtgEvent>(Channel.BUFFERED)
    val events: Flow<GtgEvent> = _events.receiveAsFlow()

    fun log(exerciseId: String, reps: Int? = null) = viewModelScope.launch {
        val r = runCatching { logGtgSet(exerciseId, reps) }.getOrNull()
        _events.send(if (r == null) GtgEvent.SaveFailed else GtgEvent.Logged(r))
        if (r != null) techCheck.afterLogged(exerciseId)
    }

    fun delete(setId: String) = viewModelScope.launch { runCatching { deleteGtgSet(setId) } }

    fun setSkipped(exerciseId: String, skipped: Boolean) = viewModelScope.launch { runCatching { skipGtgToday(exerciseId, skipped) } }
}
