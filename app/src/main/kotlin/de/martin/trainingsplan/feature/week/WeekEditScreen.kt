package de.martin.trainingsplan.feature.week

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.optionLabel
import de.martin.trainingsplan.ui.components.weekdayLabel

/** /PF6220/ Wochenplan bearbeiten mit Rückfrage „gilt ab: sofort / ab nächster Woche" (/PF5020/). */
@Composable
fun WeekEditScreen(onBack: () -> Unit, vm: WeekEditViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var askApplies by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.saved.collect { onBack() } }

    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_week_edit), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.WAVES)
        }
    }) { padding ->
        when (val s = state) {
            WeekEditUiState.Loading -> LoadingBox()
            is WeekEditUiState.Content -> {
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(s.days, key = { it.dayOfWeek.value }) { d -> DayEditor(d, s, vm) }
                    item {
                        Button(onClick = { askApplies = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
                    }
                }
                if (askApplies) {
                    AlertDialog(
                        onDismissRequest = { askApplies = false },
                        title = { Text(stringResource(R.string.dialog_applies_title)) },
                        text = { Text(stringResource(R.string.dialog_applies_text)) },
                        confirmButton = {
                            val other = if (s.defaultAppliesFrom == ChangeAppliesFrom.NEXT_WEEK) ChangeAppliesFrom.IMMEDIATELY else ChangeAppliesFrom.NEXT_WEEK
                            Column {
                                // Vorauswahl /LE095/ zuerst
                                Button(onClick = { askApplies = false; vm.save(s.defaultAppliesFrom) }) { Text(optionLabel(s.defaultAppliesFrom)) }
                                TextButton(onClick = { askApplies = false; vm.save(other) }) { Text(optionLabel(other)) }
                            }
                        },
                        dismissButton = { TextButton(onClick = { askApplies = false }) { Text(stringResource(R.string.action_cancel)) } },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayEditor(d: TemplateDay, s: WeekEditUiState.Content, vm: WeekEditViewModel) {
    SectionCard(weekdayLabel(d.dayOfWeek)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayType.entries.reversed().forEach { t ->
                FilterChip(selected = d.dayType == t, onClick = { vm.setType(d.dayOfWeek, t) }, label = { Text(dayTypeLabel(t)) })
            }
        }
        when (d.dayType) {
            DayType.HEAVY -> {
                Text(stringResource(R.string.week_edit_shock), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = d.shockExerciseId == null, onClick = { vm.setShock(d.dayOfWeek, null) }, label = { Text(stringResource(R.string.week_edit_none)) })
                    s.shockOptions.forEach { ex ->
                        val locked = ex.builtinKey == "depth_jump" && s.depthJumpLocked
                        FilterChip(
                            selected = d.shockExerciseId == ex.id,
                            onClick = { vm.setShock(d.dayOfWeek, ex.id) },
                            enabled = !locked,
                            label = { Text(builtinText(ex.name) + if (locked) " " + stringResource(R.string.week_edit_locked) else "") },
                        )
                    }
                }
            }
            DayType.MEDIUM -> {
                Text(stringResource(R.string.week_edit_density), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(d.densityMode != DensityMode.ALTERNATE, { vm.setDensityMode(d.dayOfWeek, DensityMode.FIXED) }, { Text(stringResource(R.string.week_edit_fixed)) })
                    FilterChip(d.densityMode == DensityMode.ALTERNATE, { vm.setDensityMode(d.dayOfWeek, DensityMode.ALTERNATE) }, { Text(stringResource(R.string.week_edit_alternate)) })
                }
                ExerciseChips(s.densityOptions, d.densityExerciseId) { vm.setDensityExercise(d.dayOfWeek, it) }
                if (d.densityMode == DensityMode.ALTERNATE) {
                    Text(stringResource(R.string.week_edit_alternate_second), style = MaterialTheme.typography.labelLarge)
                    ExerciseChips(s.densityOptions, d.densityAltExerciseId) { vm.setDensityAltExercise(d.dayOfWeek, it) }
                }
            }
            else -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseChips(options: List<Exercise>, selected: String?, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { ex ->
            FilterChip(selected = selected == ex.id, onClick = { onSelect(ex.id) }, label = { Text(builtinText(ex.name)) })
        }
    }
}
