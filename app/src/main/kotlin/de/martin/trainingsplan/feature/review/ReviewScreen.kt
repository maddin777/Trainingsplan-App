package de.martin.trainingsplan.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.AssessmentContext
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.SelfAssessment
import de.martin.trainingsplan.domain.model.WeekReview
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AssessmentRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.settings.JointPromptWhen
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.stats.PeriodSummary
import de.martin.trainingsplan.domain.stats.Summaries
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.HistoryDay
import de.martin.trainingsplan.domain.usecase.ObserveHistoryUseCase
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.ObserveTrainingLogsUseCase
import de.martin.trainingsplan.domain.usecase.ObserveWeekWarningsUseCase
import de.martin.trainingsplan.domain.usecase.SaveAssessmentUseCase
import de.martin.trainingsplan.domain.usecase.StartPauseUseCase
import de.martin.trainingsplan.domain.usecase.WarningView
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.areaLabel
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.loadLabel
import de.martin.trainingsplan.ui.components.warningText
import de.martin.trainingsplan.ui.components.weekdayLabel
import de.martin.trainingsplan.ui.nav.ExercisesRoute
import de.martin.trainingsplan.ui.nav.ReviewRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class ReviewUi(
    val weekStart: LocalDate,
    val to: LocalDate,
    val interim: Boolean,
    val weekNumber: Int,
    val days: List<HistoryDay>,
    val summary: PeriodSummary,
    val previous: PeriodSummary,
    val exercises: Map<String, Exercise>,
    val templates: Map<String, ActivityTemplate>,
    val assessments: List<SelfAssessment>,
    val review: WeekReview?,
    val warnings: List<WarningView>,
    val nextWeekDeload: Boolean,
    val openMaxTests: List<String>,
    val settings: Settings,
    /** M7 /PF5490/ Fortschrittstest Dichteblock (jede vierte gezählte Woche). */
    val densityProgress: List<de.martin.trainingsplan.domain.stats.DensityProgressItem> = emptyList(),
)

