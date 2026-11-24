package de.martin.trainingsplan.feature.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.activity.ActivityLoad
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.DistanceUnit
import de.martin.trainingsplan.domain.settings.IntensityScale
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ActivityForm
import de.martin.trainingsplan.domain.usecase.ChangeActivityUseCase
import de.martin.trainingsplan.domain.usecase.DuplicateLastActivityUseCase
import de.martin.trainingsplan.domain.usecase.RecoveryHintUseCase
import de.martin.trainingsplan.domain.usecase.SaveActivityUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.activityStatusLabel
import de.martin.trainingsplan.ui.components.areaLabel
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.intensityLabel
import de.martin.trainingsplan.ui.nav.ActivityRoute
import de.martin.trainingsplan.ui.nav.StopwatchRoute
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** Formularzustand (überlebt Prozessneustart nicht; Eingaben sind kurz, /PF6080/ Annahme). */
data class ActivityFormState(
    val id: String? = null,
    val templateId: String? = null,
    val date: LocalDate,
    val timeText: String = "",
    val timeUnknown: Boolean = false,
    val durationMin: Int = 45,
    val intensity: Intensity = Intensity.MEDIUM,
    val effort: Int = 5,
    val distanceText: String = "",
    val note: String = "",
    val status: ActivityStatus? = null,
)

data class ActivityUi(
    val templates: List<ActivityTemplate>,
    val entries: List<ActivityEntry>,
    val form: ActivityFormState,
    val settings: Settings,
    val today: LocalDate,
)

sealed interface ActivityEvent {
    data class Saved(val recoveryHint: Boolean) : ActivityEvent
    data object Invalid : ActivityEvent
    data object Deleted : ActivityEvent
}

/**
 * /PF6350/ Fremdeinheit erfassen/planen: Art als Kacheln, Dauer (Schnellwahl + Feld), Intensität (Segment bzw.
 * Schieber 1–10 nach /LE977/), Datum/Uhrzeit („jetzt" vorbelegt, „Uhrzeit unbekannt"), Strecke (/LE994/), Notiz,
 * „Letzte duplizieren", Bearbeiten-Modus (verschieben, erledigt, nicht stattgefunden, löschen).
 * Erfüllt /LB150/, /LF514/–/LF520/, /LF544/, /LF546/.
 */
