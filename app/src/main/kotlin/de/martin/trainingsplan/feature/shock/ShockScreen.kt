package de.martin.trainingsplan.feature.shock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.shock.ShockEngine
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.DepthJumpInfo
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.ShockUseCases
import de.martin.trainingsplan.domain.usecase.ShockWeekInfo
import de.martin.trainingsplan.feature.session.AbortDialog
import de.martin.trainingsplan.feature.session.KeepScreenOn
import de.martin.trainingsplan.feature.session.RirDialog
import de.martin.trainingsplan.feature.session.TapArea
import de.martin.trainingsplan.feature.session.TimerReadout
import de.martin.trainingsplan.feature.session.rememberElapsed
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.optionLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

data class ShockUi(
    val block: ProgramBlock.Shock,
    val session: ShockSession?,
    val exercises: List<Exercise>,
    val selectedExerciseId: String,
    val reps: Int,
    val restRunning: Boolean,
    val depthJump: DepthJumpInfo?,
    val settings: Settings,
) {
    val phase: ShockEngine.Phase get() = session?.let { ShockEngine.phase(it, restRunning) } ?: ShockEngine.Phase.READY
    val exercise: Exercise? get() = exercises.firstOrNull { it.id == (session?.exerciseId ?: selectedExerciseId) }
}

