package de.martin.trainingsplan.feature.settings

import de.martin.trainingsplan.domain.settings.SettingsCatalog
import kotlinx.coroutines.flow.map
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingKey
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.usecase.DomainEvent
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.ui.nav.SettingsGroupRoute
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** /PF6320/ Einstellungen: Gruppen und Suche. */
@HiltViewModel
class SettingsViewModel @Inject constructor(settingsRepo: SettingsRepository) : ViewModel() {
    val settings: StateFlow<Settings?> = settingsRepo.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/**
 * /PF6320/ /PF7001/ /PF7002/ Eine Einstellungsgruppe mit generischen Editoren je Typ, „zurücksetzen" je Eintrag
 * und je Gruppe (mit Bestätigung). Ungültige Werte werden abgelehnt (Validierung im Repository).
 */
@HiltViewModel
class SettingsGroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val settingsRepo: SettingsRepository,
    private val bus: DomainEventBus,
    private val resetGroupUc: de.martin.trainingsplan.domain.usecase.ResetSettingsGroupUseCase,
    profileRepo: de.martin.trainingsplan.domain.repo.ProfileRepository,
    private val setProgramStartUc: de.martin.trainingsplan.domain.usecase.SetProgramStartUseCase,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<SettingsGroupRoute>()
    val group: SettingGroup = runCatching { SettingGroup.valueOf(route.group) }.getOrDefault(SettingGroup.WEEK_PLAN)
    val highlightKey: String? = route.highlightKey

    val settings: StateFlow<Settings?> = settingsRepo.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** /LE090/ Programm-Startdatum. */
    val programStart: StateFlow<java.time.LocalDate?> = profileRepo.observe().map { it?.programStartDate }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Liefert über [rejected] eine Meldung, wenn das Datum mehr als ein Jahr in der Zukunft liegt. */
    fun setProgramStart(date: java.time.LocalDate) = viewModelScope.launch {
        if (!setProgramStartUc(date)) _rejected.send(SettingsCatalog.firstDayOfWeek)
    }

    private val _rejected = Channel<SettingKey<*>>(Channel.BUFFERED)
    val rejected: Flow<SettingKey<*>> = _rejected.receiveAsFlow()

    fun set(key: SettingKey<*>, value: Any?) = viewModelScope.launch {
        if (settingsRepo.setAny(key, value)) bus.emit(DomainEvent.SettingsChanged) else _rejected.send(key)
    }

    fun reset(key: SettingKey<*>) = viewModelScope.launch {
        settingsRepo.reset(key)
        bus.emit(DomainEvent.SettingsChanged)
    }

    /** /PF7002/ inkl. Tabellenwerte (Seed) und Wochenplan; `deactivateCustom` nach Rückfrage. */
    fun resetGroup(deactivateCustom: Boolean) = viewModelScope.launch {
        runCatching { resetGroupUc(group, deactivateCustom) }
    }
}
