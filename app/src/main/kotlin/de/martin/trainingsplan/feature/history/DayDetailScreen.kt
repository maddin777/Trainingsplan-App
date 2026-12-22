package de.martin.trainingsplan.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.stats.TrainingLogs
import de.martin.trainingsplan.domain.usecase.HistoryDay
import de.martin.trainingsplan.domain.usecase.ObserveHistoryUseCase
import de.martin.trainingsplan.domain.usecase.ObserveTrainingLogsUseCase
import de.martin.trainingsplan.domain.usecase.SaveDayNoteUseCase
import de.martin.trainingsplan.feature.activity.EntryRow
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.DayTypeBand
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.causeLabel
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.sessionStatusLabel
import de.martin.trainingsplan.ui.components.weekdayLabel
import de.martin.trainingsplan.ui.nav.ActivityRoute
import de.martin.trainingsplan.ui.nav.DayDetailRoute
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class DayDetailUi(
    val day: HistoryDay,
    val logs: TrainingLogs,
    val exercises: Map<String, Exercise>,
    val stages: Map<String, ExerciseStage>,
    val templates: Map<String, ActivityTemplate>,
)

/** /PF6300/ Tagesdetail mit allen Protokollen, Notiz (Nachtragen), Anpassungen, Fremdeinheiten. Erfüllt /LF470/, /LF478/. */
@OptIn(FlowPreview::class)
@HiltViewModel
class DayDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    observeHistory: ObserveHistoryUseCase,
    observeLogs: ObserveTrainingLogsUseCase,
    exerciseRepo: ExerciseRepository,
    activityRepo: ActivityRepository,
    private val saveNote: SaveDayNoteUseCase,
) : ViewModel() {
    val date: LocalDate = LocalDate.parse(savedState.toRoute<DayDetailRoute>().date)
    val state: StateFlow<DayDetailUi?> = combine(
        observeHistory(date, date),
        observeLogs(date, date),
        exerciseRepo.observeExercises(),
        exerciseRepo.observeStages(),
        activityRepo.observeTemplates(),
    ) { h, l, e, st, t -> h.firstOrNull()?.let { DayDetailUi(it, l, e.associateBy { x -> x.id }, st.associateBy { x -> x.id }, t.associateBy { x -> x.id }) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val notes = MutableSharedFlow<String>(extraBufferCapacity = 8)

    init {
        viewModelScope.launch { notes.debounce(500).collect { runCatching { saveNote(date, it) } } }
    }

    fun onNote(text: String) {
        notes.tryEmit(text)
    }
}

@Composable
fun DayDetailScreen(onBack: () -> Unit, onOpenRoute: (Any) -> Unit, vm: DayDetailViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_day_detail), onBack) }) { padding ->
        val s = ui ?: return@Scaffold
        val d = s.day
        val l = s.logs
        fun ex(id: String) = s.exercises[id]?.name
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("${weekdayLabel(d.date.dayOfWeek)}, ${Formats.date(d.date)}", style = MaterialTheme.typography.titleMedium) }
            item {
                DayTypeBand(
                    d.effective,
                    subtitle = listOfNotNull(
                        stringResource(R.string.day_planned_effective, dayTypeLabel(d.planned), d.effective?.let { dayTypeLabel(it) } ?: stringResource(R.string.today_paused_label)),
                        d.completion?.let { stringResource(R.string.history_completion, (it * 100).toInt()) },
                        stringResource(R.string.mark_deload).takeIf { d.isDeload },
                    ).joinToString(" · "),
                )
            }
            if (!d.hasLogs && d.adjustments.isEmpty()) item { Text(stringResource(R.string.day_nothing)) }
            if (l.gtgSets.isNotEmpty()) {
                item {
                    SectionCard(stringResource(R.string.day_gtg_sets)) {
                        l.gtgSets.sortedBy { it.performedAt }.forEach { g ->
                            val zone = runCatching { ZoneId.of(g.zoneId) }.getOrDefault(ZoneId.systemDefault())
                            Text(stringResource(R.string.day_gtg_row, builtinText(ex(g.exerciseId)), Formats.time(g.performedAt, zone), g.actualReps))
                        }
                    }
                }
            }
            val hasSessions = l.shock.isNotEmpty() || l.ladder.isNotEmpty() || l.density.isNotEmpty() || l.bss.isNotEmpty() || l.setLogs.isNotEmpty() || l.maxTests.isNotEmpty()
            if (hasSessions) {
                item {
                    SectionCard(stringResource(R.string.day_sessions)) {
                        l.shock.forEach { Text(stringResource(R.string.day_shock_row, builtinText(ex(it.exerciseId)), it.sets.size, sessionStatusLabel(it.status))) }
                        l.ladder.forEach { s2 ->
                            Text(stringResource(R.string.day_ladder_row, s2.movements.sumOf { m -> m.ladders.sumOf { it.repsDone } }, sessionStatusLabel(s2.status)))
                        }
                        l.density.forEach { Text(stringResource(R.string.day_density_row, builtinText(ex(it.exerciseId)), it.sets.count { x -> x.counts }, sessionStatusLabel(it.status))) }
                        l.bss.forEach { Text(stringResource(R.string.day_bss_row, it.sets.size, sessionStatusLabel(it.status))) }
                        l.setLogs.groupBy { it.itemKey }.values.forEach { sets ->
                            Text(stringResource(R.string.day_setblock_row, builtinText(ex(sets.first().exerciseId)), sets.size, sets.first().reps))
                        }
                        l.maxTests.forEach { Text(stringResource(R.string.day_max_row, builtinText(ex(it.exerciseId)), it.cleanReps)) }
                    }
                }
            }
            if (d.activities.isNotEmpty()) {
                item { Text(stringResource(R.string.act_today_title), style = MaterialTheme.typography.titleSmall) }
                items(d.activities, key = { it.id }) { e -> EntryRow(e, s.templates[e.templateId], showDate = false) { onOpenRoute(ActivityRoute(entryId = e.id)) } }
            }
            item { OutlinedButton(onClick = { onOpenRoute(ActivityRoute(date = d.date.toString())) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.day_add_activity)) } }
            if (d.adjustments.isNotEmpty()) {
                item {
                    SectionCard(stringResource(R.string.day_adjustments)) {
                        d.adjustments.forEach { a ->
                            Text(stringResource(R.string.adjustment_row, Formats.shortDate(a.date), dayTypeLabel(a.originalType), dayTypeLabel(a.newType), causeLabel(a.cause)))
                        }
                    }
                }
            }
            item {
                var text by rememberSaveable(d.date) { mutableStateOf(d.note.orEmpty()) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(2000); vm.onNote(text) },
                    label = { Text(stringResource(R.string.note_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        }
    }
}
