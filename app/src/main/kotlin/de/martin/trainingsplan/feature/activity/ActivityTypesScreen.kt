package de.martin.trainingsplan.feature.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.LoadArea
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.LoadProfile
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.usecase.Ids
import de.martin.trainingsplan.domain.usecase.SaveActivityTemplateUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.areaLabel
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.intensityLabel
import de.martin.trainingsplan.ui.components.loadLabel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Feste Farbpalette für Aktivitätsarten (/PF6370/). */
private val PALETTE = listOf(0xFF0288D1, 0xFF7CB342, 0xFFF4511E, 0xFF6D4C41, 0xFF757575, 0xFFC62828, 0xFF8E24AA, 0xFF00897B).map { it.toInt() }

/** /PF6370/ Aktivitätsarten verwalten. Erfüllt /LB160/, /LF510/, /LF512/, /LE972/–/LE976/, /LE985/. */
@HiltViewModel
class ActivityTypesViewModel @Inject constructor(
    repo: ActivityRepository,
    private val save: SaveActivityTemplateUseCase,
) : ViewModel() {
    val templates: StateFlow<List<ActivityTemplate>?> = repo.observeTemplates().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _messages = Channel<Int>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun save(t: ActivityTemplate, onOk: () -> Unit) = viewModelScope.launch {
        if (save(t)) onOk() else _messages.send(R.string.types_invalid)
    }

    fun delete(id: String) = viewModelScope.launch {
        _messages.send(if (save.delete(id)) R.string.types_deleted else R.string.types_deactivated)
    }

    fun newTemplate(name: String) = ActivityTemplate(
        Ids.newId(), null, name, "other", PALETTE[(templates.value?.size ?: 0) % PALETTE.size], LoadProfile(endurance = LoadLevel.LIGHT),
        45, Intensity.MEDIUM, 60, 0, 1, true, (templates.value?.maxOfOrNull { it.sortOrder } ?: 0) + 10,
    )
}

@Composable
fun ActivityTypesScreen(onBack: () -> Unit, vm: ActivityTypesViewModel = hiltViewModel()) {
    val list by vm.templates.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ActivityTemplate?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val newName = stringResource(R.string.types_new_name)
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_activity_types), onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list.orEmpty(), key = { it.id }) { t ->
                Card(Modifier.fillMaxWidth().clickable { editing = t }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(16.dp).clip(CircleShape).background(Color(t.colorArgb)))
                        Column(Modifier.weight(1f)) {
                            Text(builtinText(t.name) + if (!t.active) " (" + stringResource(R.string.types_inactive) + ")" else "", style = MaterialTheme.typography.titleSmall)
                            Text(
                                LoadArea.entries.filter { t.profile[it] != LoadLevel.NONE }.map { "${areaLabel(it)} ${loadLabel(t.profile[it])}" }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(stringResource(R.string.types_summary, t.typicalDurationMin, t.bufferBeforeMin, t.bufferAfterMin, t.loweringSteps), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item { OutlinedButton(onClick = { editing = vm.newTemplate(newName) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.types_add)) } }
        }
    }
    editing?.let { t ->
        TemplateEditor(
            initial = t,
            onSave = { vm.save(it) { editing = null } },
            onDelete = if (list.orEmpty().any { it.id == t.id }) ({ vm.delete(t.id); editing = null }) else null,
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun TemplateEditor(initial: ActivityTemplate, onSave: (ActivityTemplate) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var t by remember(initial.id) { mutableStateOf(initial) }
    var name by remember(initial.id) { mutableStateOf(if (initial.name.startsWith("res:")) "" else initial.name) }
    val builtinName = builtinText(initial.name)
    fun intField(v: Int) = v.toString()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_activity_types)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name.ifEmpty { if (initial.name.startsWith("res:")) builtinName else "" },
                    onValueChange = { name = it.take(30) },
                    label = { Text(stringResource(R.string.types_name)) },
                    singleLine = true,
                )
                Text(stringResource(R.string.types_profile), style = MaterialTheme.typography.titleSmall)
                LoadArea.entries.forEach { area ->
                    Text(areaLabel(area), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LoadLevel.entries.forEach { l ->
                            FilterChip(selected = t.profile[area] == l, onClick = { t = t.copy(profile = t.profile.with(area, l)) }, label = { Text(loadLabel(l)) })
                        }
                    }
                }
                NumberField(stringResource(R.string.types_typical_duration), intField(t.typicalDurationMin)) { v -> v?.let { t = t.copy(typicalDurationMin = it) } }
                Text(stringResource(R.string.types_default_intensity), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Intensity.entries.forEach { i -> FilterChip(selected = t.defaultIntensity == i, onClick = { t = t.copy(defaultIntensity = i) }, label = { Text(intensityLabel(i)) }) }
                }
                NumberField(stringResource(R.string.types_buffer_before), intField(t.bufferBeforeMin)) { v -> v?.let { t = t.copy(bufferBeforeMin = it) } }
                NumberField(stringResource(R.string.types_buffer_after), intField(t.bufferAfterMin)) { v -> v?.let { t = t.copy(bufferAfterMin = it) } }
                Text(stringResource(R.string.types_lowering), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0..2).forEach { n -> FilterChip(selected = t.loweringSteps == n, onClick = { t = t.copy(loweringSteps = n) }, label = { Text(n.toString()) }) }
                }
                Text(stringResource(R.string.types_color), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PALETTE.forEach { c ->
                        Box(
                            Modifier.size(if (t.colorArgb == c) 32.dp else 24.dp).clip(CircleShape).background(Color(c)).clickable { t = t.copy(colorArgb = c) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.types_active), Modifier.weight(1f))
                    Switch(checked = t.active, onCheckedChange = { t = t.copy(active = it) })
                }
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.act_delete)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val finalName = if (name.isBlank() && initial.name.startsWith("res:")) initial.name else name
                onSave(t.copy(name = finalName))
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun NumberField(label: String, value: String, onValue: (Int?) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { v -> text = v.filter(Char::isDigit).take(4); onValue(text.toIntOrNull()) },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
    )
}
