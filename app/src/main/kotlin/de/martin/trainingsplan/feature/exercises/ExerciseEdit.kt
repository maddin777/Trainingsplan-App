package de.martin.trainingsplan.feature.exercises

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.usecase.CatalogError
import de.martin.trainingsplan.domain.usecase.CatalogResult
import de.martin.trainingsplan.domain.usecase.ExerciseCatalogUseCase
import de.martin.trainingsplan.ui.components.TextResolver
import de.martin.trainingsplan.ui.components.builtinText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * M8 /PF5580/ /PF6310/ Bearbeiten-Modus der Übungsbibliothek: neu, umbenennen, sortieren (nach oben/unten statt
 * Ziehen & Ablegen – Abweichung 59), (de)aktivieren, löschen (eigene ohne Protokolle, sonst deaktivieren).
 */
@HiltViewModel
class CatalogEditViewModel @Inject constructor(
    private val app: Application,
    private val catalog: ExerciseCatalogUseCase,
    exerciseRepo: ExerciseRepository,
) : ViewModel() {
    val editMode = MutableStateFlow(false)

    val exercises: StateFlow<List<Exercise>> = exerciseRepo.observeExercises()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val stages: StateFlow<List<ExerciseStage>> = exerciseRepo.observeStages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = Channel<Int>(Channel.BUFFERED)
    val messages: Flow<Int> = _messages.receiveAsFlow()

    private val resolve: (String) -> String = { TextResolver.resolve(app, it) }

    fun toggleEdit() { editMode.value = !editMode.value }

    fun create(name: String, movement: Movement, stage: String, gtg: Boolean) = run { catalog.createExercise(name, movement, stage, gtg, resolve) }
    fun rename(id: String, name: String) = run { catalog.renameExercise(id, name, resolve) }
    fun move(id: String, up: Boolean) = run(quiet = true) { catalog.moveExercise(id, up) }
    fun setActive(id: String, active: Boolean) = run { catalog.setExerciseActive(id, active) }
    fun delete(id: String) = run(deleted = true) { catalog.deleteExercise(id) }

    fun addStage(exerciseId: String, name: String) = run { catalog.addStage(exerciseId, name, resolve = resolve) }
    fun renameStage(id: String, name: String) = run { catalog.renameStage(id, name, resolve) }
    fun moveStage(id: String, up: Boolean) = run(quiet = true) { catalog.moveStage(id, up) }
    fun setStageActive(id: String, active: Boolean) = run { catalog.setStageActive(id, active) }
    fun deleteStage(id: String) = run(deleted = true) { catalog.deleteStage(id) }

    private fun run(quiet: Boolean = false, deleted: Boolean = false, block: suspend () -> CatalogResult) {
        viewModelScope.launch {
            val r = runCatching { block() }.getOrNull() ?: return@launch
            val msg = when {
                r.error != null -> errorText(r.error!!)
                r.deactivatedInstead -> R.string.ex_deactivated_instead
                deleted -> R.string.ex_deleted
                quiet -> null
                else -> R.string.ex_saved
            }
            msg?.let { _messages.send(it) }
        }
    }

    companion object {
        fun errorText(e: CatalogError): Int = when (e) {
            CatalogError.NAME_EMPTY -> R.string.ex_err_name_empty
            CatalogError.NAME_TOO_LONG -> R.string.ex_err_name_too_long
            CatalogError.NAME_DUPLICATE -> R.string.ex_err_name_duplicate
            CatalogError.NOT_FOUND -> R.string.ex_err_not_found
            CatalogError.BUILTIN_NOT_DELETABLE -> R.string.ex_err_builtin
            CatalogError.LAST_ACTIVE_STAGE -> R.string.ex_err_last_stage
        }
    }
}

@Composable
internal fun movementText(m: Movement): String = stringResource(
    when (m) {
        Movement.PUSH -> R.string.movement_push
        Movement.PULL -> R.string.movement_pull
        Movement.LEGS -> R.string.movement_legs
        Movement.PLYO -> R.string.movement_plyo
    },
)

