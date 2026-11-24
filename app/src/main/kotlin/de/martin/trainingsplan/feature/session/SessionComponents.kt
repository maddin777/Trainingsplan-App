package de.martin.trainingsplan.feature.session

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.ui.components.Formats
import kotlinx.coroutines.delay

/** /PF6070/ Bildschirm bleibt während Timer-/Zähl-Screens an (/LE960/); beim Verlassen entfernt. */
@Composable
fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

/** Laufende Uhr: `elapsedRealtime` alle 200 ms (für Restzeit-Anzeigen). */
@Composable
fun rememberElapsed(now: () -> Long): Long {
    var t by remember { mutableLongStateOf(now()) }
    LaunchedEffect(Unit) {
        while (true) {
            t = now()
            delay(200)
        }
    }
    return t
}

/** Restzeit groß (/PF6030/: Timer-Ziffern ≥ 96 sp, begrenzt auf Bildschirmbreite). */
@Composable
fun TimerReadout(timer: TimerState?, nowElapsed: Long, modifier: Modifier = Modifier, label: String? = null) {
    val remaining = timer?.remainingMs(nowElapsed) ?: 0
    val seconds = (remaining + 999) / 1000
    val width = LocalConfiguration.current.screenWidthDp
    val size = minOf(96, width / 4).coerceAtLeast(48)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (label != null) Text(label, style = MaterialTheme.typography.titleMedium)
        Text(
            Formats.countdown(seconds),
            fontSize = size.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics {
                // /PF6050/ Timer melden nur jede volle Minute und in den letzten 10 s
                if (seconds % 60 == 0L || seconds <= 10) liveRegion = LiveRegionMode.Polite
            },
        )
    }
}

/** Große Tippfläche (/PF6030/: ≥ 1/3 Bildschirmhöhe), Haptik je Tipp (/PF6060/). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TapArea(
    text: String,
    a11y: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    sub: String? = null,
    onLongPress: (() -> Unit)? = null,
    onTap: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val height = LocalConfiguration.current.screenHeightDp / 3
    Card(
        modifier
            .fillMaxWidth()
            .heightIn(min = height.dp)
            .semantics { contentDescription = a11y }
            .combinedClickable(
                enabled = enabled,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTap()
                },
                onLongClick = onLongPress,
            ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = height.dp).padding(16.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, fontSize = 120.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (sub != null) Text(sub, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** /PF5660/ Reserve-Abfrage 0–5. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RirDialog(onSelect: (Int?) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.rir_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rir_question))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..5).forEach { v -> OutlinedButton(onClick = { onSelect(v) }) { Text(v.toString()) } }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(null) }) { Text(stringResource(R.string.rir_skip)) } },
    )
}

/** /PF6080/ Abbrechen nur mit Bestätigung; bestätigende Taste unten (/PF6040/). */
@Composable
fun AbortDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_abort_title)) },
        text = { Text(stringResource(R.string.dialog_abort_text)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_abort)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_keep)) } },
    )
}
