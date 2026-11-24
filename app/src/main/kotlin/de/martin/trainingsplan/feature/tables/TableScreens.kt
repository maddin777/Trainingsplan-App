package de.martin.trainingsplan.feature.tables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayScope
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.QuietKind
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.ReminderConfigRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.settings.WindowMode
import de.martin.trainingsplan.domain.usecase.DomainEvent
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.domain.usecase.Ids
import de.martin.trainingsplan.domain.usecase.SaveAppointmentUseCase
import de.martin.trainingsplan.domain.usecase.SaveReminderConfigUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.DaysMaskChips
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.TimeStepper
import de.martin.trainingsplan.ui.components.ValueStepper
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.optionLabel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ============================================================================================ Feste Termine

@HiltViewModel
class AppointmentsViewModel @Inject constructor(
    private val repo: AppointmentRepository,
    private val save: SaveAppointmentUseCase,
    private val bus: DomainEventBus,
) : ViewModel() {
    val appointments: StateFlow<List<FixedAppointment>?> = repo.observeFixedAppointments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _rejected = Channel<Unit>(Channel.CONFLATED)
    val rejected = _rejected.receiveAsFlow()

    fun update(a: FixedAppointment) = viewModelScope.launch { if (!save(a)) _rejected.send(Unit) }

    fun add(name: String) = update(FixedAppointment(Ids.newId(), name, true, 1, 18 * 60, 19 * 60, 0, 0))

    fun delete(id: String) = viewModelScope.launch {
        repo.deleteAppointment(id)
        bus.emit(DomainEvent.AppointmentsChanged(null))
    }
}

/**
 * /PF7110/–/PF7160/ Feste Fremdtermine bearbeiten: aktiv, Wochentage, Beginn/Ende (15-Min-Raster, Ende > Beginn),
 * Puffer vor (0–300) / nach (0–180), weitere Termine anlegen/löschen (eingebauter Termin nicht löschbar).
 */
@Composable
fun AppointmentsScreen(onBack: () -> Unit, vm: AppointmentsViewModel = hiltViewModel()) {
    val list by vm.appointments.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val invalid = stringResource(R.string.settings_invalid)
    val newName = stringResource(R.string.appt_new_name)
    LaunchedEffect(Unit) { vm.rejected.collect { snackbar.showSnackbar(invalid) } }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_appointments), onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list.orEmpty(), key = { it.id }) { a ->
                SectionCard(builtinText(a.name)) {
                    if (!a.name.startsWith("res:")) {
                        OutlinedTextField(
                            value = a.name, onValueChange = { vm.update(a.copy(name = it.take(40))) },
                            label = { Text(stringResource(R.string.appt_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.appt_active), Modifier.weight(1f))
                        Switch(checked = a.active, onCheckedChange = { vm.update(a.copy(active = it)) })
                    }
                    Text(stringResource(R.string.appt_days), style = MaterialTheme.typography.bodyMedium)
                    DaysMaskChips(a.daysMask) { vm.update(a.copy(daysMask = it)) }
                    TimeStepper(stringResource(R.string.appt_start), a.startMin, max = a.endMin - 15) { vm.update(a.copy(startMin = it)) }
                    TimeStepper(stringResource(R.string.appt_end), a.endMin, min = a.startMin + 15, max = 1425) { vm.update(a.copy(endMin = it)) }
                    ValueStepper(
                        stringResource(R.string.appt_buffer_before), stringResource(R.string.unit_min, a.bufferBeforeMin),
                        a.bufferBeforeMin >= 15, a.bufferBeforeMin <= 285,
                        { vm.update(a.copy(bufferBeforeMin = a.bufferBeforeMin - 15)) }, { vm.update(a.copy(bufferBeforeMin = a.bufferBeforeMin + 15)) },
                    )
                    ValueStepper(
                        stringResource(R.string.appt_buffer_after), stringResource(R.string.unit_min, a.bufferAfterMin),
                        a.bufferAfterMin >= 15, a.bufferAfterMin <= 165,
                        { vm.update(a.copy(bufferAfterMin = a.bufferAfterMin - 15)) }, { vm.update(a.copy(bufferAfterMin = a.bufferAfterMin + 15)) },
                    )
                    if (!a.name.startsWith("res:")) {
                        TextButton(onClick = { vm.delete(a.id) }) { Text(stringResource(R.string.appt_delete)) }
                    }
                }
            }
            item { OutlinedButton(onClick = { vm.add(newName) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.appt_add)) } }
        }
    }
}

// ============================================================================================ Zeitfenster/Ruhezeiten

