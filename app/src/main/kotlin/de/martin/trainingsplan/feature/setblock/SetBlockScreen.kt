package de.martin.trainingsplan.feature.setblock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.SetBlockUseCases
import de.martin.trainingsplan.feature.session.KeepScreenOn
import de.martin.trainingsplan.feature.session.TimerReadout
import de.martin.trainingsplan.feature.session.rememberElapsed
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.nav.SetBlockRoute
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class SetBlockUi(val block: ProgramBlock.SetBlock, val name: String?, val done: Int, val keepScreenOn: Boolean)

@HiltViewModel
class SetBlockViewModel @Inject constructor(
    savedState: SavedStateHandle,
    clock: AppClock,
    observeContext: ObservePlanContextUseCase,
    exerciseRepo: ExerciseRepository,
    private val sets: SetBlockUseCases,
    val timers: TimerController,
) : ViewModel() {
    private val date = clock.today()
    private val itemKey = savedState.toRoute<SetBlockRoute>().itemKey
    private val mutex = Mutex()

    val state: StateFlow<SetBlockUi?> = combine(
        observeContext(date, date),
        exerciseRepo.observeExercises(),
        sets.observe(date, itemKey),
    ) { ctx, ex, logs ->
        val block = ctx.program(date).startable.filterIsInstance<ProgramBlock.SetBlock>().firstOrNull { it.itemKey == itemKey }
        block?.let { b ->
            SetBlockUi(b, ex.firstOrNull { it.id == b.exerciseId }?.name, logs.size, ctx.settings[SettingsCatalog.uiKeepScreenOn])
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun logSet() = viewModelScope.launch {
        mutex.withLock {
            val s = state.value ?: return@withLock
            val done = sets.logSet(date, s.block) ?: return@withLock
            if (done < s.block.sets && s.block.restSec > 0) {
                timers.start(TimerKind.SET_REST, itemKey, s.block.restSec * 1000L)
            } else {
                timers.cancel(TimerKind.SET_REST)
            }
        }
    }

    fun undo() = viewModelScope.launch {
        mutex.withLock {
            timers.cancel(TimerKind.SET_REST)
            sets.undoLast(date, itemKey)
        }
    }

    fun skipRest() = viewModelScope.launch { timers.cancel(TimerKind.SET_REST) }
}

/** Freier Satzblock: Satz für Satz abhaken, dazwischen läuft die Pause herunter. */
@Composable
fun SetBlockScreen(onBack: () -> Unit, vm: SetBlockViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val timerStates by vm.timers.states.collectAsStateWithLifecycle()
    val now = rememberElapsed(vm.timers::nowElapsed)

    Scaffold(topBar = { AppTopBar(ui?.name?.let { builtinText(it) } ?: stringResource(R.string.block_sets), onBack) }) { padding ->
        val s = ui ?: return@Scaffold
        val b = s.block
        val rest = timerStates.firstOrNull { it.kind == TimerKind.SET_REST && it.refId == b.itemKey && it.isActive }
        KeepScreenOn(s.keepScreenOn && s.done < b.sets)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.block_sets_detail, b.sets, b.reps, b.restSec), style = MaterialTheme.typography.titleMedium)
            if (s.done >= b.sets) {
                Text(stringResource(R.string.status_done), style = MaterialTheme.typography.headlineMedium)
                BigActionButton(stringResource(R.string.action_to_today), onClick = onBack)
            } else {
                Text(stringResource(R.string.setblock_progress, s.done + 1, b.sets, b.reps), style = MaterialTheme.typography.headlineMedium)
                if (rest != null) {
                    TimerReadout(rest, now, label = stringResource(R.string.timer_set_rest_label))
                    BigActionButton(stringResource(R.string.action_skip_rest), onClick = { vm.skipRest() }, outlined = true)
                }
                BigActionButton(stringResource(R.string.setblock_set_done), onClick = { vm.logSet() })
            }
            if (s.done > 0) TextButton(onClick = { vm.undo() }) { Text(stringResource(R.string.setblock_undo)) }
        }
    }
}
