package de.martin.trainingsplan.feature.gtg

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.usecase.GtgExerciseState
import de.martin.trainingsplan.domain.usecase.LogGtgResult
import de.martin.trainingsplan.ui.components.TextResolver
import de.martin.trainingsplan.ui.components.builtinText

/** Snackbar-Text nach dem Abhaken (Anhang C, /PF5320/). */
fun loggedMessage(context: Context, r: LogGtgResult, ex: GtgExerciseState?): String {
    val name = TextResolver.resolve(context, ex?.exercise?.name)
    val target = ex?.target?.target ?: r.doneToday
    return if (r.belowMinGap) {
        context.getString(R.string.gtg_logged_early, ex?.minGapMin ?: 15)
    } else {
        context.getString(R.string.gtg_logged, name, r.doneToday, target)
    }
}

/**
 * Eine GtG-Übung mit Ein-Tipp-Abhaken. `compact` = Zeile in **Heute**; sonst große Abhak-Fläche (/PF6230/).
 * /PF6050/ semantische Beschriftung „Satz Liegestütze abhaken, 3 von 8 erledigt".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GtgExerciseRow(
    ex: GtgExerciseState,
    compact: Boolean,
    onLog: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    extra: @Composable () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val name = builtinText(ex.exercise.name)
    val stage = builtinText(ex.stage?.name)
    val a11y = stringResource(R.string.gtg_a11y_log, name, ex.done, ex.target.target)
    val sizeText = if (ex.setSize.isManual) {
        stringResource(R.string.gtg_set_size_manual, ex.setSize.value)
    } else {
        stringResource(R.string.gtg_set_size, ex.setSize.value)
    }
    val progress = stringResource(R.string.gtg_progress, ex.done, ex.target.target)
    val skipped = ex.isSkipped

    if (compact) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).combinedClickable(onClick = onOpen)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text("$stage · $sizeText", style = MaterialTheme.typography.bodySmall)
                Text(
                    if (skipped) stringResource(R.string.status_skipped) else progress,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLog()
                },
                modifier = Modifier.heightIn(min = 64.dp).widthIn(min = 96.dp).semantics { contentDescription = a11y },
            ) { Text(stringResource(R.string.action_log_set)) }
        }
    } else {
        val colors = if (ex.isTargetReached) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
        } else {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        }
        Card(
            modifier
                .fillMaxWidth()
                .semantics { contentDescription = a11y }
                .combinedClickable(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLog()
                    },
                    onLongClick = onLongPress,
                ),
            colors = colors,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("$stage · $sizeText", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (skipped) stringResource(R.string.status_skipped) else stringResource(R.string.gtg_progress_sets, ex.done, ex.target.target),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (!ex.setSize.hasMaxTest) Text(stringResource(R.string.gtg_no_max_test), style = MaterialTheme.typography.bodyMedium)
                if (ex.isTargetReached) Text(stringResource(R.string.gtg_target_reached), style = MaterialTheme.typography.bodyMedium)
                extra()
                Text(stringResource(R.string.gtg_tap_hint), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Dialog „Wiederholungen eingeben" (/PF5320/ langer Druck bzw. /LE350/ = immer). */
@Composable
fun RepsDialog(initial: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial.toString()) }
    val value = text.toIntOrNull()?.takeIf { it in 0..500 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_reps_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.dialog_reps_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = value == null,
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { value?.let(onConfirm) }, enabled = value != null) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
