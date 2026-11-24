package de.martin.trainingsplan.feature.pause

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.ReentryDecision
import de.martin.trainingsplan.domain.pause.ReentrySuggestion
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.CountersMode
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.AutoAdjustmentActionsUseCase
import de.martin.trainingsplan.domain.usecase.DecideReentryUseCase
import de.martin.trainingsplan.domain.usecase.EndPauseUseCase
import de.martin.trainingsplan.domain.usecase.ObservePausesUseCase
import de.martin.trainingsplan.domain.usecase.PauseOverview
import de.martin.trainingsplan.domain.usecase.PauseWriteResult
import de.martin.trainingsplan.domain.usecase.StartPauseUseCase
import de.martin.trainingsplan.domain.usecase.UndoManualAdjustmentUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.causeLabel
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.optionLabel
import de.martin.trainingsplan.ui.components.pauseReasonLabel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class PauseUi(
    val overview: PauseOverview,
    val adjustments: List<DayAdjustment>,
    val today: LocalDate,
    val reducedDefault: Int,
    val countersMode: CountersMode,
)

/**
 * /PF6380/ Pause & Anpassung: aktive Pause/reduzierter Modus mit Beenden; neue Pause (ab sofort / Zeitraum /
 * unbefristet, Grund); reduzierter Modus (Faktor, Zeitraum); Verlauf der Pausen; Liste aller Tagesanpassungen mit
 * „Rückgängig" für Daten ≥ heute; Wiedereinstieg-Vorschlag. Erfüllt /LB170/, /LB380/, /LF552/–/LF556/, /LD200/.
 */
