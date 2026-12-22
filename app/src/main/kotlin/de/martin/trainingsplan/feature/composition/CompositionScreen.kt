package de.martin.trainingsplan.feature.composition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.plan.BlockSpec
import de.martin.trainingsplan.domain.plan.DayComposition
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.DomainEvent
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import java.time.LocalDate
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CompositionUi(val settings: Settings, val exercises: List<Exercise>, val today: LocalDate)

@HiltViewModel
class CompositionViewModel @Inject constructor(
    private val settingsRepo: SettingsRepository,
    exerciseRepo: ExerciseRepository,
    private val clock: AppClock,
    private val events: DomainEventBus,
) : ViewModel() {
    val state: StateFlow<CompositionUi?> = combine(settingsRepo.observe(), exerciseRepo.observeExercises()) { s, ex ->
        CompositionUi(s, ex.filter { it.active && it.movement != Movement.PLYO }, clock.today())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** `blocks == null` = Standard. Gilt ab heute, vergangene Tage bleiben unverändert. */
    fun save(type: DayType, blocks: List<BlockSpec>?) = viewModelScope.launch {
        val key = DayComposition.key(type) ?: return@launch
        val today = clock.today()
        settingsRepo.setAny(key, DayComposition.store(settingsRepo.current()[key], today, blocks))
        events.emit(DomainEvent.PlanChanged(today))
    }
}

@Composable
private fun blockLabel(spec: BlockSpec, exercises: List<Exercise>): String = when (spec) {
    BlockSpec.Gtg -> stringResource(R.string.block_gtg)
    BlockSpec.Shock -> stringResource(R.string.block_shock)
    BlockSpec.Ladder -> stringResource(R.string.block_ladder)
    BlockSpec.Bss -> stringResource(R.string.block_bss)
    BlockSpec.Density -> stringResource(R.string.block_density)
    BlockSpec.TechCheck -> stringResource(R.string.block_tech_check)
    is BlockSpec.Sets -> stringResource(
        R.string.composition_sets_label,
        builtinText(exercises.firstOrNull { it.id == spec.exerciseId }?.name), spec.sets, spec.reps, spec.restSec,
    )
}

/** Je Tagestyp Bausteine wählen, sortieren und freie Satzblöcke anlegen. */
@Composable
fun CompositionScreen(onBack: () -> Unit, vm: CompositionViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf(DayType.HEAVY) }
    // -1 = neuer Satzblock, >= 0 = Block an dieser Stelle bearbeiten, null = Dialog zu
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_composition), onBack) }) { padding ->
        val s = ui ?: return@Scaffold
        val blocks = DayComposition.of(s.settings, type, s.today)
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayComposition.TYPES.forEach { t ->
                        FilterChip(selected = t == type, onClick = { type = t }, label = { Text(dayTypeLabel(t)) })
                    }
                }
            }
            item { Text(stringResource(R.string.composition_hint), style = MaterialTheme.typography.bodySmall) }
            items(blocks.size) { i ->
                val b = blocks[i]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(blockLabel(b, s.exercises), style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(enabled = i > 0, onClick = { vm.save(type, blocks.swapped(i, i - 1)) }) {
                                Text(stringResource(R.string.composition_up))
                            }
                            TextButton(enabled = i < blocks.lastIndex, onClick = { vm.save(type, blocks.swapped(i, i + 1)) }) {
                                Text(stringResource(R.string.composition_down))
                            }
                            if (b is BlockSpec.Sets) {
                                TextButton(onClick = { editing = i }) { Text(stringResource(R.string.composition_edit)) }
                            }
                            TextButton(onClick = { vm.save(type, blocks.filterIndexed { j, _ -> j != i }) }) {
                                Text(stringResource(R.string.composition_remove))
                            }
                        }
                    }
                }
            }
            val missing = listOf(BlockSpec.Gtg, BlockSpec.Shock, BlockSpec.Ladder, BlockSpec.Bss, BlockSpec.Density, BlockSpec.TechCheck)
                .filter { it !in blocks }
            items(missing.size) { i ->
                OutlinedButton(onClick = { vm.save(type, blocks + missing[i]) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.composition_add, blockLabel(missing[i], s.exercises)))
                }
            }
            item {
                OutlinedButton(onClick = { editing = -1 }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.composition_add_sets))
                }
            }
            if (DayComposition.isCustom(s.settings, type, s.today)) {
                item { TextButton(onClick = { vm.save(type, null) }) { Text(stringResource(R.string.action_reset_default)) } }
            }
        }
        editing?.let { index ->
            SetsDialog(
                initial = blocks.getOrNull(index) as? BlockSpec.Sets,
                exercises = s.exercises,
                onDismiss = { editing = null },
                onSave = { spec ->
                    vm.save(type, if (index < 0) blocks + spec else blocks.mapIndexed { j, old -> if (j == index) spec else old })
                    editing = null
                },
            )
        }
    }
}

private fun <T> List<T>.swapped(a: Int, b: Int): List<T> = toMutableList().also { it[a] = this[b]; it[b] = this[a] }

@Composable
private fun SetsDialog(initial: BlockSpec.Sets?, exercises: List<Exercise>, onDismiss: () -> Unit, onSave: (BlockSpec.Sets) -> Unit) {
    var exerciseId by rememberSaveable { mutableStateOf(initial?.exerciseId ?: exercises.firstOrNull()?.id.orEmpty()) }
    var sets by rememberSaveable { mutableStateOf(initial?.sets ?: 3) }
    var reps by rememberSaveable { mutableStateOf(initial?.reps ?: 8) }
    var rest by rememberSaveable { mutableStateOf(initial?.restSec ?: 60) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.composition_add_sets)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                exercises.forEach { e ->
                    FilterChip(selected = e.id == exerciseId, onClick = { exerciseId = e.id }, label = { Text(builtinText(e.name)) })
                }
                NumberRow(stringResource(R.string.composition_sets), sets, DayComposition.SETS_RANGE, 1) { sets = it }
                NumberRow(stringResource(R.string.composition_reps), reps, DayComposition.REPS_RANGE, 1) { reps = it }
                NumberRow(stringResource(R.string.composition_rest), rest, DayComposition.REST_RANGE, 15) { rest = it }
            }
        },
        confirmButton = {
            TextButton(enabled = exerciseId.isNotEmpty(), onClick = { onSave(BlockSpec.Sets(exerciseId, sets, reps, rest)) }) {
                Text(stringResource(R.string.composition_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun NumberRow(label: String, value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(enabled = value > range.first, onClick = { onChange((value - step).coerceAtLeast(range.first)) }) {
            Text(stringResource(R.string.symbol_minus))
        }
        Text(value.toString(), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(enabled = value < range.last, onClick = { onChange((value + step).coerceAtMost(range.last)) }) {
            Text(stringResource(R.string.symbol_plus))
        }
    }
}
