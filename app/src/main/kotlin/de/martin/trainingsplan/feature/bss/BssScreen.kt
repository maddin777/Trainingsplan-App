package de.martin.trainingsplan.feature.bss

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.BssSession
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.Side
import de.martin.trainingsplan.domain.plan.DayProgramBuilder
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.BssUseCases
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.feature.gtg.RepsDialog
import de.martin.trainingsplan.feature.session.AbortDialog
import de.martin.trainingsplan.feature.session.RirDialog
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.SectionCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class BssUi(val setsPerSide: Int, val session: BssSession?, val rirAsk: Boolean)

@HiltViewModel
class BssViewModel @Inject constructor(
    clock: AppClock,
    private val bss: BssUseCases,
    observeContext: ObservePlanContextUseCase,
) : ViewModel() {
    private val date = clock.today()
    private val mutex = Mutex()

    val state: StateFlow<BssUi?> = combine(bss.observe(date), observeContext(date, date)) { list, ctx ->
        val block = ctx.program(date).startable.filterIsInstance<ProgramBlock.Bss>().firstOrNull()
        val session = list.firstOrNull { it.status == SessionStatus.RUNNING } ?: list.firstOrNull()
        BssUi(session?.setsPlanned ?: block?.setsPerSide ?: DayProgramBuilder.BSS_SETS_PER_SIDE, session, ctx.settings[SettingsCatalog.rirAsk])
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Erster Tipp legt die Einheit an (/PF3060/: jeder Schritt sofort gespeichert). */
    private var started: BssSession? = null

    fun logSet(side: Side, reps: Int? = null) = viewModelScope.launch {
        mutex.withLock {
            runCatching {
                val s = state.value ?: return@withLock
                val session = s.session?.takeIf { it.status == SessionStatus.RUNNING }
                    ?: started?.takeIf { s.session?.id != it.id || s.session.status == SessionStatus.RUNNING }
                    ?: bss.start(date, s.setsPerSide)?.also { started = it }
                    ?: return@withLock
                bss.logSet(session, side, reps)
            }
        }
    }

    fun undo(setId: String) = viewModelScope.launch { state.value?.session?.let { bss.undoSet(it, setId) } }
    fun finish(rir: Int?) = viewModelScope.launch { state.value?.session?.let { bss.finish(it, rir) } }
    fun abort() = viewModelScope.launch { state.value?.session?.let { bss.abort(it) } }
}

/**
 * /PF6260/ Screen **Bulgarian Split Squats**: zwei Spalten Links/Rechts mit je n Kästchen, Tipp = Satz mit Ziel-Wdh.,
 * langer Druck = Wdh. eingeben; Reserve-Abfrage am Ende; Technikhinweis. Erfüllt /LB060/, /LF040/.
 */
@Composable
fun BssScreen(onBack: () -> Unit, onSummary: (() -> Unit)? = null, vm: BssViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var repsFor by rememberSaveable { mutableStateOf<Side?>(null) }
    var abort by rememberSaveable { mutableStateOf(false) }
    var rir by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_bss), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.TECHNIQUE)
        }
    }) { padding ->
        val s = ui ?: return@Scaffold
        val session = s.session
        val done = session?.status == SessionStatus.COMPLETED
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(stringResource(R.string.tech_hint_title)) { Text(stringResource(R.string.bss_tech)) }
            session?.repsTarget?.let { Text(stringResource(R.string.bss_target, it), style = MaterialTheme.typography.titleMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Side.LEFT to R.string.bss_left, Side.RIGHT to R.string.bss_right).forEach { (side, label) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(label), style = MaterialTheme.typography.titleLarge)
                        val sets = session?.sets.orEmpty().filter { it.side == side }
                        (1..s.setsPerSide).forEach { idx ->
                            val set = sets.firstOrNull { it.idx == idx }
                            SetBox(
                                text = set?.reps?.toString() ?: "",
                                checked = set != null,
                                a11y = stringResource(R.string.bss_set_a11y, stringResource(label), idx),
                                enabled = !done && (set != null || idx == sets.size + 1),
                                onTap = { if (set == null) vm.logSet(side) else vm.undo(set.id) },
                                onLong = { if (set == null) repsFor = side },
                            )
                        }
                    }
                }
            }
            if (session != null && session.status == SessionStatus.RUNNING && session.sets.isNotEmpty()) {
                BigActionButton(stringResource(R.string.session_done), onClick = { if (s.rirAsk) rir = true else vm.finish(null) })
                TextButton(onClick = { abort = true }) { Text(stringResource(R.string.session_abort)) }
            }
            // /PF6120/ Kette endet mit der Tageszusammenfassung (Abweichung 24 behoben)
            if (done && onSummary != null) BigActionButton(stringResource(R.string.action_day_summary), onClick = onSummary)
            if (done) BigActionButton(stringResource(R.string.action_to_today), onClick = onBack, outlined = onSummary != null)
        }
    }
    repsFor?.let { side ->
        RepsDialog(initial = ui?.session?.repsTarget ?: 5, onConfirm = { vm.logSet(side, it); repsFor = null }, onDismiss = { repsFor = null })
    }
    if (abort) AbortDialog(onConfirm = { vm.abort(); abort = false }, onDismiss = { abort = false })
    if (rir) RirDialog { vm.finish(it); rir = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SetBox(text: String, checked: Boolean, a11y: String, enabled: Boolean, onTap: () -> Unit, onLong: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Card(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .semantics { contentDescription = a11y }
            .combinedClickable(enabled = enabled, onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTap() }, onLongClick = onLong),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 96.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
