package de.martin.trainingsplan.feature.maxtest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.progression.StageSuggestion
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.builtinText

/** /PF6280/ Screen **Max-Test**. TODO(M4): FLAG_KEEP_SCREEN_ON gemäß /LE960/ (/PF6070/). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaxTestScreen(onBack: () -> Unit, vm: MaxTestViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_max_test), onBack) }) { padding ->
        if (s.loading) {
            LoadingBox()
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.openRequests.isNotEmpty()) {
                SectionCard(stringResource(R.string.maxtest_open)) {
                    s.openRequests.forEach { (_, ex) ->
                        TextButton(onClick = { vm.selectExercise(ex.id) }) { Text(builtinText(ex.name)) }
                    }
                }
            }
            Text(stringResource(R.string.maxtest_exercise), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.options.forEach { ex ->
                    FilterChip(selected = s.exercise?.id == ex.id, onClick = { vm.selectExercise(ex.id) }, label = { Text(builtinText(ex.name)) })
                }
            }
            Text(stringResource(R.string.maxtest_stage), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.stages.forEach { st ->
                    FilterChip(selected = s.stage?.id == st.id, onClick = { vm.selectStage(st.id) }, label = { Text(builtinText(st.name)) })
                }
            }
            Text(stringResource(R.string.maxtest_hint), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)

            val result = s.form.result
            if (result == null) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = s.form.mode == InputMode.COUNTER,
                        onClick = { vm.setMode(InputMode.COUNTER) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text(stringResource(R.string.maxtest_mode_counter)) }
                    SegmentedButton(
                        selected = s.form.mode == InputMode.NUMBER,
                        onClick = { vm.setMode(InputMode.NUMBER) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text(stringResource(R.string.maxtest_mode_number)) }
                }
                if (s.form.mode == InputMode.COUNTER) {
                    // /PF6030/ Tipp-Zähler ≥ 1/3 der Bildschirmhöhe, Ziffern ≥ 120 sp
                    val minHeight = (LocalConfiguration.current.screenHeightDp / 3).dp
                    val a11y = stringResource(R.string.maxtest_counter_a11y, s.form.count)
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = minHeight)
                            .semantics { contentDescription = a11y; liveRegion = LiveRegionMode.Polite }
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                vm.increment()
                            },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Box(Modifier.fillMaxWidth().heightIn(min = minHeight), contentAlignment = Alignment.Center) {
                            Text(s.form.count.toString(), fontSize = 120.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::decrement, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text(stringResource(R.string.maxtest_minus_one)) }
                    }
                } else {
                    OutlinedTextField(
                        value = s.form.numberText,
                        onValueChange = vm::setNumber,
                        label = { Text(stringResource(R.string.maxtest_number_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = s.form.numberText.isNotEmpty() && s.form.reps == null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                BigActionButton(stringResource(R.string.action_save), onClick = vm::save, enabled = s.form.reps != null && s.stage != null)
            } else {
                SectionCard(stringResource(R.string.maxtest_result)) {
                    Text(
                        stringResource(R.string.maxtest_formula, result.test.cleanReps, result.test.percentUsed, result.computedSetSize),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    result.override?.let { Text(stringResource(R.string.maxtest_override_kept, it, result.computedSetSize)) }
                }
                if (!s.form.suggestionHandled) SuggestionCard(result.suggestion, vm)
                OutlinedButton(onClick = vm::newTest, Modifier.fillMaxWidth()) { Text(stringResource(R.string.maxtest_new)) }
                Button(onClick = onBack, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_done)) }
            }
        }
    }
}

@Composable
private fun SuggestionCard(suggestion: StageSuggestion, vm: MaxTestViewModel) {
    when (suggestion) {
        StageSuggestion.None -> Unit
        is StageSuggestion.Up -> SectionCard(stringResource(R.string.suggest_up, builtinText(suggestion.target.name))) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.applySuggestion(suggestion.target.id, up = true) }) { Text(stringResource(R.string.action_apply)) }
                TextButton(onClick = vm::dismissSuggestion) { Text(stringResource(R.string.action_no_thanks)) }
            }
        }
        is StageSuggestion.Down -> SectionCard(stringResource(R.string.suggest_down, builtinText(suggestion.target.name))) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.applySuggestion(suggestion.target.id, up = false) }) { Text(stringResource(R.string.action_apply)) }
                TextButton(onClick = vm::dismissSuggestion) { Text(stringResource(R.string.action_no_thanks)) }
            }
        }
        is StageSuggestion.PushEasier -> SectionCard(stringResource(R.string.suggest_push_easier)) {
            Text(stringResource(R.string.suggest_push_easier_text))
            suggestion.options.forEach { st ->
                Button(onClick = { vm.applySuggestion(st.id, up = false) }, Modifier.fillMaxWidth()) { Text(builtinText(st.name)) }
            }
            TextButton(onClick = vm::dismissSuggestion) { Text(stringResource(R.string.action_no_thanks)) }
        }
    }
}
