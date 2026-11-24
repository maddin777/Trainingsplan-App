package de.martin.trainingsplan.feature.exercises

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.progression.StageDirection
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.InfoRow
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText

@Composable
private fun movementLabel(m: Movement): String = stringResource(
    when (m) {
        Movement.PUSH -> R.string.movement_push
        Movement.PULL -> R.string.movement_pull
        Movement.LEGS -> R.string.movement_legs
        Movement.PLYO -> R.string.movement_plyo
    },
)

/** /PF6310/ Liste der Übungen nach Bewegung. */
@Composable
fun ExercisesScreen(
    onOpen: (String) -> Unit,
    onMaxTest: () -> Unit,
    vm: ExercisesViewModel = hiltViewModel(),
    editVm: CatalogEditViewModel = hiltViewModel(),
) {
    val items by vm.items.collectAsStateWithLifecycle()
    val editing by editVm.editMode.collectAsStateWithLifecycle()
    val snackbar = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { editVm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    Scaffold(
        topBar = {
            AppTopBar(stringResource(R.string.nav_exercises)) {
                TextButton(onClick = editVm::toggleEdit) { Text(stringResource(if (editing) R.string.ex_edit_done else R.string.ex_edit)) }
            }
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        val list = items
        if (editing) {
            // M8 /PF5580/ Bearbeiten-Modus
            ExerciseEditList(editVm, onOpen, Modifier.padding(padding))
        } else if (list == null) {
            LoadingBox()
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { OutlinedButton(onClick = onMaxTest, Modifier.fillMaxWidth()) { Text(stringResource(R.string.title_max_test)) } }
                list.groupBy { it.exercise.movement }.toSortedMap().forEach { (movement, group) ->
                    item(key = movement.name) {
                        Text(movementLabel(movement), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(group, key = { it.exercise.id }) { item ->
                        Card(Modifier.fillMaxWidth().clickable { onOpen(item.exercise.id) }) {
                            Column(Modifier.padding(16.dp)) {
                                Text(builtinText(item.exercise.name), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.exercise_stage, builtinText(item.stage?.name)), style = MaterialTheme.typography.bodyMedium)
                                item.setSize?.let {
                                    Text(
                                        if (it.isManual) stringResource(R.string.gtg_set_size_manual, it.value) else stringResource(R.string.gtg_set_size, it.value),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (item.exercise.gtgCapable) {
                                    Text(
                                        stringResource(if (item.exercise.gtgEnabled) R.string.exercise_gtg_on else R.string.exercise_gtg_off),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** /PF6310/ Übungsdetail mit Stufenleiter. */
@Composable
fun ExerciseDetailScreen(
    onBack: () -> Unit,
    onMaxTest: (String?) -> Unit,
    vm: ExerciseDetailViewModel = hiltViewModel(),
    editVm: CatalogEditViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var askMaxTestFor by rememberSaveable { mutableStateOf<String?>(null) }
    var editOverride by rememberSaveable { mutableStateOf(false) }
    val editingStages by editVm.editMode.collectAsStateWithLifecycle()
    val snackbar = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) {
        vm.events.collect { e -> if (e is ExerciseDetailEvent.AskMaxTest) askMaxTestFor = e.exerciseId }
    }
    LaunchedEffect(Unit) { editVm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }

    val title = (state as? ExerciseDetailUiState.Content)?.exercise?.name
    Scaffold(
        topBar = {
            AppTopBar(builtinText(title).ifEmpty { stringResource(R.string.nav_exercises) }, onBack) {
                TextButton(onClick = editVm::toggleEdit) { Text(stringResource(if (editingStages) R.string.ex_edit_done else R.string.ex_edit)) }
            }
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        when (val s = state) {
            ExerciseDetailUiState.Loading -> LoadingBox()
            is ExerciseDetailUiState.Content -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Satzgröße
                s.setSize?.let { size ->
                    item {
                        SectionCard(stringResource(R.string.exercise_set_size)) {
                            InfoRow(
                                stringResource(R.string.exercise_set_size_current),
                                if (size.isManual) stringResource(R.string.gtg_set_size_manual, size.value) else size.value.toString(),
                            )
                            if (size.isManual) InfoRow(stringResource(R.string.exercise_set_size_computed), size.computed.toString())
                            if (size.maxReps != null) {
                                Text(stringResource(R.string.maxtest_formula, size.maxReps!!, size.percent, size.computed), style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(stringResource(R.string.gtg_no_max_test), style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { editOverride = true }) { Text(stringResource(R.string.action_set_manual)) }
                                if (size.isManual) TextButton(onClick = { vm.setSetSizeOverride(null) }) { Text(stringResource(R.string.action_reset_computed)) }
                            }
                        }
                    }
                }
                if (s.exercise.gtgCapable) {
                    item {
                        SectionCard(null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.exercise_gtg_toggle), Modifier.weight(1f))
                                Switch(checked = s.exercise.gtgEnabled, onCheckedChange = vm::setGtg)
                            }
                        }
                    }
                }
                if (s.maxTestable) {
                    item {
                        OutlinedButton(onClick = { onMaxTest(s.exercise.id) }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.action_start_max_test))
                        }
                    }
                }
                // Stufenleiter
                item {
                    SectionCard(stringResource(R.string.exercise_stages)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.step(StageDirection.DOWN) }, enabled = s.canDown, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.action_stage_down))
                            }
                            OutlinedButton(onClick = { vm.step(StageDirection.UP) }, enabled = s.canUp, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.action_stage_up))
                            }
                        }
                    }
                }
                // M8 /PF5580/ Stufen bearbeiten (alle Stufen inkl. inaktiver)
                if (editingStages) item(key = "stage-edit") { StageEditSection(s.exercise.id, editVm) }
                items(if (editingStages) emptyList() else s.stages, key = { it.id }) { st ->
                    val current = st.id == s.exercise.currentStageId
                    Card(
                        Modifier.fillMaxWidth().clickable(enabled = !current) { vm.selectStage(st.id) },
                        colors = if (current) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${st.orderIndex + 1}. ${builtinText(st.name)}" + if (current) " · " + stringResource(R.string.exercise_current) else "",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                            )
                            Text(builtinText(st.shortDescription), style = MaterialTheme.typography.bodyMedium)
                            Text(builtinText(st.techniqueNotes), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                // Max-Verlauf
                if (s.maxTests.isNotEmpty()) {
                    item { Text(stringResource(R.string.exercise_max_history), style = MaterialTheme.typography.titleMedium) }
                    items(s.maxTests, key = { it.id }) { t ->
                        val stage = s.stages.firstOrNull { it.id == t.stageId }
                        Text(stringResource(R.string.exercise_max_row, Formats.date(t.date), t.cleanReps, builtinText(stage?.name), t.computedSetSize))
                        HorizontalDivider()
                    }
                }
                // Stufenwechsel-Historie (/LF408/)
                if (s.changes.isNotEmpty()) {
                    item { Text(stringResource(R.string.exercise_stage_history), style = MaterialTheme.typography.titleMedium) }
                    items(s.changes, key = { it.id }) { c ->
                        val old = s.stages.firstOrNull { it.id == c.oldStageId }
                        val new = s.stages.firstOrNull { it.id == c.newStageId }
                        Text(stringResource(R.string.exercise_change_row, Formats.date(c.date), builtinText(old?.name), builtinText(new?.name)))
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    askMaxTestFor?.let { id ->
        AlertDialog(
            onDismissRequest = { askMaxTestFor = null },
            title = { Text(stringResource(R.string.dialog_stage_max_test_title)) },
            text = { Text(stringResource(R.string.dialog_stage_max_test_text)) },
            confirmButton = { TextButton(onClick = { askMaxTestFor = null; onMaxTest(id) }) { Text(stringResource(R.string.action_now)) } },
            dismissButton = { TextButton(onClick = { askMaxTestFor = null }) { Text(stringResource(R.string.action_later)) } },
        )
    }
    if (editOverride) {
        val current = (state as? ExerciseDetailUiState.Content)?.setSize?.value ?: 1
        OverrideDialog(current, onConfirm = { vm.setSetSizeOverride(it); editOverride = false }, onDismiss = { editOverride = false })
    }
}

@Composable
private fun OverrideDialog(initial: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial.toString()) }
    val value = text.toIntOrNull()?.takeIf { it in 1..100 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_override_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.dialog_override_label)) },
                isError = value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { value?.let(onConfirm) }, enabled = value != null) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
