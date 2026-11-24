package de.martin.trainingsplan.feature.week

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.usecase.SaveWeekTemplateUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

/** Bearbeitungszustand des Wochenplans. */
sealed interface WeekEditUiState {
    data object Loading : WeekEditUiState
    data class Content(
        val days: List<TemplateDay>,
        val shockOptions: List<Exercise>,
        val densityOptions: List<Exercise>,
        val defaultAppliesFrom: ChangeAppliesFrom,
        val depthJumpLocked: Boolean,
    ) : WeekEditUiState
}

/**
 * /PF6220/ „Bearbeiten": Belegung je Wochentag (/LE010/–/LE070/), Schock-Übung je schwerem Tag (/LE620/),
 * Dichteblock-Übung je mittlerem Tag (/LE520/), „gilt ab" (/PF5020/, /LE095/). Erfüllt /LF010/, /LF030/.
 */
@HiltViewModel
class WeekEditViewModel @Inject constructor(
    private val planRepo: PlanRepository,
    private val exerciseRepo: ExerciseRepository,
    private val settingsRepo: SettingsRepository,
    private val saveWeekTemplate: SaveWeekTemplateUseCase,
    private val shockUseCases: de.martin.trainingsplan.domain.usecase.ShockUseCases,
) : ViewModel() {

    private val _state = MutableStateFlow<WeekEditUiState>(WeekEditUiState.Loading)
    val state: StateFlow<WeekEditUiState> = _state

    private val _saved = Channel<LocalDate>(Channel.BUFFERED)
    val saved: Flow<LocalDate> = _saved.receiveAsFlow()

    init {
        viewModelScope.launch {
            val templates = planRepo.observeTemplates().first()
            val latest = templates.maxByOrNull { it.validFrom }
            val days = DayOfWeek.entries.map { dow -> latest?.day(dow) ?: TemplateDay(dow, DayType.REST) }
            val exercises = exerciseRepo.observeExercises().first().filter { it.active }
            val settings = settingsRepo.current()
            // /PF5530/ Niedersprung nach Grundlagenwochen oder manueller Freischaltung.
            val depthJumpUnlocked = runCatching { shockUseCases.observeDepthJump().first().unlocked }.getOrDefault(false)
            _state.value = WeekEditUiState.Content(
                days = days,
                shockOptions = exercises.filter { it.movement == Movement.PLYO },
                densityOptions = exercises.filter { it.densityCapable },
                defaultAppliesFrom = settings[SettingsCatalog.changeAppliesFrom],
                depthJumpLocked = !depthJumpUnlocked,
            )
        }
    }

    private fun updateDay(dow: DayOfWeek, f: (TemplateDay) -> TemplateDay) = _state.update { s ->
        if (s !is WeekEditUiState.Content) s else s.copy(days = s.days.map { if (it.dayOfWeek == dow) f(it) else it })
    }

    fun setType(dow: DayOfWeek, type: DayType) = updateDay(dow) { d ->
        when (type) {
            DayType.HEAVY -> d.copy(dayType = type, shockExerciseId = d.shockExerciseId ?: DEFAULT_SHOCK)
            DayType.MEDIUM -> d.copy(
                dayType = type,
                densityMode = if (d.densityMode == DensityMode.NONE) DensityMode.FIXED else d.densityMode,
                densityExerciseId = d.densityExerciseId ?: DEFAULT_DENSITY,
            )
            else -> d.copy(dayType = type)
        }
    }

    fun setShock(dow: DayOfWeek, exerciseId: String?) = updateDay(dow) { it.copy(shockExerciseId = exerciseId) }

    fun setDensityMode(dow: DayOfWeek, mode: DensityMode) = updateDay(dow) { d ->
        d.copy(
            densityMode = mode,
            densityExerciseId = d.densityExerciseId ?: DEFAULT_DENSITY,
            densityAltExerciseId = if (mode == DensityMode.ALTERNATE) d.densityAltExerciseId ?: "ex-pull" else d.densityAltExerciseId,
        )
    }

    fun setDensityExercise(dow: DayOfWeek, exerciseId: String) = updateDay(dow) { it.copy(densityExerciseId = exerciseId) }
    fun setDensityAltExercise(dow: DayOfWeek, exerciseId: String) = updateDay(dow) { it.copy(densityAltExerciseId = exerciseId) }

    fun save(appliesFrom: ChangeAppliesFrom) = viewModelScope.launch {
        val s = _state.value as? WeekEditUiState.Content ?: return@launch
        val validFrom = saveWeekTemplate(s.days, appliesFrom)
        _saved.send(validFrom)
    }

    companion object {
        const val DEFAULT_SHOCK = "ex-jump-squat"
        const val DEFAULT_DENSITY = "ex-bss"
    }
}
