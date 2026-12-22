package de.martin.trainingsplan.feature.ladder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.ladder.LadderEngine
import de.martin.trainingsplan.domain.ladder.ReductionResult
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.ReductionApply
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.LadderComparison
import de.martin.trainingsplan.domain.usecase.LadderUseCases
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.feature.gtg.RepsDialog
import de.martin.trainingsplan.feature.session.AbortDialog
import de.martin.trainingsplan.feature.session.KeepScreenOn
import de.martin.trainingsplan.feature.session.RirDialog
import de.martin.trainingsplan.feature.session.TimerReadout
import de.martin.trainingsplan.feature.session.rememberElapsed
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.optionLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LadderUi(
    val block: ProgramBlock.Ladder,
    val session: LadderSession?,
    val settings: Settings,
    val order: LadderOrder,
    val pendingRestSec: Int?,
) {
    val phase: LadderEngine.Phase
        get() = session?.let {
            val p = LadderEngine.phase(it)
            if (p == LadderEngine.Phase.READY && it.status == SessionStatus.RUNNING) LadderEngine.Phase.RUNNING else p
        } ?: LadderEngine.Phase.READY
}

/** /PF6250/ Zustand **Leitern** (aus der DB rekonstruiert, /PF3060/). */
@HiltViewModel
class LadderViewModel @Inject constructor(
    clock: AppClock,
    private val ladders: LadderUseCases,
    private val observeContext: ObservePlanContextUseCase,
    private val sessions: SessionRepository,
    val timers: TimerController,
) : ViewModel() {
    private val date = clock.today()
    private val block = MutableStateFlow<ProgramBlock.Ladder?>(null)
    private val order = MutableStateFlow<LadderOrder?>(null)
    private val pendingRest = MutableStateFlow<Int?>(null)
    val comparison = MutableStateFlow<LadderComparison?>(null)
    val shockFirstHint = MutableStateFlow(false)
    /** Folgen direkt auf die Leitern die Split Squats? Nur dann wird verkettet. */
    val bssFollows = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            val ctx = observeContext.snapshot(date, date)
            val s = ctx.settings
            val program = ctx.program(date)
            bssFollows.value = program.blocks.getOrNull(program.blocks.indexOfFirst { it is ProgramBlock.Ladder } + 1) is ProgramBlock.Bss
            block.value = program.startable.filterIsInstance<ProgramBlock.Ladder>().firstOrNull()
                ?: ProgramBlock.Ladder(
                    LadderEngine.ladderCount(s, program.factors.ladderCountPct), s[SettingsCatalog.ladderPushTopRung],
                    s.ladderPullTopRungEffective, s[SettingsCatalog.ladderOrder], ItemStatus.OPEN,
                )
            comparison.value = runCatching { ladders.comparison(ctx.weekCalc.weekStart(date)) }.getOrNull()
            val shockPlanned = program.blocks.any { it is ProgramBlock.Shock && it.status == ItemStatus.OPEN }
            val shockDone = sessions.observeShock(date).first().any { it.sets.isNotEmpty() }
            val shockBefore = program.blocks.indexOfFirst { it is ProgramBlock.Shock } < program.blocks.indexOfFirst { it is ProgramBlock.Ladder }
            shockFirstHint.value = shockPlanned && !shockDone && shockBefore
        }
    }

    val state: StateFlow<LadderUi?> = combine(block, order, pendingRest, ladders.observe(date), observeContext(date, date)) { b, o, p, list, ctx ->
        if (b == null) return@combine null
        val session = list.firstOrNull { it.status == SessionStatus.RUNNING } ?: list.firstOrNull()
        LadderUi(b, session, ctx.settings, o ?: session?.orderMode ?: b.order, p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setOrder(o: LadderOrder) { order.value = o }

    fun start() = viewModelScope.launch {
        val s = state.value ?: return@launch
        if (s.session?.status == SessionStatus.RUNNING) return@launch
        ladders.start(date, s.block, s.order)
    }

    fun rungDone(reps: Int? = null) = viewModelScope.launch {
        val s = state.value ?: return@launch
        val session = s.session ?: return@launch
        timers.cancel(TimerKind.LADDER_REST)
        val r = ladders.completeRung(session, reps) ?: return@launch
        handleRest(r.restSec, session.id, s.settings)
    }

    private suspend fun handleRest(restSec: Int?, sessionId: String, settings: Settings) {
        if (restSec == null) return
        if (settings[SettingsCatalog.ladderRestAutoStart]) timers.start(TimerKind.LADDER_REST, sessionId, restSec * 1000L)
        else pendingRest.value = restSec
    }

    fun startPendingRest() = viewModelScope.launch {
        val s = state.value ?: return@launch
        val sec = pendingRest.value ?: return@launch
        pendingRest.value = null
        s.session?.let { timers.start(TimerKind.LADDER_REST, it.id, sec * 1000L) }
    }

    fun skipRest() = viewModelScope.launch {
        pendingRest.value = null
        timers.cancel(TimerKind.LADDER_REST)
    }

    /** Ergebnis für die Folgeabfrage „saubere Wdh." (Sprosse > newTop). */
    suspend fun reduce(applyToRest: Boolean): ReductionResult? {
        val s = state.value ?: return null
        return ladders.reduce(s.session ?: return null, applyToRest)
    }

    fun endEarly(newTop: Int, reps: Int) = viewModelScope.launch {
        val s = state.value ?: return@launch
        val session = s.session ?: return@launch
        val r = ladders.endLadderEarly(session, newTop, reps) ?: return@launch
        handleRest(r.restSec, session.id, s.settings)
    }

    fun finish(rir: Int?) = viewModelScope.launch {
        timers.cancel(TimerKind.LADDER_REST)
        state.value?.session?.let { ladders.finish(it, rir) }
    }

    fun abort() = viewModelScope.launch {
        timers.cancel(TimerKind.LADDER_REST)
        state.value?.session?.let { ladders.abort(it) }
    }
}

/**
 * /PF6250/ Screen **Leitern**: Bewegung + Stufe, „Leiter 2 von 5 · Sprosse 3 von 5", Fortschrittsbalken, Taste
 * „Sprosse erledigt (3 Wdh.)", wachsender Pausentimer, „Oberste Sprosse reduzieren" (nach /LE460/), Reihenfolge vor
 * Start, Vorwochenvergleich. Erfüllt /LB050/, /LF320/–/LF355/, /LF380/.
 */
@Composable
fun LadderScreen(onBack: () -> Unit, chain: Boolean, onNext: () -> Unit, vm: LadderViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val cmp by vm.comparison.collectAsStateWithLifecycle()
    val shockFirst by vm.shockFirstHint.collectAsStateWithLifecycle()
    val timerStates by vm.timers.states.collectAsStateWithLifecycle()
    val now = rememberElapsed(vm.timers::nowElapsed)
    val scope = rememberCoroutineScope()
    var abort by rememberSaveable { mutableStateOf(false) }
    var reduceDialog by rememberSaveable { mutableStateOf(false) }
    var lessDialog by rememberSaveable { mutableStateOf(false) }
    var cleanRepsFor by rememberSaveable { mutableStateOf<Pair<Int, Int>?>(null) } // newTop, prefill
    var rir by rememberSaveable { mutableStateOf(false) }

    val bssFollows by vm.bssFollows.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_ladder), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.LADDER)
        }
    }) { padding ->
        val s = ui ?: return@Scaffold
        KeepScreenOn(s.settings[SettingsCatalog.uiKeepScreenOn] && s.phase == LadderEngine.Phase.RUNNING)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (s.phase) {
                LadderEngine.Phase.READY -> {
                    if (shockFirst) Text(stringResource(R.string.ladder_shock_first), color = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.ladder_ready, s.block.ladderCount, s.block.pushTopRung, s.block.pullTopRung))
                    Text(stringResource(R.string.ladder_order), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LadderOrder.entries.forEach { o ->
                            FilterChip(selected = s.order == o, onClick = { vm.setOrder(o) }, label = { Text(optionLabel(o)) })
                        }
                    }
                    BigActionButton(stringResource(R.string.action_start), onClick = vm::start)
                }
                LadderEngine.Phase.RUNNING -> {
                    val session = s.session!!
                    val pos = LadderEngine.current(session)!!
                    val mvLabel = stringResource(if (pos.movement.movement == Movement.PUSH) R.string.movement_push else R.string.movement_pull)
                    Text(mvLabel, style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.ladder_position, pos.ladder.ladderIndex, pos.movement.laddersPlanned, pos.rung, pos.ladder.topRungTarget),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    LinearProgressIndicator(
                        progress = { LadderEngine.doneRungs(session).toFloat() / LadderEngine.totalRungs(session).coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val rest = timerStates.firstOrNull { it.kind == TimerKind.LADDER_REST && it.isActive && it.refId == session.id }
                    if (rest != null && (rest.remainingMs(now) ?: 0) > 0) {
                        TimerReadout(rest, now, label = stringResource(R.string.rest_remaining, ""))
                        TextButton(onClick = vm::skipRest) { Text(stringResource(R.string.action_skip_rest)) }
                    } else if (s.pendingRestSec != null) {
                        BigActionButton(stringResource(R.string.action_start_rest), onClick = vm::startPendingRest, outlined = true)
                    }
                    BigActionButton(stringResource(R.string.ladder_rung_done, pos.repsTarget), onClick = { vm.rungDone() })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { lessDialog = true }) { Text(stringResource(R.string.ladder_less)) }
                        TextButton(onClick = { reduceDialog = true }) { Text(stringResource(R.string.ladder_reduce)) }
                    }
                }
                LadderEngine.Phase.SESSION_DONE -> {
                    Summary(s.session!!)
                    BigActionButton(stringResource(R.string.session_done), onClick = {
                        if (s.settings[SettingsCatalog.rirAsk]) rir = true else vm.finish(null)
                    })
                }
                LadderEngine.Phase.COMPLETED, LadderEngine.Phase.ABORTED -> {
                    s.session?.let { Summary(it) }
                    if (chain && bssFollows) BigActionButton(stringResource(R.string.action_next_bss), onClick = onNext)
                    BigActionButton(stringResource(R.string.action_to_today), onClick = onBack, outlined = chain && bssFollows)
                }
            }
            Comparison(cmp, s.session)
            if (s.session?.status == SessionStatus.RUNNING) TextButton(onClick = { abort = true }) { Text(stringResource(R.string.session_abort)) }
        }

        if (reduceDialog) {
            val session = s.session
            val pos = session?.let { LadderEngine.current(it) }
            if (pos == null) {
                reduceDialog = false
            } else {
                val res = LadderEngine.reduce(pos.ladder.topRungTarget, pos.rung)
                val mode = s.settings[SettingsCatalog.ladderReductionApply]
                fun apply(toRest: Boolean) {
                    reduceDialog = false
                    scope.launch {
                        val r = vm.reduce(toRest)
                        if (r != null && r.endsLadder) cleanRepsFor = r.newTop to r.prefillReps
                    }
                }
                AlertDialog(
                    onDismissRequest = { reduceDialog = false },
                    title = { Text(stringResource(R.string.ladder_reduce_title)) },
                    text = {
                        Column {
                            Text(stringResource(R.string.ladder_reduce_text, res.newTop))
                            if (mode == ReductionApply.ASK) Text(stringResource(R.string.ladder_reduce_apply))
                        }
                    },
                    confirmButton = {
                        Column {
                            when (mode) {
                                ReductionApply.ASK -> {
                                    TextButton(onClick = { apply(true) }) { Text(stringResource(R.string.ladder_reduce_apply_yes)) }
                                    TextButton(onClick = { apply(false) }) { Text(stringResource(R.string.ladder_reduce_apply_no)) }
                                }
                                ReductionApply.ALWAYS -> TextButton(onClick = { apply(true) }) { Text(stringResource(R.string.action_apply)) }
                                ReductionApply.NEVER -> TextButton(onClick = { apply(false) }) { Text(stringResource(R.string.action_apply)) }
                            }
                        }
                    },
                    dismissButton = { TextButton(onClick = { reduceDialog = false }) { Text(stringResource(R.string.action_cancel)) } },
                )
            }
        }
        if (lessDialog) {
            val pos = s.session?.let { LadderEngine.current(it) }
            RepsDialog(initial = maxOf(0, (pos?.rung ?: 1) - 1), onConfirm = { vm.rungDone(it); lessDialog = false }, onDismiss = { lessDialog = false })
        }
        cleanRepsFor?.let { (newTop, prefill) ->
            RepsDialog(initial = prefill, onConfirm = { vm.endEarly(newTop, it); cleanRepsFor = null }, onDismiss = { vm.endEarly(newTop, prefill); cleanRepsFor = null })
        }
    }
    if (abort) AbortDialog(onConfirm = { vm.abort(); abort = false }, onDismiss = { abort = false })
    if (rir) RirDialog { vm.finish(it); rir = false }
}