@HiltViewModel
class ActivityViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val clock: AppClock,
    private val activityRepo: ActivityRepository,
    settingsRepo: SettingsRepository,
    private val save: SaveActivityUseCase,
    private val duplicate: DuplicateLastActivityUseCase,
    private val change: ChangeActivityUseCase,
    private val recoveryHint: RecoveryHintUseCase,
) : ViewModel() {
    private val route = savedState.toRoute<ActivityRoute>()
    private val today = clock.today()
    private val form = MutableStateFlow(
        ActivityFormState(
            date = route.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today,
            timeText = if (route.date == null || route.date == today.toString()) nowText() else "",
            timeUnknown = route.date != null && route.date != today.toString(),
        ),
    )

    private val _events = Channel<ActivityEvent>(Channel.BUFFERED)
    val events: Flow<ActivityEvent> = _events.receiveAsFlow()

    val state: StateFlow<ActivityUi?> = combine(
        activityRepo.observeTemplates(),
        activityRepo.observeEntries(today.minusDays(1), today.plusDays(14)),
        form,
        settingsRepo.observe(),
    ) { templates, entries, f, s -> ActivityUi(templates.filter { it.active || it.id == f.templateId }, entries, f, s, today) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            val id = route.entryId
            if (id != null) activityRepo.getEntry(id)?.let(::edit)
            else if (form.value.templateId == null) {
                activityRepo.observeTemplates().first().firstOrNull { it.active }?.let { selectTemplate(it) }
            }
        }
    }

    private fun nowText(): String = Formats.time(clock.now(), clock.zone())

    fun edit(e: ActivityEntry) {
        form.value = ActivityFormState(
            id = e.id, templateId = e.templateId, date = e.date,
            timeText = e.startAt?.let { Formats.time(it, clock.zone()) }.orEmpty(), timeUnknown = e.startAt == null,
            durationMin = e.durationMin ?: 45, intensity = e.intensity, effort = e.effort ?: ActivityLoad.effortOf(e.intensity),
            distanceText = e.distanceM?.toString().orEmpty(), note = e.note.orEmpty(), status = e.status,
        )
    }

    fun newEntry() {
        val first = state.value?.templates?.firstOrNull()
        form.value = ActivityFormState(date = today, timeText = nowText())
        first?.let { selectTemplate(it) }
    }

    fun selectTemplate(t: ActivityTemplate) = form.update {
        if (it.id != null) it.copy(templateId = t.id)
        else it.copy(templateId = t.id, durationMin = t.typicalDurationMin, intensity = t.defaultIntensity, effort = ActivityLoad.effortOf(t.defaultIntensity))
    }

    fun update(f: (ActivityFormState) -> ActivityFormState) = form.update(f)

    fun shiftDate(days: Long) = form.update { it.copy(date = it.date.plusDays(days)) }

    fun save() = viewModelScope.launch {
        val f = form.value
        val s = state.value?.settings ?: return@launch
        val templateId = f.templateId ?: return@launch _events.send(ActivityEvent.Invalid)
        val startMin = if (f.timeUnknown) null else parseTime(f.timeText) ?: return@launch _events.send(ActivityEvent.Invalid)
        val scale = s[SettingsCatalog.activitiesIntensityScale]
        val intensity = if (scale == IntensityScale.EFFORT_1_10) ActivityLoad.intensityOfEffort(f.effort) else f.intensity
        val distance = when (s[SettingsCatalog.activitiesDistance]) {
            DistanceUnit.OFF -> null
            DistanceUnit.KM -> f.distanceText.replace(',', '.').toDoubleOrNull()?.let { (it * 1000).toInt() }
            DistanceUnit.M -> f.distanceText.toIntOrNull()
        }
        val entry = runCatching {
            save(
                ActivityForm(
                    id = f.id, templateId = templateId, date = f.date, startMin = startMin, durationMin = f.durationMin, intensity = intensity,
                    effort = if (scale == IntensityScale.EFFORT_1_10) f.effort else null, distanceM = distance, note = f.note, status = f.status,
                ),
            )
        }.getOrNull()
        if (entry == null) {
            _events.send(ActivityEvent.Invalid)
        } else {
            val hint = runCatching { recoveryHint(entry) }.getOrDefault(false)
            _events.send(ActivityEvent.Saved(hint))
            newEntry()
        }
    }

    fun duplicateLast() = viewModelScope.launch {
        val e = runCatching { duplicate() }.getOrNull()
        if (e != null) _events.send(ActivityEvent.Saved(runCatching { recoveryHint(e) }.getOrDefault(false)))
    }

    fun setStatus(status: ActivityStatus) = viewModelScope.launch {
        val id = form.value.id ?: return@launch
        change.setStatus(id, status)
        form.update { it.copy(status = status) }
    }

    fun delete() = viewModelScope.launch {
        val id = form.value.id ?: return@launch
        change.delete(id)
        _events.send(ActivityEvent.Deleted)
        newEntry()
    }

    companion object {
        fun parseTime(text: String): Int? = runCatching {
            val t = LocalTime.parse(text.trim().let { if (it.length == 4 && it[1] == ':') "0$it" else it })
            t.hour * 60 + t.minute
        }.getOrNull()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityScreen(onBack: () -> Unit, onOpenRoute: (Any) -> Unit = {}, vm: ActivityViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            val msg = when (e) {
                is ActivityEvent.Saved -> context.getString(if (e.recoveryHint) R.string.act_recovery_hint else R.string.act_saved)
                ActivityEvent.Invalid -> context.getString(R.string.act_save_invalid)
                ActivityEvent.Deleted -> context.getString(R.string.act_delete)
            }
            snackbar.showSnackbar(msg)
        }
    }
    val s = ui
    Scaffold(
        topBar = {
            AppTopBar(stringResource(if (s?.form?.id != null) R.string.act_edit_title else R.string.title_activity), onBack) {
                de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.ACTIVITIES)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (s == null) return@Scaffold
        val f = s.form
        val scale = s.settings[SettingsCatalog.activitiesIntensityScale]
        val distanceUnit = s.settings[SettingsCatalog.activitiesDistance]
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!s.settings[SettingsCatalog.activitiesEnabled]) item { Text(stringResource(R.string.act_disabled)) }
            item {
                Text(stringResource(R.string.act_choose_type), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                    s.templates.forEach { t -> TemplateTile(t, selected = t.id == f.templateId, modifier = Modifier.weight(1f)) { vm.selectTemplate(t) } }
                }
            }
            item {
                Text(stringResource(R.string.act_duration), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30, 45, 60, 90).forEach { m ->
                        FilterChip(selected = f.durationMin == m, onClick = { vm.update { it.copy(durationMin = m) } }, label = { Text(stringResource(R.string.act_duration_min, m)) })
                    }
                }
                var durText by remember(f.durationMin) { mutableStateOf(f.durationMin.toString()) }
                OutlinedTextField(
                    value = durText,
                    onValueChange = { v -> durText = v.filter(Char::isDigit).take(4); durText.toIntOrNull()?.let { m -> vm.update { it.copy(durationMin = m) } } },
                    label = { Text(stringResource(R.string.act_duration_field)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(stringResource(R.string.act_intensity), style = MaterialTheme.typography.titleMedium)
                if (scale == IntensityScale.EFFORT_1_10) {
                    Text(stringResource(R.string.act_effort, f.effort))
                    Slider(value = f.effort.toFloat(), onValueChange = { v -> vm.update { it.copy(effort = v.toInt().coerceIn(1, 10)) } }, valueRange = 1f..10f, steps = 8)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Intensity.entries.forEach { i ->
                            FilterChip(selected = f.intensity == i, onClick = { vm.update { it.copy(intensity = i) } }, label = { Text(intensityLabel(i)) })
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.shiftDate(-1) }) { Text("‹") }
                    Text(stringResource(R.string.act_date, Formats.date(f.date)), Modifier.weight(1f))
                    TextButton(onClick = { vm.shiftDate(1) }) { Text("›") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = f.timeText,
                        onValueChange = { v -> vm.update { it.copy(timeText = v.take(5), timeUnknown = false) } },
                        label = { Text(stringResource(R.string.act_time_field)) },
                        enabled = !f.timeUnknown,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(selected = f.timeUnknown, onClick = { vm.update { it.copy(timeUnknown = !it.timeUnknown) } }, label = { Text(stringResource(R.string.act_time_unknown)) })
                }
            }
            if (distanceUnit != DistanceUnit.OFF) {
                item {
                    OutlinedTextField(
                        value = f.distanceText,
                        onValueChange = { v -> vm.update { it.copy(distanceText = v.take(8)) } },
                        label = { Text(stringResource(if (distanceUnit == DistanceUnit.KM) R.string.act_distance_km else R.string.act_distance_m)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = f.note,
                    onValueChange = { v -> vm.update { it.copy(note = v.take(2000)) } },
                    label = { Text(stringResource(R.string.act_note)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (f.id != null) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.setStatus(ActivityStatus.DONE) }) { Text(stringResource(R.string.act_mark_done)) }
                        OutlinedButton(onClick = { vm.setStatus(ActivityStatus.NOT_HAPPENED) }) { Text(stringResource(R.string.act_mark_not_happened)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.act_delete)) }
                        TextButton(onClick = vm::newEntry) { Text(stringResource(R.string.act_new)) }
                    }
                    f.status?.let { Text(activityStatusLabel(it), style = MaterialTheme.typography.labelLarge) }
                }
            }
            item { BigActionButton(stringResource(R.string.act_save), onClick = vm::save) }
            if (f.id == null) item { OutlinedButton(onClick = vm::duplicateLast, Modifier.fillMaxWidth()) { Text(stringResource(R.string.act_duplicate)) } }
            // M7 /LF520/ Stoppuhr
            if (f.id == null) {
                item {
                    OutlinedButton(onClick = { onOpenRoute(StopwatchRoute(f.templateId)) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.sw_open)) }
                }
            }
            item { Text(stringResource(R.string.act_list_title), style = MaterialTheme.typography.titleMedium) }
            if (s.entries.isEmpty()) item { Text(stringResource(R.string.act_list_empty)) }
            items(s.entries.sortedWith(compareBy({ it.date }, { it.startAt })), key = { it.id }) { e ->
                val t = s.templates.firstOrNull { it.id == e.templateId }
                EntryRow(e, t) { vm.edit(e) }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.act_delete_confirm)) },
            confirmButton = { TextButton(onClick = { vm.delete(); confirmDelete = false }) { Text(stringResource(R.string.act_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
fun TemplateTile(t: ActivityTemplate, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier.heightIn(min = 64.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(t.colorArgb)))
            Text(builtinText(t.name), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Zeile einer Fremdeinheit (Art, Datum/Uhrzeit, Dauer, Intensität, Status, Belastungshinweis; /LF534/). */
@Composable
fun EntryRow(e: ActivityEntry, t: ActivityTemplate?, showDate: Boolean = true, onClick: () -> Unit) {
    val zone = runCatching { java.time.ZoneId.of(e.zoneId) }.getOrDefault(java.time.ZoneId.systemDefault())
    val time = e.startAt?.let { Formats.time(it, zone) } ?: stringResource(R.string.act_entry_no_time)
    val what = builtinText(t?.name)
    val title = if (showDate) "${Formats.shortDate(e.date)} $what" else what
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.act_entry_row, title, time, stringResource(R.string.act_duration_min, e.durationMin ?: t?.typicalDurationMin ?: 0), intensityLabel(e.intensity)),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(activityStatusLabel(e.status), style = MaterialTheme.typography.bodySmall)
            if (t != null && e.counts) {
                val high = ActivityLoad.highAreas(e, t)
                if (high.isNotEmpty()) Text(stringResource(R.string.act_high_load, high.map { areaLabel(it) }.joinToString(", ")), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