@HiltViewModel
class PauseViewModel @Inject constructor(
    private val clock: AppClock,
    observePauses: ObservePausesUseCase,
    planRepo: PlanRepository,
    settingsRepo: SettingsRepository,
    private val startPause: StartPauseUseCase,
    private val endPause: EndPauseUseCase,
    private val decideReentry: DecideReentryUseCase,
    private val autoActions: AutoAdjustmentActionsUseCase,
    private val undoManual: UndoManualAdjustmentUseCase,
) : ViewModel() {
    private val today = clock.today()
    val state: StateFlow<PauseUi?> = combine(
        observePauses(today),
        planRepo.observeAdjustments(today.minusDays(30), today.plusDays(60)),
        settingsRepo.observe(),
    ) { o, a, s ->
        PauseUi(o, a.sortedByDescending { it.createdAt }, today, s[SettingsCatalog.pauseReducedDefaultPct], s[SettingsCatalog.pauseCountersMode])
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = Channel<Int>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private suspend fun report(r: PauseWriteResult) {
        when (r) {
            PauseWriteResult.OK -> Unit
            PauseWriteResult.OVERLAP -> _messages.send(R.string.pause_overlap)
            PauseWriteResult.INVALID -> _messages.send(R.string.pause_invalid)
        }
    }

    /** `days` null = unbefristet. */
    fun pause(days: Int?, reason: PauseReason, text: String) = viewModelScope.launch {
        report(startPause.pause(today, days?.let { today.plusDays(it - 1L) }, reason, text))
    }

    fun reduced(pct: Int, days: Int?) = viewModelScope.launch {
        report(startPause.reduced(today, days?.let { today.plusDays(it - 1L) }, pct))
    }

    fun end(p: Pause) = viewModelScope.launch { endPause(p.id) }

    fun decide(s: ReentrySuggestion, decision: ReentryDecision, pct: Int = s.pct, days: Int = s.days) = viewModelScope.launch {
        decideReentry(s.pauseId, decision, pct, days, s.maxTest)
    }

    fun undo(a: DayAdjustment) = viewModelScope.launch {
        if (a.cause == de.martin.trainingsplan.domain.model.AdjustmentCause.MANUAL) undoManual(a.date)
        else autoActions.undo(a.date, a.cause)
    }
}

@Composable
fun PauseScreen(onBack: () -> Unit, vm: PauseViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_pause), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.ACTIVITIES)
        }
    }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        val s = ui ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            s.overview.reentry?.let { r -> item { ReentryCard(r, onDecide = { d, pct, days -> vm.decide(r, d, pct, days) }) } }
            val active = s.overview.activePause
            if (active != null) {
                item {
                    SectionCard(stringResource(R.string.pause_new_title)) {
                        Text(pauseText(active))
                        TextButton(onClick = { vm.end(active) }) { Text(stringResource(R.string.action_end_pause)) }
                    }
                }
            } else {
                item { NewPauseCard(onStart = vm::pause) }
            }
            item {
                val reduced = s.overview.activeReduced
                if (reduced != null) {
                    SectionCard(stringResource(R.string.reduced_title)) {
                        Text(stringResource(R.string.reduced_active, reduced.volumeFactorPct ?: 100, reduced.endDate?.let { Formats.date(it) } ?: stringResource(R.string.reduced_open_ended)))
                        TextButton(onClick = { vm.end(reduced) }) { Text(stringResource(R.string.action_end_reduced)) }
                    }
                } else {
                    ReducedCard(s.reducedDefault, onStart = vm::reduced)
                }
            }
            item { Text(stringResource(R.string.pause_counters_hint, optionLabel(s.countersMode)), style = MaterialTheme.typography.bodySmall) }
            item { Text(stringResource(R.string.adjustments_title), style = MaterialTheme.typography.titleMedium) }
            if (s.adjustments.isEmpty()) item { Text(stringResource(R.string.adjustments_empty)) }
            items(s.adjustments, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp)) {
                        val state = stringResource(
                            when {
                                a.undone -> R.string.adjustment_state_undone
                                a.superseded -> R.string.adjustment_state_superseded
                                a.mode == AdjustmentMode.SUGGESTED -> R.string.adjustment_state_suggested
                                else -> R.string.adjustment_state_active
                            },
                        )
                        Text(
                            stringResource(R.string.adjustment_row, Formats.shortDate(a.date), dayTypeLabel(a.originalType), dayTypeLabel(a.newType), causeLabel(a.cause)) + " · " + state,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (a.isActive && !a.date.isBefore(s.today)) TextButton(onClick = { vm.undo(a) }) { Text(stringResource(R.string.action_undo)) }
                    }
                }
            }
            item { Text(stringResource(R.string.pause_history), style = MaterialTheme.typography.titleMedium) }
            items(s.overview.all, key = { "p-" + it.id }) { p ->
                Text(
                    stringResource(
                        R.string.pause_row,
                        stringResource(if (p.kind == PauseKind.PAUSE) R.string.pause_kind_pause else R.string.pause_kind_reduced),
                        Formats.date(p.startDate),
                        p.endDate?.let { Formats.date(it) } ?: stringResource(R.string.pause_open_end),
                        if (p.kind == PauseKind.REDUCED) "${p.volumeFactorPct ?: 100} %" else pauseReasonLabel(p.reasonCategory),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
fun pauseText(p: Pause): String {
    val reason = listOfNotNull(pauseReasonLabel(p.reasonCategory), p.reason).joinToString(" – ")
    val end = p.endDate
    return if (end == null) stringResource(R.string.pause_active, Formats.date(p.startDate), reason)
    else stringResource(R.string.pause_active_until, Formats.date(p.startDate), Formats.date(end), reason)
}

/** /PF6480/ Blatt „Training pausieren": bis ich es beende / 3 Tage / 1 Woche / Zeitraum, Grund + Freitext. */
@Composable
fun NewPauseCard(onStart: (Int?, PauseReason, String) -> Unit) {
    var choice by rememberSaveable { mutableIntStateOf(0) } // 0 offen, 3, 7, -1 Zeitraum
    var customDays by rememberSaveable { mutableStateOf("14") }
    var reason by rememberSaveable { mutableStateOf(PauseReason.ILLNESS) }
    var text by rememberSaveable { mutableStateOf("") }
    SectionCard(stringResource(R.string.pause_new_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = choice == 0, onClick = { choice = 0 }, label = { Text(stringResource(R.string.pause_until_end)) })
            FilterChip(selected = choice == 3, onClick = { choice = 3 }, label = { Text(stringResource(R.string.pause_3_days)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = choice == 7, onClick = { choice = 7 }, label = { Text(stringResource(R.string.pause_1_week)) })
            FilterChip(selected = choice == -1, onClick = { choice = -1 }, label = { Text(stringResource(R.string.pause_custom)) })
        }
        if (choice == -1) {
            OutlinedTextField(
                value = customDays, onValueChange = { customDays = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.pause_days_field)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
            )
        }
        Text(stringResource(R.string.pause_reason), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PauseReason.entries.forEach { r -> FilterChip(selected = reason == r, onClick = { reason = r }, label = { Text(pauseReasonLabel(r)) }) }
        }
        OutlinedTextField(value = text, onValueChange = { text = it.take(500) }, label = { Text(stringResource(R.string.pause_reason_text)) }, modifier = Modifier.fillMaxWidth())
        BigActionButton(stringResource(R.string.pause_start), onClick = {
            val days = when (choice) {
                0 -> null
                -1 -> customDays.toIntOrNull()?.coerceAtLeast(1)
                else -> choice
            }
            onStart(days, reason, text)
        })
    }
}

@Composable
private fun ReducedCard(defaultPct: Int, onStart: (Int, Int?) -> Unit) {
    var pct by rememberSaveable { mutableIntStateOf(defaultPct) }
    var days by rememberSaveable { mutableIntStateOf(7) } // 0 = unbefristet
    SectionCard(stringResource(R.string.reduced_title)) {
        Text(stringResource(R.string.reduced_factor, pct))
        Slider(value = pct.toFloat(), onValueChange = { pct = ((it / 5).toInt() * 5).coerceIn(25, 100) }, valueRange = 25f..100f, steps = 14)
        Text(stringResource(R.string.reduced_days), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = days == 7, onClick = { days = 7 }, label = { Text(stringResource(R.string.reduced_7_days)) })
            FilterChip(selected = days == 14, onClick = { days = 14 }, label = { Text(stringResource(R.string.reduced_14_days)) })
            FilterChip(selected = days == 0, onClick = { days = 0 }, label = { Text(stringResource(R.string.reduced_open_ended)) })
        }
        TextButton(onClick = { onStart(pct, days.takeIf { it > 0 }) }) { Text(stringResource(R.string.reduced_start)) }
    }
}

/** /PF5820/ Wiedereinstieg-Vorschlag: Übernehmen / Anpassen (Faktor, Dauer) / Ablehnen. */
@Composable
fun ReentryCard(r: ReentrySuggestion, onDecide: (ReentryDecision, Int, Int) -> Unit) {
    var adjust by rememberSaveable { mutableStateOf(false) }
    var pct by rememberSaveable { mutableIntStateOf(r.pct) }
    var days by rememberSaveable { mutableIntStateOf(r.days) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.reentry_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (r.maxTest) R.string.reentry_text_max else R.string.reentry_text, r.pauseDays.toInt(), r.days, r.pct),
            )
            if (adjust) {
                Text(stringResource(R.string.reduced_factor, pct))
                Slider(value = pct.toFloat(), onValueChange = { pct = ((it / 5).toInt() * 5).coerceIn(25, 100) }, valueRange = 25f..100f, steps = 14)
                Text("$days")
                Slider(value = days.toFloat(), onValueChange = { days = it.toInt().coerceIn(1, 28) }, valueRange = 1f..28f, steps = 26)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { if (adjust) onDecide(ReentryDecision.ADJUSTED, pct, days) else onDecide(ReentryDecision.ACCEPTED, r.pct, r.days) }) {
                    Text(stringResource(R.string.action_apply))
                }
                if (!adjust) TextButton(onClick = { adjust = true }) { Text(stringResource(R.string.action_adjust)) }
                TextButton(onClick = { onDecide(ReentryDecision.DECLINED, r.pct, r.days) }) { Text(stringResource(R.string.action_decline)) }
            }
        }
    }
}