/**
 * /PF6290/ /PF5870/ Ruhetag-Zwischenauswertung (Wochenbeginn … gestern) und Wochenauswertung (alle 7 Tage):
 * je Tag Typ/Erledigungsgrad, Summen mit Vorwoche, Fremdeinheiten, Warnungen, Gelenk-Skala (/PF5660/) mit
 * Vorschlagskarte, Hinweise für die nächste Woche, Notiz (`week_review`). Erfüllt /LF070/, /LF474/, /LF432/, /LF434/,
 * /LF500/, /LF536/, /LB090/.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val clock: AppClock,
    private val observeContext: ObservePlanContextUseCase,
    private val observeHistory: ObserveHistoryUseCase,
    private val observeLogs: ObserveTrainingLogsUseCase,
    private val activityRepo: ActivityRepository,
    private val exerciseRepo: ExerciseRepository,
    private val assessmentRepo: AssessmentRepository,
    private val maxTestRepo: MaxTestRepository,
    private val observeWarnings: ObserveWeekWarningsUseCase,
    private val saveAssessment: SaveAssessmentUseCase,
    private val startPause: StartPauseUseCase,
    private val deloadShift: de.martin.trainingsplan.domain.usecase.DeloadShiftUseCase,
) : ViewModel() {
    private val route = savedState.toRoute<ReviewRoute>()
    private val today = clock.today()

    val state: StateFlow<ReviewUi?> = flowOf(Unit).flatMapLatest {
        val ctx0 = observeContext.snapshot(today, today)
        val ws = route.weekStart?.let { LocalDate.parse(it) } ?: ctx0.weekCalc.weekStart(today)
        val to = if (route.interim) maxOf(ws, today.minusDays(1)) else ws.plusDays(6)
        val base = combine(
            observeHistory(ws, ws.plusDays(6)),
            // 28 Tage für den Fortschrittstest Dichteblock (/PF5490/); Summen filtern selbst auf ihren Zeitraum.
            observeLogs(ws.minusDays(21), ws.plusDays(6)),
            observeContext(ws.minusDays(7), ws.plusDays(7)),
            activityRepo.observeTemplates(),
            exerciseRepo.observeExercises(),
        ) { h, l, c, t, e -> Base(h, l, c, t, e) }
        combine(
            base,
            assessmentRepo.observe(ws, ws.plusDays(6)),
            assessmentRepo.observeReview(ws),
            observeWarnings(ws),
            maxTestRepo.observeOpenRequests(),
        ) { b, a, r, w, m ->
            val templates = b.templates.associateBy { it.id }
            val countInDeload = b.ctx.settings[SettingsCatalog.activitiesCountInDeload]
            val count: (de.martin.trainingsplan.domain.model.ActivityEntry) -> Boolean = { e -> countInDeload || !b.ctx.isDeload(e.date) }
            val byId = b.exercises.associateBy { it.id }
            ReviewUi(
                weekStart = ws,
                to = to,
                interim = route.interim,
                weekNumber = b.ctx.weekCalc.displayWeekNumber(ws),
                days = b.history.filter { !it.date.isAfter(to) },
                summary = Summaries.of(ws, to, b.logs, templates, count),
                previous = Summaries.of(ws.minusDays(7), to.minusDays(7), b.logs, templates, count),
                exercises = byId,
                templates = templates,
                assessments = a,
                review = r,
                warnings = w,
                nextWeekDeload = b.ctx.isDeload(ws.plusDays(7)),
                openMaxTests = m.map { it.exerciseId }.distinct().mapNotNull { byId[it]?.name },
                settings = b.ctx.settings,
                densityProgress = if (!route.interim && de.martin.trainingsplan.domain.stats.DensityProgress.showInReview(b.ctx.countedWeekIndex(ws))) {
                    de.martin.trainingsplan.domain.stats.DensityProgress.monthly(b.logs.density, to)
                } else {
                    emptyList()
                },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private data class Base(
        val history: List<HistoryDay>,
        val logs: de.martin.trainingsplan.domain.stats.TrainingLogs,
        val ctx: de.martin.trainingsplan.domain.plan.PlanContext,
        val templates: List<ActivityTemplate>,
        val exercises: List<Exercise>,
    )

    fun saveJoints(elbows: Int?, chest: Int?, shoulders: Int?) = viewModelScope.launch {
        val ctxType = if (route.interim) AssessmentContext.REST_DAY else AssessmentContext.WEEKLY_REVIEW
        runCatching { saveAssessment.joints(today, ctxType, elbows, chest, shoulders) }
    }

    fun saveNote(note: String, completed: Boolean) = viewModelScope.launch {
        val ws = state.value?.weekStart ?: return@launch
        runCatching { saveAssessment.reviewNote(ws, note, completed) }
    }

    /** /PF5660/ „Volumen senken": reduzierter Modus (/LE997/) für 7 Tage. */
    fun reduceVolume() = viewModelScope.launch {
        val pct = state.value?.settings?.get(SettingsCatalog.pauseReducedDefaultPct) ?: 75
        runCatching { startPause.reduced(today, today.plusDays(6), pct, PauseReason.OTHER, null) }
    }

    /** /PF5660/ dritte Aktion der Vorschlagskarte: „Deload vorziehen" (/PF5620/, laufende bzw. nächste Woche). */
    fun pullDeloadForward() = viewModelScope.launch {
        runCatching {
            val info = deloadShift.info()
            if (!deloadShift.pullForward(info.currentWeek)) deloadShift.pullForward(info.currentWeek.plusWeeks(1))
        }
    }
}