@HiltViewModel
class ReminderWindowsViewModel @Inject constructor(
    configRepo: ReminderConfigRepository,
    settingsRepo: SettingsRepository,
    private val save: SaveReminderConfigUseCase,
) : ViewModel() {
    val windows = configRepo.observeWindows().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val quiet = configRepo.observeQuietPeriods().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val mode = settingsRepo.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _rejected = Channel<Unit>(Channel.CONFLATED)
    val rejected = _rejected.receiveAsFlow()

    private fun result(ok: Boolean) = viewModelScope.launch { if (!ok) _rejected.send(Unit) }

    fun saveWindow(w: ReminderWindow) = viewModelScope.launch { result(save.saveWindow(w)) }
    fun deleteWindow(id: String) = viewModelScope.launch { result(save.deleteWindow(id)) }
    fun addWindow(scope: DayScope) = saveWindow(ReminderWindow(Ids.newId(), scope, 20 * 60, 20 * 60 + 30, sortOrder = 100))
    fun saveQuiet(q: QuietPeriod) = viewModelScope.launch { result(save.saveQuiet(q)) }
    fun deleteQuiet(id: String) = viewModelScope.launch { save.deleteQuiet(id) }
    fun addQuiet() = saveQuiet(QuietPeriod(Ids.newId(), QuietKind.CUSTOM, 0x7F, 13 * 60, 14 * 60))
}

/** Geltungsbereiche je Modus /LE942/. */
fun scopesFor(mode: WindowMode): List<DayScope> = when (mode) {
    WindowMode.SAME -> listOf(DayScope.ALL)
    WindowMode.WEEKDAY_WEEKEND -> listOf(DayScope.WEEKDAY, DayScope.WEEKEND, DayScope.ALL)
    WindowMode.PER_DAY -> listOf(DayScope.MON, DayScope.TUE, DayScope.WED, DayScope.THU, DayScope.FRI, DayScope.SAT, DayScope.SUN, DayScope.ALL)
}

@Composable
private fun scopeLabel(s: DayScope): String = when (s) {
    DayScope.ALL -> stringResource(R.string.scope_all)
    DayScope.WEEKDAY -> stringResource(R.string.scope_weekday)
    DayScope.WEEKEND -> stringResource(R.string.scope_weekend)
    else -> stringResource(
        listOf(
            R.string.weekday_short_1, R.string.weekday_short_2, R.string.weekday_short_3, R.string.weekday_short_4,
            R.string.weekday_short_5, R.string.weekday_short_6, R.string.weekday_short_7,
        )[s.ordinal - DayScope.MON.ordinal],
    )
}

/**
 * /PF7942/ Zeitfenster je Geltungsbereich (Modus /LE942/: gleich / Werktag–Wochenende / je Wochentag; fehlt ein
 * Bereich, gelten die Fenster „Alle Tage"), /PF7944/ Nachtruhe, /PF7946/ weitere Ruhezeiten (über Mitternacht erlaubt).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderWindowsScreen(onBack: () -> Unit, vm: ReminderWindowsViewModel = hiltViewModel()) {
    val windows by vm.windows.collectAsStateWithLifecycle()
    val quiet by vm.quiet.collectAsStateWithLifecycle()
    val settings by vm.mode.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val invalid = stringResource(R.string.settings_invalid)
    LaunchedEffect(Unit) { vm.rejected.collect { snackbar.showSnackbar(invalid) } }
    val mode = settings?.get(SettingsCatalog.remindersWindowMode) ?: WindowMode.SAME

    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_windows), onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(optionLabel(mode), style = MaterialTheme.typography.labelLarge) }
            scopesFor(mode).forEach { scope ->
                val list = windows.orEmpty().filter { it.dayScope == scope }.sortedBy { it.startMin }
                item(key = "scope-$scope") {
                    SectionCard(stringResource(R.string.win_windows, scopeLabel(scope))) {
                        list.forEach { w ->
                            TimeStepper(stringResource(R.string.appt_start), w.startMin, max = w.endMin - 15) { vm.saveWindow(w.copy(startMin = it)) }
                            TimeStepper(stringResource(R.string.appt_end), w.endMin, min = w.startMin + 15) { vm.saveWindow(w.copy(endMin = it)) }
                            TextButton(onClick = { vm.deleteWindow(w.id) }) { Text(stringResource(R.string.win_delete)) }
                        }
                        OutlinedButton(onClick = { vm.addWindow(scope) }) { Text(stringResource(R.string.win_add)) }
                    }
                }
            }
            item { Text(stringResource(R.string.win_quiet), style = MaterialTheme.typography.titleMedium) }
            items(quiet.orEmpty(), key = { it.id }) { q ->
                SectionCard(stringResource(if (q.kind == QuietKind.NIGHT) R.string.win_night else R.string.win_custom)) {
                    TimeStepper(stringResource(R.string.appt_start), q.startMin) { vm.saveQuiet(q.copy(startMin = it)) }
                    TimeStepper(stringResource(R.string.appt_end), q.endMin) { vm.saveQuiet(q.copy(endMin = it)) }
                    if (q.kind == QuietKind.CUSTOM) {
                        DaysMaskChips(q.daysMask) { vm.saveQuiet(q.copy(daysMask = it)) }
                        TextButton(onClick = { vm.deleteQuiet(q.id) }) { Text(stringResource(R.string.win_quiet_delete)) }
                    }
                }
            }
            item { OutlinedButton(onClick = vm::addQuiet, Modifier.fillMaxWidth()) { Text(stringResource(R.string.win_quiet_add)) } }
        }
    }
}

@Suppress("unused")
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScopeChips(selected: DayScope, options: List<DayScope>, onSelect: (DayScope) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { s -> FilterChip(selected = s == selected, onClick = { onSelect(s) }, label = { Text(scopeLabel(s)) }) }
    }
}