/** /PF6240/ Zustand **Schockmethode**: bereit → Satz läuft → Pause → fertig (Reserve). */
@HiltViewModel
class ShockViewModel @Inject constructor(
    private val clock: AppClock,
    private val shock: ShockUseCases,
    private val observeContext: ObservePlanContextUseCase,
    exerciseRepo: ExerciseRepository,
    val timers: TimerController,
    private val liveCounter: de.martin.trainingsplan.domain.usecase.ShockLiveCounterUseCase,
    private val adjustBlock: de.martin.trainingsplan.domain.usecase.AdjustBlockUseCase,
) : ViewModel() {
    private val date = clock.today()
    private val block = MutableStateFlow<ProgramBlock.Shock?>(null)
    private val selected = MutableStateFlow<String?>(null)
    private val reps = MutableStateFlow(0)
    private var setStartedAt: Instant? = null
    val weekInfo = MutableStateFlow<ShockWeekInfo?>(null)
    /** Folgt im Tagesprogramm direkt auf den Schock ein Leiter-Block? Nur dann wird verkettet. */
    val laddersFollow = MutableStateFlow(false)
    val shockBeforeLadders = MutableStateFlow(true)

    init {
        viewModelScope.launch {
            val ctx = observeContext.snapshot(date, date)
            val s = ctx.settings
            val blocks = ctx.program(date).blocks
            laddersFollow.value = blocks.getOrNull(blocks.indexOfFirst { it is ProgramBlock.Shock } + 1) is ProgramBlock.Ladder
            val ladderAt = blocks.indexOfFirst { it is ProgramBlock.Ladder }
            shockBeforeLadders.value = ladderAt < 0 || blocks.indexOfFirst { it is ProgramBlock.Shock } < ladderAt
            block.value = ctx.program(date).startable.filterIsInstance<ProgramBlock.Shock>().firstOrNull()
                ?: ProgramBlock.Shock(DEFAULT_SHOCK, s[SettingsCatalog.shockSets], s[SettingsCatalog.shockReps], s[SettingsCatalog.shockRestSec], de.martin.trainingsplan.domain.model.ItemStatus.OPEN)
            weekInfo.value = runCatching { shock.weekInfo(date) }.getOrNull()
            // M7 /PF3060/: Zwischenstand eines laufenden Satzes wiederherstellen
            runCatching {
                val running = shock.observe(date).first().firstOrNull { it.status == SessionStatus.RUNNING }
                running?.let { liveCounter.restore(it) }?.let { reps.value = it }
            }
        }
    }

    val state: StateFlow<ShockUi?> = combine(
        combine(block, selected, reps) { b, sel, r -> Triple(b, sel, r) },
        shock.observe(date),
        exerciseRepo.observeExercises(),
        timers.states,
        combine(shock.observeDepthJump(), observeContext(date, date)) { d, c -> d to c.settings },
    ) { (b, sel, r), sessions, exercises, timerStates, (depth, settings) ->
        if (b == null) return@combine null
        val session = sessions.firstOrNull { it.status == SessionStatus.RUNNING } ?: sessions.firstOrNull()
        val rest = timerStates.firstOrNull { it.kind == TimerKind.SHOCK_REST && it.refId == session?.id && it.isActive }
        ShockUi(
            block = b,
            session = session,
            exercises = exercises.filter { it.movement == Movement.PLYO && it.active },
            selectedExerciseId = sel ?: b.exerciseId,
            reps = r,
            restRunning = rest != null && (rest.remainingMs(timers.nowElapsed()) ?: 0) > 0,
            depthJump = depth,
            settings = settings,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Gilt für heute: auch „Heute" zeigt die gewählte Übung. */
    fun select(id: String) {
        selected.value = id
        viewModelScope.launch { adjustBlock.replaceExercise(date, de.martin.trainingsplan.domain.model.ItemKeys.SHOCK, id) }
    }

    fun start() = viewModelScope.launch {
        val s = state.value ?: return@launch
        if (s.session?.status == SessionStatus.RUNNING) return@launch
        shock.start(date, s.selectedExerciseId, s.block)
    }

    fun tap() {
        val s = state.value ?: return
        val session = s.session ?: return
        if (s.phase != ShockEngine.Phase.SET && s.phase != ShockEngine.Phase.READY) return
        if (setStartedAt == null) setStartedAt = clock.now()
        val (n, end) = ShockEngine.tap(reps.value, session.repsTarget)
        reps.value = n
        if (end != null) endSet(end) else viewModelScope.launch { runCatching { liveCounter.save(session, n) } }
    }

    fun endSet(by: ShockSetEnd = ShockSetEnd.EXPLOSIVENESS_LOST) = viewModelScope.launch {
        val s = state.value ?: return@launch
        val session = s.session ?: return@launch
        val restActual = session.sets.lastOrNull()?.completedAt?.let { last ->
            setStartedAt?.let { Duration.between(last, it).seconds.toInt() }
        }
        shock.completeSet(session, reps.value, by, restActual)
        reps.value = 0
        setStartedAt = null
        runCatching { liveCounter.clear() }
        // Danach startet der Pausentimer automatisch (/PF5510/), außer nach dem letzten Satz.
        if (session.sets.size + 1 < session.setsPlanned) timers.start(TimerKind.SHOCK_REST, session.id, session.restS * 1000L)
    }

    fun skipRest() = viewModelScope.launch { timers.cancel(TimerKind.SHOCK_REST) }

    fun finish(rir: Int?) = viewModelScope.launch { state.value?.session?.let { shock.finish(it, rir) } }

    fun abort() = viewModelScope.launch {
        timers.cancel(TimerKind.SHOCK_REST)
        state.value?.session?.let { shock.abort(it) }
    }

    fun unlockDepthJump() = viewModelScope.launch { shock.unlockDepthJumpManually() }

    suspend fun rirEnabled(): Boolean = observeContext.snapshot(date, date).settings[SettingsCatalog.rirAsk]

    companion object {
        const val DEFAULT_SHOCK = "ex-jump-squat"
    }
}

/**
 * /PF6240/ Screen **Schockmethode**: Übung + Technikhinweis, „Satz 2 von 5", Zähler, große Taste „Explosivität lässt
 * nach – Satz beenden", Pausentimer, Satzliste, Hinweis „kein Konditionstraining". Erfüllt /LB040/, /LF380/–/LF392/.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShockScreen(onBack: () -> Unit, chain: Boolean, onNext: () -> Unit, vm: ShockViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val week by vm.weekInfo.collectAsStateWithLifecycle()
    val timerStates by vm.timers.states.collectAsStateWithLifecycle()
    val now = rememberElapsed(vm.timers::nowElapsed)
    var abort by rememberSaveable { mutableStateOf(false) }
    var unlockDialog by rememberSaveable { mutableStateOf(false) }
    var rirFor by rememberSaveable { mutableStateOf(false) }
    val laddersFollow by vm.laddersFollow.collectAsStateWithLifecycle()
    val shockBeforeLadders by vm.shockBeforeLadders.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_shock), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.SHOCK)
        }
    }) { padding ->
        val s = ui ?: return@Scaffold
        KeepScreenOn(s.settings[SettingsCatalog.uiKeepScreenOn] && s.phase != ShockEngine.Phase.COMPLETED)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.shock_no_cardio), style = MaterialTheme.typography.bodyMedium)
            week?.let { w ->
                if (w.exceedsLimit) Text(stringResource(R.string.shock_week_limit, w.weeklyCount, w.maxPerWeek), color = MaterialTheme.colorScheme.error)
                if (w.laddersStartedToday && shockBeforeLadders && s.session == null) Text(stringResource(R.string.shock_ladders_first), color = MaterialTheme.colorScheme.error)
            }
            val ex = s.exercise
            SectionCard(builtinText(ex?.name)) {
                Text(techHint(ex, s.settings), style = MaterialTheme.typography.bodyMedium)
            }
            when (s.phase) {
                ShockEngine.Phase.READY -> if (s.session == null) {
                    Text(stringResource(R.string.shock_exercise), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.exercises.forEach { e ->
                            val locked = e.builtinKey == "depth_jump" && s.depthJump?.unlocked != true
                            FilterChip(
                                selected = e.id == s.selectedExerciseId,
                                onClick = { if (!locked) vm.select(e.id) },
                                enabled = !locked,
                                label = { Text(builtinText(e.name) + if (locked) " (" + stringResource(R.string.shock_locked) + ")" else "") },
                            )
                        }
                    }
                    s.depthJump?.takeIf { !it.unlocked }?.let { d ->
                        Text(stringResource(R.string.shock_foundation, d.foundationWeeks, d.requiredWeeks), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { unlockDialog = true }) { Text(stringResource(R.string.shock_unlock)) }
                    }
                    Text(stringResource(R.string.block_shock_detail, builtinText(ex?.name), s.block.sets, s.block.reps))
                    BigActionButton(stringResource(R.string.action_start), onClick = vm::start)
                } else {
                    SetPhase(s, vm)
                }
                ShockEngine.Phase.SET -> SetPhase(s, vm)
                ShockEngine.Phase.REST -> {
                    val rest = timerStates.firstOrNull { it.kind == TimerKind.SHOCK_REST && it.isActive }
                    TimerReadout(rest, now, label = stringResource(R.string.shock_set_of, (s.session?.sets?.size ?: 0) + 1, s.session?.setsPlanned ?: 0))
                    BigActionButton(stringResource(R.string.action_skip_rest), onClick = vm::skipRest, outlined = true)
                }
                ShockEngine.Phase.DONE -> {
                    Text(stringResource(R.string.shock_done, s.session?.sets?.size ?: 0), style = MaterialTheme.typography.titleMedium)
                    BigActionButton(stringResource(R.string.session_done), onClick = {
                        scope.launch { if (vm.rirEnabled()) rirFor = true else vm.finish(null) }
                    })
                }
                ShockEngine.Phase.COMPLETED, ShockEngine.Phase.ABORTED -> {
                    Text(stringResource(R.string.shock_done, s.session?.sets?.size ?: 0), style = MaterialTheme.typography.titleMedium)
                    if (chain && laddersFollow) BigActionButton(stringResource(R.string.action_next_ladders), onClick = onNext)
                    BigActionButton(stringResource(R.string.action_to_today), onClick = onBack, outlined = chain && laddersFollow)
                }
            }
            s.session?.sets?.forEach { set -> Text(stringResource(R.string.shock_set_row, set.idx, set.reps)) }
            if (s.session?.status == SessionStatus.RUNNING) {
                TextButton(onClick = { abort = true }) { Text(stringResource(R.string.session_abort)) }
            }
        }
    }
    if (abort) AbortDialog(onConfirm = { vm.abort(); abort = false }, onDismiss = { abort = false })
    if (rirFor) RirDialog { vm.finish(it); rirFor = false }
    if (unlockDialog) {
        AlertDialog(
            onDismissRequest = { unlockDialog = false },
            title = { Text(stringResource(R.string.shock_unlock_title)) },
            text = { Text(stringResource(R.string.shock_unlock_text)) },
            confirmButton = { TextButton(onClick = { vm.unlockDepthJump(); unlockDialog = false }) { Text(stringResource(R.string.shock_unlock_confirm)) } },
            dismissButton = { TextButton(onClick = { unlockDialog = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun SetPhase(s: ShockUi, vm: ShockViewModel) {
    val session = s.session ?: return
    Text(stringResource(R.string.shock_set_of, session.sets.size + 1, session.setsPlanned), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.shock_target, session.repsTarget))
    TapArea(
        text = s.reps.toString(),
        a11y = stringResource(R.string.shock_counter_a11y, s.reps),
        onTap = vm::tap,
    )
    BigActionButton(stringResource(R.string.shock_explosiveness), onClick = { vm.endSet() })
}

@Composable
private fun techHint(ex: Exercise?, s: Settings): String = when (ex?.builtinKey) {
    "explosive_pushup" -> stringResource(R.string.shock_tech_pushup, optionLabel(s[SettingsCatalog.shockExplosivePushupEasing]))
    "depth_jump" -> stringResource(R.string.shock_tech_depth, s[SettingsCatalog.shockDepthJumpHeightCm])
    else -> stringResource(R.string.shock_tech_jump_squat)
}