/** /PF5490/ Fortschrittstest Dichteblock: „Von 12 auf 16 Sätze in denselben 15 Minuten – stärker geworden." */
@Composable
fun DensityProgressCard(items: List<de.martin.trainingsplan.domain.stats.DensityProgressItem>, exercises: Map<String, Exercise>) {
    SectionCard(stringResource(R.string.density_progress_title)) {
        if (items.isEmpty()) Text(stringResource(R.string.density_progress_none), style = MaterialTheme.typography.bodySmall)
        items.forEach { p ->
            val name = builtinText(exercises[p.exerciseId]?.name)
            val verdict = stringResource(
                when {
                    p.diff > 0 -> R.string.density_progress_stronger
                    p.diff == 0 -> R.string.density_progress_same
                    else -> R.string.density_progress_less
                },
            )
            Text(stringResource(R.string.density_progress_row, name, p.fromSets, p.toSets, p.durationMin, verdict), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun ReviewScreen(onBack: () -> Unit, onOpenRoute: (Any) -> Unit, vm: ReviewViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val s = ui
    val title = if (s?.interim == true) stringResource(R.string.review_interim_title) else stringResource(R.string.review_week_title, s?.weekNumber ?: 0)
    Scaffold(topBar = { AppTopBar(title, onBack) }) { padding ->
        if (s == null) return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("${Formats.date(s.weekStart)} – ${Formats.date(s.to)}", style = MaterialTheme.typography.bodyMedium) }
            if (s.settings[SettingsCatalog.uiShowRecoveryHints]) item { SectionCard(stringResource(R.string.block_rest)) { Text(stringResource(R.string.rest_hints)) } }
            if (s.days.isNotEmpty() && s.days.all { it.paused }) item { Text(stringResource(R.string.review_paused_week)) }
            item { DaysCard(s) }
            item { TotalsCard(s) }
            if (!s.interim && s.densityProgress.isNotEmpty()) {
                item { DensityProgressCard(s.densityProgress, s.exercises) }
            }
            if (s.warnings.isNotEmpty()) {
                item { SectionCard(stringResource(R.string.warnings_title)) { s.warnings.forEach { Text(warningText(it)) } } }
            }
            val jointsWanted = s.settings[SettingsCatalog.jointsWhen].let {
                (s.interim && JointPromptWhen.REST_DAY in it) || (!s.interim && JointPromptWhen.WEEKLY_REVIEW in it)
            }
            if (jointsWanted) item { JointsCard(s, vm, onOpenRoute) }
            item {
                SectionCard(stringResource(R.string.review_next_week)) {
                    if (s.nextWeekDeload) Text(stringResource(R.string.review_next_deload))
                    if (s.openMaxTests.isNotEmpty()) Text(stringResource(R.string.review_open_max, s.openMaxTests.map { builtinText(it) }.joinToString(", ")))
                    if (!s.nextWeekDeload && s.openMaxTests.isEmpty()) Text(stringResource(R.string.history_no_value))
                }
            }
            if (!s.interim) item { NoteCard(s, vm) }
        }
    }
}

@Composable
private fun DaysCard(s: ReviewUi) {
    SectionCard(stringResource(R.string.review_days)) {
        val rated = s.days.filter { it.completion != null }
        Text(stringResource(R.string.review_completed_days, rated.count { (it.completion ?: 0.0) >= 0.999 }, rated.size), style = MaterialTheme.typography.bodyMedium)
        s.days.forEach { d ->
            val type = d.effective?.let { dayTypeLabel(it) } ?: stringResource(R.string.today_paused_label)
            val planned = if (d.effective != d.planned && !d.paused) " (" + stringResource(R.string.week_planned, dayTypeLabel(d.planned)) + ")" else ""
            val completion = d.completion?.let { stringResource(R.string.history_completion, (it * 100).toInt()) } ?: stringResource(R.string.history_no_value)
            Text(stringResource(R.string.review_day_row, weekdayLabel(d.date.dayOfWeek), type + planned, completion), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TotalsCard(s: ReviewUi) {
    val cur = s.summary
    val prev = s.previous
    SectionCard(stringResource(R.string.review_totals)) {
        cur.gtgSets.forEach { (id, n) -> Text(stringResource(R.string.review_gtg, builtinText(s.exercises[id]?.name), n)) }
        listOf(Movement.PUSH to R.string.movement_push, Movement.PULL to R.string.movement_pull).forEach { (m, label) ->
            val c = cur.ladderReps[m] ?: 0
            val p = prev.ladderReps[m] ?: 0
            if (c > 0 || p > 0) Text(stringResource(R.string.review_ladder, stringResource(label), c, p))
        }
        (cur.densitySets.keys + prev.densitySets.keys).distinct().forEach { id ->
            Text(stringResource(R.string.review_density, builtinText(s.exercises[id]?.name), cur.densitySets[id] ?: 0, prev.densitySets[id] ?: 0))
        }
        Text(stringResource(R.string.review_shock, cur.shockSessions, cur.shockSets))
        Text(stringResource(R.string.review_bss, cur.bssSets))
        if (cur.maxTests.isNotEmpty()) {
            val tests = cur.maxTests.map { "${builtinText(s.exercises[it.exerciseId]?.name)} ${it.cleanReps}" }
            Text(stringResource(R.string.review_max_tests, tests.joinToString(", ")))
        }
        if (cur.activities.count == 0) {
            Text(stringResource(R.string.review_no_activities))
        } else {
            Text(stringResource(R.string.review_activities, cur.activities.count, cur.activities.durationMin, prev.activities.count, prev.activities.durationMin))
            val areas = cur.activities.areas.filterValues { it != LoadLevel.NONE }.entries.map { "${areaLabel(it.key)} ${loadLabel(it.value)}" }
            Text(stringResource(R.string.review_areas, areas.joinToString(", ")))
        }
    }
}

@Composable
private fun JointsCard(s: ReviewUi, vm: ReviewViewModel, onOpenRoute: (Any) -> Unit) {
    var elbows by rememberSaveable { mutableStateOf<Int?>(null) }
    var chest by rememberSaveable { mutableStateOf<Int?>(null) }
    var shoulders by rememberSaveable { mutableStateOf<Int?>(null) }
    val last = s.assessments.lastOrNull { it.maxJoint != null }
    val threshold = s.settings[SettingsCatalog.jointsThreshold]
    SectionCard(stringResource(R.string.block_joint_check)) {
        Text(stringResource(R.string.review_joints), style = MaterialTheme.typography.bodyMedium)
        listOf(
            Triple(R.string.joint_elbows, elbows) { v: Int -> elbows = v },
            Triple(R.string.joint_chest, chest) { v: Int -> chest = v },
            Triple(R.string.joint_shoulders, shoulders) { v: Int -> shoulders = v },
        ).forEach { (label, value, set) ->
            Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..5).forEach { n -> FilterChip(selected = value == n, onClick = { set(n) }, label = { Text(n.toString()) }) }
            }
        }
        OutlinedButton(onClick = { vm.saveJoints(elbows, chest, shoulders) }, enabled = elbows != null || chest != null || shoulders != null) {
            Text(stringResource(R.string.joints_save))
        }
        last?.let {
            Text(
                stringResource(R.string.joints_last, it.elbows?.toString() ?: "–", it.chest?.toString() ?: "–", it.shoulders?.toString() ?: "–"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        // /PF5660/ Vorschlagskarte bei Wert ≥ Schwelle – nichts geschieht automatisch.
        if ((last?.maxJoint ?: 0) >= threshold) {
            Column(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.joints_high, threshold), style = MaterialTheme.typography.bodyMedium)
                Row {
                    TextButton(onClick = vm::reduceVolume) { Text(stringResource(R.string.joints_reduce)) }
                    TextButton(onClick = { onOpenRoute(ExercisesRoute) }) { Text(stringResource(R.string.joints_stage_back)) }
                    TextButton(onClick = vm::pullDeloadForward) { Text(stringResource(R.string.joints_deload)) }
                }
            }
        }
    }
}

@Composable
private fun NoteCard(s: ReviewUi, vm: ReviewViewModel) {
    var text by rememberSaveable(s.weekStart) { mutableStateOf(s.review?.note.orEmpty()) }
    SectionCard(stringResource(R.string.review_note)) {
        OutlinedTextField(value = text, onValueChange = { text = it.take(2000) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Row {
            TextButton(onClick = { vm.saveNote(text, s.review?.completedAt != null) }) { Text(stringResource(R.string.action_save)) }
            if (s.review?.completedAt == null) TextButton(onClick = { vm.saveNote(text, true) }) { Text(stringResource(R.string.review_complete)) }
            else Text(stringResource(R.string.review_completed), Modifier.padding(12.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}
