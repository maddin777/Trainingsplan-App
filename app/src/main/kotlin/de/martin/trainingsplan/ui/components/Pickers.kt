package de.martin.trainingsplan.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R

/** Zeit-/Zahlenschritt mit −/+ (nur gültige Werte, /PF7001/). */
@Composable
fun ValueStepper(label: String, text: String, canDec: Boolean, canInc: Boolean, onDec: () -> Unit, onInc: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = onDec, enabled = canDec) { Text(androidx.compose.ui.res.stringResource(R.string.symbol_minus)) }
        Text(text, style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = onInc, enabled = canInc) { Text(androidx.compose.ui.res.stringResource(R.string.symbol_plus)) }
    }
}

/** Uhrzeit in Minuten im 15-Min-Raster. */
@Composable
fun TimeStepper(label: String, minutes: Int, min: Int = 0, max: Int = 1425, step: Int = 15, onChange: (Int) -> Unit) =
    ValueStepper(label, Formats.minutes(minutes % 1440), minutes - step >= min, minutes + step <= max, { onChange(minutes - step) }, { onChange(minutes + step) })

/** Wochentagsmenge als Bitmaske (Bit 0 = Mo, /PF4020/). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DaysMaskChips(mask: Int, onChange: (Int) -> Unit) {
    val ctx = LocalContext.current
    val labels = listOf(
        R.string.weekday_short_1, R.string.weekday_short_2, R.string.weekday_short_3, R.string.weekday_short_4,
        R.string.weekday_short_5, R.string.weekday_short_6, R.string.weekday_short_7,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, res ->
            val bit = 1 shl i
            FilterChip(selected = mask and bit != 0, onClick = { onChange(mask xor bit) }, label = { Text(ctx.getString(res)) })
        }
    }
}