/** Liste im Bearbeiten-Modus (alle Übungen inkl. inaktiver). */
@Composable
fun ExerciseEditList(vm: CatalogEditViewModel, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    var newDialog by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.ex_edit_hint), style = MaterialTheme.typography.bodySmall) }
        item(key = "new") {
            if (!newDialog) {
                Button(onClick = { newDialog = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ex_new)) }
            } else {
                // Formular direkt in der Liste (kein Dialog)
                NewExerciseForm(onDismiss = { newDialog = false }) { name, movement, stage, gtg ->
                    vm.create(name, movement, stage, gtg)
                    newDialog = false
                }
            }
        }
        exercises.groupBy { it.movement }.toSortedMap().forEach { (movement, group) ->
            item(key = "h-" + movement.name) { Text(movementText(movement), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            val sorted = group.sortedWith(compareBy({ it.sortOrder }, { it.id }))
            items(sorted, key = { "e-" + it.id }) { ex ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        val tags = listOfNotNull(
                            if (!ex.isBuiltin) stringResource(R.string.ex_custom) else null,
                            if (!ex.active) stringResource(R.string.ex_inactive) else null,
                        )
                        Text(builtinText(ex.name) + if (tags.isEmpty()) "" else " · " + tags.joinToString(" · "), style = MaterialTheme.typography.titleMedium)
                        EditButtons(
                            onUp = { vm.move(ex.id, true) },
                            onDown = { vm.move(ex.id, false) },
                            onRename = { renameId = ex.id },
                            active = ex.active,
                            onToggle = { vm.setActive(ex.id, !ex.active) },
                            onDelete = if (ex.isBuiltin) null else ({ vm.delete(ex.id) }),
                            onOpen = { onOpen(ex.id) },
                        )
                    }
                }
            }
        }
    }
    renameId?.let { id ->
        val current = exercises.firstOrNull { it.id == id }
        NameDialog(stringResource(R.string.ex_rename_title), builtinText(current?.name), onDismiss = { renameId = null }) {
            vm.rename(id, it)
            renameId = null
        }
    }
}

/** Stufen im Bearbeiten-Modus (alle Stufen inkl. inaktiver) für das Übungsdetail. */
@Composable
fun StageEditSection(exerciseId: String, vm: CatalogEditViewModel) {
    val all by vm.stages.collectAsStateWithLifecycle()
    val stages = all.filter { it.exerciseId == exerciseId }.sortedBy { it.orderIndex }
    var addDialog by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stages.forEach { st ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    val tags = listOfNotNull(
                        if (st.builtinKey == null) stringResource(R.string.ex_custom) else null,
                        if (!st.active) stringResource(R.string.ex_inactive) else null,
                    )
                    Text("${st.orderIndex + 1}. ${builtinText(st.name)}" + if (tags.isEmpty()) "" else " · " + tags.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                    EditButtons(
                        onUp = { vm.moveStage(st.id, true) },
                        onDown = { vm.moveStage(st.id, false) },
                        onRename = { renameId = st.id },
                        active = st.active,
                        onToggle = { vm.setStageActive(st.id, !st.active) },
                        onDelete = if (st.builtinKey != null) null else ({ vm.deleteStage(st.id) }),
                        onOpen = null,
                    )
                }
            }
        }
        Button(onClick = { addDialog = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ex_stage_add)) }
    }
    if (addDialog) NameDialog(stringResource(R.string.ex_stage_add_title), "", onDismiss = { addDialog = false }) {
        vm.addStage(exerciseId, it)
        addDialog = false
    }
    renameId?.let { id ->
        NameDialog(stringResource(R.string.ex_rename_title), builtinText(stages.firstOrNull { it.id == id }?.name), onDismiss = { renameId = null }) {
            vm.renameStage(id, it)
            renameId = null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditButtons(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRename: () -> Unit,
    active: Boolean,
    onToggle: () -> Unit,
    onDelete: (() -> Unit)?,
    onOpen: (() -> Unit)?,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = onUp) { Text(stringResource(R.string.ex_move_up)) }
        TextButton(onClick = onDown) { Text(stringResource(R.string.ex_move_down)) }
        TextButton(onClick = onRename) { Text(stringResource(R.string.ex_rename)) }
        TextButton(onClick = onToggle) { Text(stringResource(if (active) R.string.ex_deactivate else R.string.ex_activate)) }
        if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.ex_delete)) }
        if (onOpen != null) TextButton(onClick = onOpen) { Text(stringResource(R.string.exercise_stages)) }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val tooLong = text.trim().length > ExerciseCatalogUseCase.MAX_NAME
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(60) },
                label = { Text(stringResource(R.string.ex_name)) },
                isError = tooLong,
                supportingText = { if (tooLong) Text(stringResource(R.string.ex_err_name_too_long)) },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank() && !tooLong) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewExerciseForm(onDismiss: () -> Unit, onConfirm: (String, Movement, String, Boolean) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var stage by rememberSaveable { mutableStateOf("") }
    var movement by rememberSaveable { mutableStateOf(Movement.PUSH) }
    var gtg by rememberSaveable { mutableStateOf(true) }
    val valid = name.isNotBlank() && stage.isNotBlank() &&
        name.trim().length <= ExerciseCatalogUseCase.MAX_NAME && stage.trim().length <= ExerciseCatalogUseCase.MAX_NAME
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ex_new_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.ex_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.ex_movement), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Movement.entries.forEach { m ->
                    FilterChip(selected = movement == m, onClick = { movement = m }, label = { Text(movementText(m)) })
                }
            }
            OutlinedTextField(stage, { stage = it.take(60) }, label = { Text(stringResource(R.string.ex_first_stage)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ex_gtg_capable), Modifier.weight(1f))
                Switch(checked = gtg, onCheckedChange = { gtg = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                Button(onClick = { onConfirm(name, movement, stage, gtg) }, enabled = valid) { Text(stringResource(R.string.action_save)) }
            }
        }
    }
}
