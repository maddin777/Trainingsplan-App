package de.martin.trainingsplan.feature.maxtest

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.ProgressionReason
import de.martin.trainingsplan.domain.progression.ProgressionPolicy
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.usecase.ChangeStageUseCase
import de.martin.trainingsplan.domain.usecase.MaxTestResult
import de.martin.trainingsplan.domain.usecase.RecordMaxTestUseCase
import de.martin.trainingsplan.ui.nav.MaxTestRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Eingabezustand des Max-Tests (überlebt Rotation über das ViewModel). */
data class MaxTestForm(
    val exerciseId: String?,
    val stageId: String? = null,
    val mode: InputMode = InputMode.COUNTER,
    val count: Int = 0,
    val numberText: String = "",
    val result: MaxTestResult? = null,
    val suggestionHandled: Boolean = false,
) {
    val reps: Int? get() = if (mode == InputMode.COUNTER) count else numberText.toIntOrNull()?.takeIf { it in 0..RecordMaxTestUseCase.MAX_REPS }
}

data class MaxTestUiState(
    val options: List<Exercise> = emptyList(),
    val exercise: Exercise? = null,
    val stages: List<ExerciseStage> = emptyList(),
    val stage: ExerciseStage? = null,
    val form: MaxTestForm = MaxTestForm(null),
    val openRequests: List<Pair<MaxTestRequest, Exercise>> = emptyList(),
    val loading: Boolean = true,
)

/**
 * /PF6280/ /PF5230/ Max-Test: Übung + Stufe (änderbar), Hinweis „nur saubere Wiederholungen", Zähler (+1/−1)
 * oder Zahleneingabe, Ergebnis mit Formel, Progressionsvorschlag (/PF5560/), Liste offener Max-Tests.
 * Erfüllt /LB080/, /LF170/, /LF220/, /LF410/.
 */
@HiltViewModel
class MaxTestViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    exerciseRepo: ExerciseRepository,
    maxTestRepo: MaxTestRepository,
    private val recordMaxTest: RecordMaxTestUseCase,
    private val changeStage: ChangeStageUseCase,
) : ViewModel() {

    private val form = MutableStateFlow(MaxTestForm(savedStateHandle.toRoute<MaxTestRoute>().exerciseId))

    val state: StateFlow<MaxTestUiState> = combine(
        form,
        exerciseRepo.observeExercises(),
        exerciseRepo.observeStages(),
        maxTestRepo.observeOpenRequests(),
    ) { f, exercises, stages, requests ->
        val options = exercises.filter { it.active && (it.gtgCapable || it.densityCapable) }
        val requested = requests.firstOrNull()?.exerciseId
        val ex = options.firstOrNull { it.id == f.exerciseId }
            ?: options.firstOrNull { it.id == requested }
            ?: options.firstOrNull()
        val exStages = ProgressionPolicy.ordered(stages.filter { it.exerciseId == ex?.id })
        val stage = exStages.firstOrNull { it.id == f.stageId } ?: exStages.firstOrNull { it.id == ex?.currentStageId }
        MaxTestUiState(
            options = options,
            exercise = ex,
            stages = exStages,
            stage = stage,
            form = f,
            openRequests = requests.mapNotNull { r -> exercises.firstOrNull { it.id == r.exerciseId }?.let { r to it } },
            loading = false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MaxTestUiState())

    fun selectExercise(id: String) = form.update { MaxTestForm(exerciseId = id, mode = it.mode) }
    fun selectStage(id: String) = form.update { it.copy(stageId = id) }
    fun setMode(mode: InputMode) = form.update { it.copy(mode = mode) }
    fun increment() = form.update { it.copy(count = (it.count + 1).coerceAtMost(RecordMaxTestUseCase.MAX_REPS)) }
    fun decrement() = form.update { it.copy(count = (it.count - 1).coerceAtLeast(0)) }
    fun setNumber(text: String) = form.update { it.copy(numberText = text.filter(Char::isDigit).take(3)) }
    fun newTest() = form.update { MaxTestForm(exerciseId = it.exerciseId, mode = it.mode) }

    fun save() = viewModelScope.launch {
        val s = state.value
        val ex = s.exercise ?: return@launch
        val stage = s.stage ?: return@launch
        val reps = s.form.reps ?: return@launch
        val r = runCatching { recordMaxTest(ex.id, stage.id, reps, s.form.mode) }.getOrNull() ?: return@launch
        form.update { it.copy(result = r, exerciseId = ex.id, stageId = stage.id) }
    }

    /** Vorschlag übernehmen (nie automatisch, /PF5560/). */
    fun applySuggestion(stageId: String, up: Boolean) = viewModelScope.launch {
        val exId = state.value.exercise?.id ?: return@launch
        runCatching { changeStage(exId, stageId, if (up) ProgressionReason.SUGGESTION_UP else ProgressionReason.SUGGESTION_DOWN) }
        form.update { it.copy(suggestionHandled = true) }
    }

    fun dismissSuggestion() = form.update { it.copy(suggestionHandled = true) }
}
