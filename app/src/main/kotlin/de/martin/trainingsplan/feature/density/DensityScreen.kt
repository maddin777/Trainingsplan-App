package de.martin.trainingsplan.feature.density

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.density.DensityComparison
import de.martin.trainingsplan.domain.density.DensityEngine
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.DensitySet
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.plan.VolumeFactors
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.AdjustBlockUseCase
import de.martin.trainingsplan.domain.usecase.DensityUseCases
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.feature.session.AbortDialog
import de.martin.trainingsplan.feature.session.KeepScreenOn
import de.martin.trainingsplan.feature.session.RirDialog
import de.martin.trainingsplan.feature.session.TapArea
import de.martin.trainingsplan.feature.session.TimerReadout
import de.martin.trainingsplan.feature.session.rememberElapsed
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.ValueStepper
import de.martin.trainingsplan.ui.components.builtinText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class DensityUi(
    /** Gespeicherter Block (gestartet) oder Entwurf („bereit"). */
    val block: DensityBlock,
    val started: Boolean,
    val timer: TimerState?,
    val prev: DensityBlock?,
    val options: List<Exercise>,
    val settings: Settings,
) {
    val comparable: Boolean get() = prev != null && DensityComparison.comparable(prev, block)
}

/** /PF6270/ /PF5470/ Zustand **Dichteblock** (IDLE → RUNNING ⇄ PAUSED → FINISHED). */
@HiltViewModel
class DensityViewModel @Inject constructor(
    clock: AppClock,
    private val density: DensityUseCases,
    private val observeContext: ObservePlanContextUseCase,
    exerciseRepo: ExerciseRepository,
    val timers: TimerController,
    private val adjustBlock: AdjustBlockUseCase,
) : ViewModel() {
    private val date = clock.today()
    private val draft = MutableStateFlow<DensityBlock?>(null)
    private val prev = MutableStateFlow<DensityBlock?>(null)
    private val mutex = Mutex()
    private var finishedAtElapsed: Long? = null
    private var finishedBlockId: String? = null
    private val _events = Channel<String>(Channel.BUFFERED)
    /** Satz-ID des zuletzt gezählten Satzes (Rückgängig-Snackbar 5 s). */
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val ctx = observeContext.snapshot(date, date)
            val program = ctx.program(date)
            val b = program.startable.filterIsInstance<ProgramBlock.Density>().firstOrNull()
            val exId = b?.exerciseId ?: "ex-bss"
            val minutes = b?.durationMin ?: VolumeFactors.scale(ctx.settings[SettingsCatalog.densityDurationMin], program.factors.densityDurationPct)
            prepare(exId, minutes)
        }
        // Ende erkennen (Dienst markiert FINISHED; ohne Dienst über die Restzeit).
        viewModelScope.launch {
            while (true) {
                delay(500)
                val s = state.value ?: continue
                if (!s.started || s.block.status != SessionStatus.RUNNING) continue
                val t = s.timer ?: continue
                val e = timers.nowElapsed()
                val ended = t.state == TimerRunState.FINISHED || (t.state == TimerRunState.RUNNING && (t.remainingMs(e) ?: 1) <= 0)
                if (ended) {
                    if (finishedAtElapsed == null) finishedAtElapsed = e
                    if (t.state == TimerRunState.RUNNING) timers.markFinished(TimerKind.DENSITY)
                    if (e - (finishedAtElapsed ?: e) > DensityEngine.AFTER_END_MS && finishedBlockId != s.block.id) {
                        finishedBlockId = s.block.id
                        mutex.withLock { density.finish(s.block, s.block.durationPlannedS) }
                    }
                }
            }
        }
    }

    private suspend fun prepare(exerciseId: String, minutes: Int) {
        val d = density.prepare(date, exerciseId, minutes) ?: return
        draft.value = d
        prev.value = density.previous(d)
    }

    val state: StateFlow<DensityUi?> = combine(
        draft, prev, density.observe(date), timers.states,
        combine(exerciseRepo.observeExercises(), observeContext(date, date)) { e, c -> e to c.settings },
    ) { d, p, blocks, timerStates, (exercises, settings) ->
        val saved = blocks.firstOrNull { it.startedAt != null && it.status == SessionStatus.RUNNING } ?: blocks.firstOrNull { it.startedAt != null }
        val block = saved ?: d ?: return@combine null
        DensityUi(
            block = block,
            started = saved != null,
            timer = timerStates.firstOrNull { it.kind == TimerKind.DENSITY && it.refId == block.id },
            prev = p,
            options = exercises.filter { it.densityCapable && it.active },
            settings = settings,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun selectExercise(id: String) = viewModelScope.launch {
        val d = draft.value ?: return@launch
        // Gilt für heute: auch „Heute", Verlauf und Widget zeigen die gewählte Übung.
        adjustBlock.replaceExercise(date, ItemKeys.DENSITY, id)
        prepare(id, d.durationPlannedS / 60)
    }

    fun setSetSize(v: Int) {
        draft.value = draft.value?.copy(setSize = v.coerceIn(1, 30))
    }

    fun start() = viewModelScope.launch {
        val d = draft.value ?: return@launch
        if (state.value?.started == true && state.value?.block?.status == SessionStatus.RUNNING) return@launch
        finishedAtElapsed = null
        val b = density.start(d.copy(id = de.martin.trainingsplan.domain.usecase.Ids.newId()))
        timers.start(TimerKind.DENSITY, b.id, b.durationPlannedS * 1000L)
    }

    fun tap() = viewModelScope.launch {
        mutex.withLock {
            val s = state.value ?: return@withLock
            if (!s.started) return@withLock
            val t = s.timer
            val e = timers.nowElapsed()
            val dur = s.block.durationPlannedS * 1000L
            val phase = when (t?.state) {
                TimerRunState.RUNNING -> DensityEngine.Phase.RUNNING
                TimerRunState.PAUSED -> DensityEngine.Phase.PAUSED
                TimerRunState.FINISHED -> DensityEngine.Phase.FINISHED
                else -> DensityEngine.Phase.IDLE
            }
            val elapsed = if (phase == DensityEngine.Phase.FINISHED) dur + (e - (finishedAtElapsed ?: e)) else t?.elapsedMs(e) ?: 0
            val result = DensityEngine.tap(phase, elapsed, dur)
            if (result == DensityEngine.TapResult.IGNORED_PAUSED) {
                _events.send(PAUSED_EVENT)
                return@withLock
            }
            val set = density.addSet(s.block, elapsed, result)
            if (set != null && set.counts) _events.send(set.id)
        }
    }

    fun undo(setId: String) = viewModelScope.launch { mutex.withLock { state.value?.block?.let { density.undo(it, setId) } } }
    fun toggleCounts(set: DensitySet) = viewModelScope.launch { mutex.withLock { state.value?.block?.let { density.setCounts(it, set.id, !set.counts) } } }
    fun pause() = viewModelScope.launch { timers.pause(TimerKind.DENSITY) }
    fun resume() = viewModelScope.launch { timers.resume(TimerKind.DENSITY) }

    fun finishNow() = viewModelScope.launch {
        val s = state.value ?: return@launch
        val elapsed = s.timer?.elapsedMs(timers.nowElapsed()) ?: 0
        timers.cancel(TimerKind.DENSITY)
        mutex.withLock { density.finish(s.block, (elapsed / 1000).toInt()) }
    }

    fun abort() = viewModelScope.launch {
        val s = state.value ?: return@launch
        val elapsed = s.timer?.elapsedMs(timers.nowElapsed())
        timers.cancel(TimerKind.DENSITY)
        density.abort(s.block, elapsed?.let { (it / 1000).toInt() })
    }

    fun saveRir(rir: Int?) = viewModelScope.launch { state.value?.block?.let { density.saveRir(it, rir) } }

    companion object {
        const val PAUSED_EVENT = "paused"
    }
}

/**
 * /PF6270/ Screen **Dichteblock**: Restzeit riesig oben, Start/Pause/Abbruch, riesige Tippfläche als Satzzähler mit
 * gültigen Sätzen, Satzgröße, Vorwochenwert und Differenz; Satzliste mit „zählt nicht"; Rückgängig-Snackbar.
 * Erfüllt /LB070/, /LF360/–/LF368/.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DensityScreen(onBack: () -> Unit, vm: DensityViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val now = rememberElapsed(vm.timers::nowElapsed)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var abort by rememberSaveable { mutableStateOf(false) }
    var rir by rememberSaveable { mutableStateOf(false) }
    var showSets by rememberSaveable { mutableStateOf(false) }
    val undoLabel = stringResource(R.string.action_undo)
    val counted = stringResource(R.string.density_set_counted)
    val pausedHint = stringResource(R.string.density_paused_hint)

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            scope.launch {
                if (e == DensityViewModel.PAUSED_EVENT) {
                    snackbar.showSnackbar(pausedHint)
                } else {
                    val r = snackbar.showSnackbar(counted, undoLabel, duration = androidx.compose.material3.SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) vm.undo(e)
                }
            }
        }
    }

    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_density), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.DENSITY)
        }
    }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        val s = ui ?: return@Scaffold
        val b = s.block
        val running = s.started && b.status == SessionStatus.RUNNING
        KeepScreenOn(s.settings[SettingsCatalog.uiKeepScreenOn] && running)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val exName = builtinText(s.options.firstOrNull { it.id == b.exerciseId }?.name)
            Text(exName, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(if (b.perSide) R.string.density_set_size_side else R.string.density_set_size, b.setSize))
            if (s.settings[SettingsCatalog.densityShowPrevWeek]) {
                val p = s.prev
                when {
                    p == null -> Unit
                    s.comparable -> {
                        Text(stringResource(R.string.density_prev, p.validSets, p.setSize, p.durationPlannedS / 60))
                        if (s.started) Text(stringResource(R.string.density_diff, b.validSets - (b.prevValidSets ?: p.validSets)), style = MaterialTheme.typography.titleMedium)
                    }
                    else -> Text(stringResource(R.string.density_not_comparable), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!s.started) {
                // bereit: Übung/Satzgröße änderbar (/PF5460/)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.options.forEach { e ->
                        FilterChip(selected = e.id == b.exerciseId, onClick = { vm.selectExercise(e.id) }, label = { Text(builtinText(e.name)) })
                    }
                }
                ValueStepper(
                    stringResource(R.string.exercise_set_size), b.setSize.toString(), b.setSize > 1, b.setSize < 30,
                    { vm.setSetSize(b.setSize - 1) }, { vm.setSetSize(b.setSize + 1) },
                )
                Text(stringResource(R.string.density_duration, b.durationPlannedS / 60))
                BigActionButton(stringResource(R.string.action_start), onClick = vm::start)
            } else if (running) {
                TimerReadout(s.timer, now)
                // M8 /PF5490/ Tempo-Variante: Signale kommen aus dem Timer-Dienst, hier nur die aktuelle Phase.
                if (b.tempoEnabled) {
                    val p = de.martin.trainingsplan.domain.density.TempoCycle.Params(
                        s.settings[SettingsCatalog.densityTempoDownSec], s.settings[SettingsCatalog.densityTempoPauseSec],
                    )
                    Text(stringResource(R.string.density_tempo_active, p.downSec, p.pauseSec), style = MaterialTheme.typography.bodySmall)
                    val t = s.timer
                    if (t != null && t.state == TimerRunState.RUNNING) {
                        val phase = de.martin.trainingsplan.domain.density.TempoCycle.phaseAt(t.elapsedMs(now), p)
                        Text(
                            stringResource(
                                when (phase) {
                                    de.martin.trainingsplan.domain.density.TempoCue.DOWN -> R.string.density_tempo_down
                                    de.martin.trainingsplan.domain.density.TempoCue.BOTTOM -> R.string.density_tempo_bottom
                                    de.martin.trainingsplan.domain.density.TempoCue.UP -> R.string.density_tempo_up
                                },
                            ),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.timer?.state == TimerRunState.PAUSED) {
                        OutlinedButton(onClick = vm::resume) { Text(stringResource(R.string.density_resume)) }
                    } else {
                        OutlinedButton(onClick = vm::pause) { Text(stringResource(R.string.density_pause)) }
                    }
                    OutlinedButton(onClick = vm::finishNow) { Text(stringResource(R.string.density_finish_early)) }
                }
                TapArea(
                    text = b.validSets.toString(),
                    a11y = stringResource(R.string.density_tap_a11y, b.validSets),
                    sub = stringResource(R.string.density_tap),
                    onTap = vm::tap,
                )
            } else {
                Text(stringResource(R.string.density_end, b.validSets), style = MaterialTheme.typography.headlineSmall)
                if (b.rir == null && s.settings[SettingsCatalog.rirAsk] && b.status == SessionStatus.COMPLETED) {
                    BigActionButton(stringResource(R.string.rir_title), onClick = { rir = true }, outlined = true)
                }
                BigActionButton(stringResource(R.string.action_to_today), onClick = onBack)
            }
            if (s.started) {
                TextButton(onClick = { showSets = !showSets }) { Text(stringResource(R.string.density_sets) + " (" + b.sets.size + ")") }
                if (showSets) {
                    SectionCard(null) {
                        b.sets.forEach { set ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val label = buildString {
                                    append(Formats.countdown(set.elapsedMs / 1000))
                                    if (set.afterEnd) append(" · ")
                                }
                                Text(stringResource(R.string.density_set_row, set.idx, label) + if (set.afterEnd) stringResource(R.string.density_after_end) else "", Modifier.weight(1f))
                                Text(stringResource(if (set.counts) R.string.density_counts else R.string.density_counts_not))
                                Switch(checked = set.counts, onCheckedChange = { vm.toggleCounts(set) })
                            }
                        }
                    }
                }
            }
            if (running) TextButton(onClick = { abort = true }) { Text(stringResource(R.string.session_abort)) }
        }
    }
    if (abort) AbortDialog(onConfirm = { vm.abort(); abort = false }, onDismiss = { abort = false })
    if (rir) RirDialog { vm.saveRir(it); rir = false }
}
