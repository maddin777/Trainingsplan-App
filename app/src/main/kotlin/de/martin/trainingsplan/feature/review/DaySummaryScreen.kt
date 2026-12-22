package de.martin.trainingsplan.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.plan.DayProgram
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.stats.CompletionCalculator
import de.martin.trainingsplan.domain.stats.PeriodSummary
import de.martin.trainingsplan.domain.stats.Summaries
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.ObserveTrainingLogsUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.DayTypeBand
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.nav.DaySummaryRoute
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class DaySummaryUi(val program: DayProgram, val completion: Double?, val summary: PeriodSummary, val exercises: Map<String, Exercise>)

/** /PF6120/ Tageszusammenfassung nach der Einheit (Ende der Kette Schock → Leitern → BSS). Erfüllt /LB210/. */
@HiltViewModel
class DaySummaryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    clock: AppClock,
    observeContext: ObservePlanContextUseCase,
    observeLogs: ObserveTrainingLogsUseCase,
    exerciseRepo: ExerciseRepository,
    activityRepo: ActivityRepository,
) : ViewModel() {
    private val date: LocalDate = savedState.toRoute<DaySummaryRoute>().date?.let { LocalDate.parse(it) } ?: clock.today()
    val state: StateFlow<DaySummaryUi?> = combine(
        observeContext(date, date),
        observeLogs(date, date),
        exerciseRepo.observeExercises(),
        activityRepo.observeTemplates(),
    ) { ctx, logs, ex, t ->
        val program = ctx.program(date)
        DaySummaryUi(program, CompletionCalculator.compute(program, logs), Summaries.of(date, date, logs, t.associateBy { it.id }), ex.associateBy { it.id })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun DaySummaryScreen(onBack: () -> Unit, vm: DaySummaryViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_day_summary), onBack) }) { padding ->
        val s = ui ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(Formats.date(s.program.date), style = MaterialTheme.typography.titleMedium)
            DayTypeBand(
                s.program.effective.type,
                subtitle = stringResource(R.string.summary_completion, s.completion?.let { stringResource(R.string.history_completion, (it * 100).toInt()) } ?: stringResource(R.string.history_no_value)),
            )
            SectionCard(stringResource(R.string.summary_blocks)) {
                s.program.blocks.forEach { b ->
                    val title = when (b) {
                        is ProgramBlock.Gtg -> R.string.block_gtg
                        is ProgramBlock.Shock -> R.string.block_shock
                        is ProgramBlock.Ladder -> R.string.block_ladder
                        is ProgramBlock.Bss -> R.string.block_bss
                        is ProgramBlock.Density -> R.string.block_density
                        is ProgramBlock.TechCheck -> R.string.block_tech_check
                        is ProgramBlock.SetBlock -> R.string.block_sets
                        else -> null
                    }
                    if (title != null) {
                        val status = stringResource(
                            when (b.status) {
                                ItemStatus.OPEN -> R.string.status_open
                                ItemStatus.DONE -> R.string.status_done
                                ItemStatus.SKIPPED_TODAY -> R.string.status_skipped
                                ItemStatus.DROPPED -> R.string.status_dropped
                            },
                        )
                        Text("${stringResource(title)} · $status")
                    }
                }
            }
            SectionCard(stringResource(R.string.review_totals)) {
                val sum = s.summary
                sum.gtgSets.forEach { (id, n) -> Text(stringResource(R.string.review_gtg, builtinText(s.exercises[id]?.name), n)) }
                listOf(Movement.PUSH to R.string.movement_push, Movement.PULL to R.string.movement_pull).forEach { (m, label) ->
                    sum.ladderReps[m]?.let { Text(stringResource(R.string.review_ladder, stringResource(label), it, 0).substringBefore(" (")) }
                }
                sum.densitySets.forEach { (id, n) -> Text(stringResource(R.string.review_density, builtinText(s.exercises[id]?.name), n, 0).substringBefore(" (")) }
                Text(stringResource(R.string.review_shock, sum.shockSessions, sum.shockSets))
                Text(stringResource(R.string.review_bss, sum.bssSets))
            }
            BigActionButton(stringResource(R.string.action_to_today), onClick = onBack)
        }
    }
}
