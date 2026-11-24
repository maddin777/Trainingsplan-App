package de.martin.trainingsplan.feature.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.usecase.ChangeActivityUseCase
import de.martin.trainingsplan.domain.usecase.StopwatchUseCase
import de.martin.trainingsplan.feature.session.AbortDialog
import de.martin.trainingsplan.feature.session.KeepScreenOn
import de.martin.trainingsplan.feature.session.rememberElapsed
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.HelpButton
import de.martin.trainingsplan.ui.components.HelpTopic
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.nav.StopwatchRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StopwatchUi(
    val templates: List<ActivityTemplate>,
    val selectedTemplateId: String?,
    val timer: TimerState?,
    val keepScreenOn: Boolean,
) {
    val running: Boolean get() = timer?.isActive == true
}

/**
 * /PF5730/ /LF520/ Stoppuhr für Fremdeinheiten: Start legt einen Eintrag `RUNNING` an und startet den Timer-Dienst
 * (`STOPWATCH`, Chronometer aufwärts in der Benachrichtigung); Stopp setzt Dauer + `DONE` und öffnet das Formular zur
 * Bestätigung. Bildschirm an nach /LE992/. Abbrechen löscht den Eintrag (mit Bestätigung).
 */
@HiltViewModel
class StopwatchViewModel @Inject constructor(
    savedState: SavedStateHandle,
    activityRepo: ActivityRepository,
    settingsRepo: SettingsRepository,
    private val stopwatch: StopwatchUseCase,
    private val change: ChangeActivityUseCase,
    val timers: TimerController,
) : ViewModel() {
    private val selected = MutableStateFlow(savedState.toRoute<StopwatchRoute>().templateId)

    val state: StateFlow<StopwatchUi?> = combine(activityRepo.observeTemplates(), selected, timers.states, settingsRepo.observe()) { t, sel, timerStates, s ->
        val active = t.filter { it.active }
        StopwatchUi(
            templates = active,
            selectedTemplateId = sel ?: active.firstOrNull()?.id,
            timer = timerStates.firstOrNull { it.kind == TimerKind.STOPWATCH && it.isActive },
            keepScreenOn = s[SettingsCatalog.activitiesStopwatchKeepScreenOn],
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(id: String) {
        selected.value = id
    }

    fun start() = viewModelScope.launch {
        val s = state.value ?: return@launch
        if (s.running) return@launch
        val templateId = s.selectedTemplateId ?: return@launch
        val entry = stopwatch.start(templateId) ?: return@launch
        timers.start(TimerKind.STOPWATCH, entry.id, null)
    }

    fun pause() = viewModelScope.launch { timers.pause(TimerKind.STOPWATCH) }
    fun resume() = viewModelScope.launch { timers.resume(TimerKind.STOPWATCH) }

    fun stop(onStopped: (String) -> Unit) = viewModelScope.launch {
        val t = state.value?.timer ?: return@launch
        val elapsed = t.elapsedMs(timers.nowElapsed())
        timers.cancel(TimerKind.STOPWATCH)
        stopwatch.stop(t.refId, elapsed)?.let { onStopped(it.id) }
    }

    fun discard(onDone: () -> Unit) = viewModelScope.launch {
        val t = state.value?.timer ?: return@launch
        timers.cancel(TimerKind.STOPWATCH)
        change.delete(t.refId)
        onDone()
    }
}

fun formatElapsed(ms: Long): String {
    val s = ms / 1000
    return "%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StopwatchScreen(onBack: () -> Unit, onStopped: (String) -> Unit, vm: StopwatchViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val s = ui
    Scaffold(topBar = { AppTopBar(stringResource(R.string.sw_title), onBack) { HelpButton(HelpTopic.ACTIVITIES) } }) { padding ->
        if (s == null) return@Scaffold
        KeepScreenOn(s.running && s.keepScreenOn)
        val now = rememberElapsed(vm.timers::nowElapsed)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val current = s.templates.firstOrNull { it.id == s.selectedTemplateId }
            if (!s.running) {
                Text(stringResource(R.string.act_choose_type), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                    s.templates.forEach { t -> TemplateTile(t, selected = t.id == s.selectedTemplateId, modifier = Modifier.weight(1f)) { vm.select(t.id) } }
                }
                BigActionButton(stringResource(R.string.sw_start), onClick = { vm.start() }, enabled = current != null)
                Text(stringResource(R.string.sw_hint), style = MaterialTheme.typography.bodySmall)
            } else {
                val t = s.timer!!
                val elapsed = t.elapsedMs(now)
                val size = minOf(96, LocalConfiguration.current.screenWidthDp / 5).coerceAtLeast(40)
                Text(builtinText(current?.name), style = MaterialTheme.typography.titleLarge)
                Text(
                    formatElapsed(elapsed),
                    fontSize = size.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = formatElapsed(elapsed - elapsed % 60_000) },
                )
                if (t.state == TimerRunState.PAUSED) Text(stringResource(R.string.sw_paused), style = MaterialTheme.typography.titleMedium)
                BigActionButton(stringResource(R.string.sw_stop), onClick = { vm.stop(onStopped) })
                if (t.state == TimerRunState.RUNNING) {
                    OutlinedButton(onClick = { vm.pause() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_pause_timer)) }
                } else {
                    OutlinedButton(onClick = { vm.resume() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_resume_timer)) }
                }
                OutlinedButton(onClick = { confirmDiscard = true }, Modifier.fillMaxWidth().align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.sw_discard))
                }
            }
        }
    }
    if (confirmDiscard) AbortDialog(onConfirm = { confirmDiscard = false; vm.discard(onBack) }, onDismiss = { confirmDiscard = false })
}
