package de.martin.trainingsplan.feature.exercises

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.gtg.SetSize
import de.martin.trainingsplan.domain.gtg.SetSizeCalculator
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.progression.ProgressionPolicy
import de.martin.trainingsplan.domain.progression.StageDirection
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ChangeStageUseCase
import de.martin.trainingsplan.domain.usecase.SetGtgEnabledUseCase
import de.martin.trainingsplan.domain.usecase.SetSetSizeOverrideUseCase
import de.martin.trainingsplan.ui.nav.ExerciseDetailRoute
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class ExerciseListItem(val exercise: Exercise, val stage: ExerciseStage?, val setSize: SetSize?)

/** /PF6310/ Liste nach Bewegung. */
@HiltViewModel
class ExercisesViewModel @Inject constructor(
    exerciseRepo: ExerciseRepository,
    maxTestRepo: MaxTestRepository,
    settingsRepo: SettingsRepository,
) : ViewModel() {
    val items: StateFlow<List<ExerciseListItem>?> = combine(
        exerciseRepo.observeExercises(),
        exerciseRepo.observeStages(),
        maxTestRepo.observeMaxTests(),
        settingsRepo.observe(),
    ) { exercises, stages, tests, settings ->
        exercises.filter { it.active }.map { ex ->
            ExerciseListItem(
                ex,
                stages.firstOrNull { it.id == ex.currentStageId },
                if (ex.gtgCapable || ex.densityCapable) SetSizeCalculator.resolve(ex, tests, settings) else null,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

sealed interface ExerciseDetailUiState {
    data object Loading : ExerciseDetailUiState
    data class Content(
        val exercise: Exercise,
        val stages: List<ExerciseStage>,
        val setSize: SetSize?,
        val maxTests: List<MaxTest>,
        val changes: List<ProgressionChange>,
        val openRequests: List<MaxTestRequest>,
        val zone: ZoneId,
    ) : ExerciseDetailUiState {
        val currentIndex: Int get() = stages.indexOfFirst { it.id == exercise.currentStageId }
        val canUp: Boolean get() = currentIndex in 0 until stages.lastIndex
        val canDown: Boolean get() = currentIndex > 0
        val maxTestable: Boolean get() = exercise.gtgCapable || exercise.densityCapable
    }
}

sealed interface ExerciseDetailEvent {
    data class AskMaxTest(val exerciseId: String) : ExerciseDetailEvent
}

/**
 * /PF6310/ Übungsdetail: Stufenleiter, Technikhinweise, Stufe hoch/runter (/PF5560/), Max-Verlauf, Satzgröße
 * (berechnet/manuell, zurücksetzen /PF5220/), GtG ein/aus (/LE310/), Stufenwechsel-Historie.
 * Erfüllt /LB110/, /LF400/, /LF408/, /LF504/, /LF190/. Bearbeiten-Modus (/PF5580/): [CatalogEditViewModel] (M8).
 */
@HiltViewModel
class ExerciseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val clock: AppClock,
    exerciseRepo: ExerciseRepository,
    maxTestRepo: MaxTestRepository,
    settingsRepo: SettingsRepository,
    private val changeStage: ChangeStageUseCase,
    private val setOverride: SetSetSizeOverrideUseCase,
    private val setGtgEnabled: SetGtgEnabledUseCase,
) : ViewModel() {
    private val exerciseId = savedStateHandle.toRoute<ExerciseDetailRoute>().exerciseId

    val state: StateFlow<ExerciseDetailUiState> = combine(
        combine(exerciseRepo.observeExercises(), exerciseRepo.observeStages(), ::Pair),
        maxTestRepo.observeMaxTests(),
        exerciseRepo.observeProgressionChanges(exerciseId),
        maxTestRepo.observeOpenRequests(),
        settingsRepo.observe(),
    ) { (exercises, stages), tests, changes, requests, settings ->
        val ex = exercises.firstOrNull { it.id == exerciseId } ?: return@combine ExerciseDetailUiState.Loading as ExerciseDetailUiState
        ExerciseDetailUiState.Content(
            exercise = ex,
            stages = ProgressionPolicy.ordered(stages.filter { it.exerciseId == ex.id }),
            setSize = if (ex.gtgCapable || ex.densityCapable) SetSizeCalculator.resolve(ex, tests, settings) else null,
            maxTests = tests.filter { it.exerciseId == ex.id }.sortedByDescending { it.performedAt },
            changes = changes,
            openRequests = requests.filter { it.exerciseId == ex.id },
            zone = clock.zone(),
        ) as ExerciseDetailUiState
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExerciseDetailUiState.Loading)

    private val _events = Channel<ExerciseDetailEvent>(Channel.BUFFERED)
    val events: Flow<ExerciseDetailEvent> = _events.receiveAsFlow()

    fun step(direction: StageDirection) = viewModelScope.launch {
        val r = runCatching { changeStage.step(exerciseId, direction) }.getOrNull() ?: return@launch
        if (r.askForMaxTest) _events.send(ExerciseDetailEvent.AskMaxTest(exerciseId))
    }

    fun selectStage(stageId: String) = viewModelScope.launch {
        val r = runCatching { changeStage(exerciseId, stageId) }.getOrNull() ?: return@launch
        if (r.askForMaxTest) _events.send(ExerciseDetailEvent.AskMaxTest(exerciseId))
    }

    fun setSetSizeOverride(value: Int?) = viewModelScope.launch { runCatching { setOverride(exerciseId, value) } }

    fun setGtg(enabled: Boolean) = viewModelScope.launch { runCatching { setGtgEnabled(exerciseId, enabled) } }
}
