package de.martin.trainingsplan.feature.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.stats.ActivityStats
import de.martin.trainingsplan.domain.stats.ChartRange
import de.martin.trainingsplan.domain.stats.ProgressSeries
import de.martin.trainingsplan.domain.stats.SeriesPoint
import de.martin.trainingsplan.domain.stats.TrainingLogs
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.transfer.CsvCodec
import de.martin.trainingsplan.domain.usecase.ObserveTrainingLogsUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class ChartsUi(
    val exercises: List<Exercise>,
    val selected: String?,
    val range: ChartRange,
    val logs: TrainingLogs,
    val templates: Map<String, ActivityTemplate>,
    val today: LocalDate,
)

/**
 * /PF5880/ /PF6300/ Diagramme je Übung (Max mit Stufenwechsel-Markierung, Satzgröße, verteilte Sätze je Tag,
 * Leiter-Wdh., Dichteblock-Sätze, Schock-Sätze), Zeitraum wählbar; Statistik je Aktivitätsart (/LF538/).
 * Abweichung: eigene Canvas-Linien statt Vico (keine zusätzliche Bibliothek). Erfüllt /LF472/, /LF476/, /LZ070/.
 */
@HiltViewModel
class ChartsViewModel @Inject constructor(
    clock: AppClock,
    exerciseRepo: ExerciseRepository,
    observeLogs: ObserveTrainingLogsUseCase,
    activityRepo: ActivityRepository,
) : ViewModel() {
    private val today = clock.today()
    private val selected = MutableStateFlow<String?>(null)
    private val range = MutableStateFlow(ChartRange.MONTHS_3)

    val state: StateFlow<ChartsUi?> = combine(
        exerciseRepo.observeExercises(),
        selected,
        range,
        observeLogs(LocalDate.of(2000, 1, 1), today),
        activityRepo.observeTemplates(),
    ) { ex, sel, r, logs, t ->
        val list = ex.filter { it.active && (it.gtgCapable || it.densityCapable || it.movement == Movement.PLYO) }
        ChartsUi(list, sel ?: list.firstOrNull()?.id, r, logs, t.associateBy { it.id }, today)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(id: String) { selected.value = id }
    fun setRange(r: ChartRange) { range.value = r }
}

@Composable
fun ChartsScreen(onBack: () -> Unit, vm: ChartsViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_charts), onBack) }) { padding ->
        val s = ui ?: return@Scaffold
        val id = s.selected
        val ex = s.exercises.firstOrNull { it.id == id }
        fun clip(p: List<SeriesPoint>) = ProgressSeries.clip(p, s.range, s.today)
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.exercises.forEach { e -> FilterChip(selected = e.id == id, onClick = { vm.select(e.id) }, label = { Text(builtinText(e.name)) }) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        ChartRange.WEEKS_4 to R.string.chart_range_4w, ChartRange.MONTHS_3 to R.string.chart_range_3m,
                        ChartRange.YEAR_1 to R.string.chart_range_1y, ChartRange.ALL to R.string.chart_range_all,
                    ).forEach { (r, label) -> FilterChip(selected = s.range == r, onClick = { vm.setRange(r) }, label = { Text(stringResource(label)) }) }
                }
            }
            if (id != null && ex != null) {
                if (ex.movement != Movement.PLYO) {
                    item { ChartCard(stringResource(R.string.chart_max), clip(ProgressSeries.maxSeries(id, s.logs.maxTests))) }
                    item { ChartCard(stringResource(R.string.chart_set_size), clip(ProgressSeries.setSizeSeries(id, s.logs.maxTests))) }
                }
                if (ex.gtgCapable) item { ChartCard(stringResource(R.string.chart_gtg), clip(ProgressSeries.gtgPerDay(id, s.logs.gtgSets))) }
                when (ex.builtinKey) {
                    "push" -> item { ChartCard(stringResource(R.string.chart_ladder_push), clip(ProgressSeries.ladderReps(Movement.PUSH, s.logs.ladder))) }
                    "pull" -> item { ChartCard(stringResource(R.string.chart_ladder_pull), clip(ProgressSeries.ladderReps(Movement.PULL, s.logs.ladder))) }
                }
                if (ex.densityCapable) item { ChartCard(stringResource(R.string.chart_density), clip(ProgressSeries.densitySets(id, s.logs.density))) }
                if (ex.movement == Movement.PLYO) item { ChartCard(stringResource(R.string.chart_shock), clip(ProgressSeries.shockSets(id, s.logs.shock))) }
            }
            // M7 /PF5490/ Fortschrittstest Dichteblock (Monatsauswertung, letzte 28 Tage)
            item {
                de.martin.trainingsplan.feature.review.DensityProgressCard(
                    de.martin.trainingsplan.domain.stats.DensityProgress.monthly(s.logs.density, s.today),
                    s.exercises.associateBy { it.id },
                )
            }
            item { Text(stringResource(R.string.history_activity_stats), style = MaterialTheme.typography.titleMedium) }
            val stats = ActivityStats.perMonth(s.logs.activities, s.templates)
            if (stats.isEmpty()) item { Text(stringResource(R.string.chart_empty)) }
            items(stats, key = { it.label + it.templateId }) { st ->
                val name = builtinText(s.templates[st.templateId]?.name)
                Text(
                    if (st.distanceM > 0) stringResource(R.string.stats_row_distance, st.label, name, st.count, st.durationMin, CsvCodec.formatDecimal(st.distanceM / 1000.0))
                    else stringResource(R.string.stats_row, st.label, name, st.count, st.durationMin),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Einfaches Liniendiagramm (Canvas) mit Achsenbeschriftung (Min/Max, erstes/letztes Datum) und Tipp auf Datenpunkte. */
@Composable
fun ChartCard(title: String, points: List<SeriesPoint>) {
    SectionCard(title) {
        if (points.isEmpty()) {
            Text(stringResource(R.string.chart_empty), style = MaterialTheme.typography.bodySmall)
            return@SectionCard
        }
        var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
        val min = points.minOf { it.value }
        val max = points.maxOf { it.value }
        val line = MaterialTheme.colorScheme.primary
        val marker = MaterialTheme.colorScheme.tertiary
        val grid = MaterialTheme.colorScheme.outlineVariant
        val last = points.last()
        val a11y = stringResource(R.string.chart_a11y, title, points.size, fmt(last.value), Formats.date(last.date))
        Row {
            Column(Modifier.padding(end = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(max), style = MaterialTheme.typography.labelSmall)
                Text(fmt(min), style = MaterialTheme.typography.labelSmall)
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .semantics { contentDescription = a11y }
                    .pointerInput(points) {
                        detectTapGestures { pos ->
                            val n = points.size
                            selected = if (n <= 1) 0 else ((pos.x / size.width) * (n - 1)).let { kotlin.math.round(it).toInt() }.coerceIn(0, n - 1)
                        }
                    },
            ) {
                val n = points.size
                val span = (max - min).takeIf { it > 0 } ?: 1.0
                fun x(i: Int) = if (n <= 1) size.width / 2 else i * size.width / (n - 1)
                fun y(v: Double) = (size.height - ((v - min) / span * size.height * 0.9 + size.height * 0.05)).toFloat()
                drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height))
                drawLine(grid, Offset(0f, 0f), Offset(0f, size.height))
                for (i in 1 until n) drawLine(line, Offset(x(i - 1), y(points[i - 1].value)), Offset(x(i), y(points[i].value)), strokeWidth = 4f)
                points.forEachIndexed { i, p ->
                    drawCircle(if (p.marker) marker else line, radius = if (i == selected) 9f else if (p.marker) 7f else 4f, center = Offset(x(i), y(p.value)))
                    if (p.marker) drawCircle(marker, radius = 12f, center = Offset(x(i), y(p.value)), style = Stroke(2f))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Formats.shortDate(points.first().date), style = MaterialTheme.typography.labelSmall)
            Text(Formats.shortDate(points.last().date), style = MaterialTheme.typography.labelSmall)
        }
        points.getOrNull(selected)?.let { p -> Text(stringResource(R.string.chart_point, Formats.date(p.date), fmt(p.value)), style = MaterialTheme.typography.bodySmall) }
    }
}

private fun fmt(v: Double): String = if (v == kotlin.math.floor(v)) v.toLong().toString() else CsvCodec.formatDecimal(v)