@Composable
private fun Summary(session: LadderSession) {
    SectionCard(null) {
        session.movements.forEach { m ->
            val label = stringResource(if (m.movement == Movement.PUSH) R.string.movement_push else R.string.movement_pull)
            Text(stringResource(R.string.ladder_summary, label, LadderEngine.repsOf(m)))
        }
    }
}

/** /PF5440/ Vorwochenvergleich (eingeklappt als Karte). */
@Composable
private fun Comparison(cmp: LadderComparison?, current: LadderSession?) {
    SectionCard(cmp?.let { stringResource(R.string.ladder_prev, Formats.date(it.date)) }) {
        if (cmp == null) {
            Text(stringResource(R.string.ladder_prev_none), style = MaterialTheme.typography.bodySmall)
            return@SectionCard
        }
        cmp.movements.forEach { m ->
            val label = stringResource(if (m.movement == Movement.PUSH) R.string.movement_push else R.string.movement_pull)
            Text(stringResource(R.string.ladder_prev_row, label, m.reps, m.ladders, m.topReached), style = MaterialTheme.typography.bodySmall)
            val cur = current?.movements?.firstOrNull { it.movement == m.movement }
            if (cur != null && (cur.stageId != m.stageId || cur.pullVariant != m.pullVariant)) {
                Text(stringResource(R.string.ladder_prev_other_stage), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
