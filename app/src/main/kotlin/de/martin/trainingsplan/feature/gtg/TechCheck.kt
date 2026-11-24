package de.martin.trainingsplan.feature.gtg

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.gtg.TechCheckAnswers
import de.martin.trainingsplan.domain.usecase.TechCheckUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Vorschlag nach dem Technik-Check (/PF5360/): Satzgröße senken auf `newSize`. */
data class TechSuggestion(val exerciseId: String, val newSize: Int)

/**
 * /PF5360/ Zustand des Technik-Check-Dialogs (geteilt von **Verteilte Sätze** und **Heute**): nach dem Abhaken
 * prüfen, ob ein Check fällig ist; Antwort speichern; Vorschlag „Satzgröße senken" per Tipp übernehmen.
 */
class TechCheckState(private val useCase: TechCheckUseCase, private val scope: CoroutineScope) {
    val askFor = MutableStateFlow<String?>(null)
    val suggestion = MutableStateFlow<TechSuggestion?>(null)

    fun afterLogged(exerciseId: String) = scope.launch {
        if (runCatching { useCase.isDue(exerciseId) }.getOrDefault(false)) askFor.value = exerciseId
    }

    fun open(exerciseId: String) {
        askFor.value = exerciseId
    }

    fun answer(exerciseId: String, answers: TechCheckAnswers) = scope.launch {
        askFor.value = null
        val s = runCatching { useCase.answer(exerciseId, answers) }.getOrNull()
        suggestion.value = s?.let { TechSuggestion(exerciseId, it) }
    }

    fun dismiss() {
        askFor.value = null
    }

    fun apply(s: TechSuggestion) = scope.launch {
        suggestion.value = null
        runCatching { useCase.applySuggestion(s.exerciseId, s.newSize) }
    }

    fun dismissSuggestion() {
        suggestion.value = null
    }
}

/** /PF5360/ Drei Ja/Nein-Fragen plus optional Reserve 0–5 (/LF430/). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TechCheckDialog(exerciseName: String, onSubmit: (TechCheckAnswers) -> Unit, onDismiss: () -> Unit) {
    var slow by rememberSaveable { mutableStateOf(false) }
    var hip by rememberSaveable { mutableStateOf(false) }
    var breath by rememberSaveable { mutableStateOf(false) }
    var rir by rememberSaveable { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tc_title, exerciseName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuestionRow(stringResource(R.string.tc_q_slow), slow) { slow = it }
                QuestionRow(stringResource(R.string.tc_q_hip), hip) { hip = it }
                QuestionRow(stringResource(R.string.tc_q_breath), breath) { breath = it }
                Text(stringResource(R.string.tc_rir), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..5).forEach { v -> FilterChip(selected = rir == v, onClick = { rir = if (rir == v) null else v }, label = { Text(v.toString()) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSubmit(TechCheckAnswers(slow, hip, breath, rir)) }) { Text(stringResource(R.string.tc_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tc_later)) } },
    )
}

@Composable
private fun QuestionRow(text: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Text(stringResource(if (value) R.string.tc_yes else R.string.tc_no), style = MaterialTheme.typography.labelLarge)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

/** Vorschlagskarte als Dialog: „Satzgröße auf N senken?" – Übernehmen / Nein danke. */
@Composable
fun TechSuggestionDialog(s: TechSuggestion, exerciseName: String, onApply: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tc_suggest_title)) },
        text = { Text(stringResource(R.string.tc_suggest_text, exerciseName, s.newSize)) },
        confirmButton = { TextButton(onClick = onApply) { Text(stringResource(R.string.tc_apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tc_no_thanks)) } },
    )
}

/** Bindet beide Dialoge an einen [TechCheckState]. */
@Composable
fun TechCheckHost(state: TechCheckState, nameOf: (String) -> String) {
    val ask by state.askFor.collectAsStateWithLifecycle()
    val suggestion by state.suggestion.collectAsStateWithLifecycle()
    ask?.let { id -> TechCheckDialog(nameOf(id), onSubmit = { state.answer(id, it) }, onDismiss = state::dismiss) }
    suggestion?.let { s -> TechSuggestionDialog(s, nameOf(s.exerciseId), onApply = { state.apply(s) }, onDismiss = state::dismissSuggestion) }
}
