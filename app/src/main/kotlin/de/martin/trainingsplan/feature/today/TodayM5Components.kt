package de.martin.trainingsplan.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.activity.LoadConflict
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.usecase.WarningView
import de.martin.trainingsplan.ui.components.areaLabel
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.warningText
import de.martin.trainingsplan.ui.components.weekdayLabel
import de.martin.trainingsplan.ui.nav.BssRoute
import de.martin.trainingsplan.ui.nav.DensityRoute
import de.martin.trainingsplan.ui.nav.LadderRoute
import de.martin.trainingsplan.ui.nav.ShockRoute

/** /PF5780/ /PF5790/ Banner der automatischen Anpassung (Anhang C) mit „Rückgängig" bzw. Vorschlags-Aktionen. */
@Composable
internal fun AutoBannerCard(b: AutoBanner, s: TodayUiState.Content, vm: TodayViewModel) {
    when (b) {
        is AutoBanner.Lowered -> BannerCard(
            stringResource(R.string.banner_lowered, dayTypeLabel(b.from), dayTypeLabel(b.to), b.templateNames.map { builtinText(it) }.joinToString(", ")),
        ) { TextButton(onClick = { vm.undoAuto(AdjustmentCause.AUTO_ACTIVITY) }) { Text(stringResource(R.string.action_undo)) } }
        is AutoBanner.LowerSuggestion -> BannerCard(
            stringResource(R.string.banner_lower_suggest, b.templateNames.map { builtinText(it) }.joinToString(", "), dayTypeLabel(b.to)),
        ) {
            Column {
                TextButton(onClick = { vm.acceptSuggestion(AdjustmentCause.AUTO_ACTIVITY) }) { Text(stringResource(R.string.action_lower)) }
                TextButton(onClick = { vm.dismissSuggestion(AdjustmentCause.AUTO_ACTIVITY) }) { Text(stringResource(R.string.action_no)) }
            }
        }
        is AutoBanner.Raised -> BannerCard(
            stringResource(R.string.banner_raised, builtinText(b.appointmentName), weekdayLabel(s.date.dayOfWeek), dayTypeLabel(b.from), dayTypeLabel(b.to)),
        ) { TextButton(onClick = { vm.undoAuto(AdjustmentCause.AUTO_APPOINTMENT_CANCEL) }) { Text(stringResource(R.string.action_undo)) } }
        is AutoBanner.RaiseSuggestion -> BannerCard(
            stringResource(R.string.banner_raise_suggest, builtinText(b.appointmentName), dayTypeLabel(b.to)),
        ) {
            Column {
                TextButton(onClick = { vm.acceptSuggestion(AdjustmentCause.AUTO_APPOINTMENT_CANCEL) }) { Text(stringResource(R.string.action_raise)) }
                TextButton(onClick = { vm.dismissSuggestion(AdjustmentCause.AUTO_APPOINTMENT_CANCEL) }) { Text(stringResource(R.string.action_no)) }
            }
        }
        is AutoBanner.Reverted -> BannerCard(
            if (b.templateNames.isEmpty()) stringResource(R.string.banner_lowered_reverted, dayTypeLabel(b.type))
            else stringResource(R.string.banner_lowered_reverted_named, b.templateNames.map { builtinText(it) }.joinToString(", "), dayTypeLabel(b.type)),
        )
    }
}

/** Kurztitel eines Warntyps (Snackbar nach Tagestausch, /PF5050/). */
fun warningTypeTitle(context: android.content.Context, t: de.martin.trainingsplan.domain.model.WarningType): String = context.getString(
    when (t) {
        de.martin.trainingsplan.domain.model.WarningType.CONSECUTIVE_HEAVY -> R.string.warn_short_consecutive
        de.martin.trainingsplan.domain.model.WarningType.SHOCK_LIMIT -> R.string.warn_short_shock
        de.martin.trainingsplan.domain.model.WarningType.NO_REST_DAY -> R.string.warn_short_no_rest
        de.martin.trainingsplan.domain.model.WarningType.HEAVY_ON_APPOINTMENT_DAY -> R.string.warn_short_appointment
        de.martin.trainingsplan.domain.model.WarningType.ZERO_RIR -> R.string.warn_short_zero_rir
        else -> R.string.warn_short_other
    },
)

/** /PF5680/ Warnkarte mit „Verstanden" / „Nicht mehr zeigen" (blockiert nie). */
@Composable
fun WarningCard(w: WarningView, onStatus: (WarningStatus) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (w.highlighted) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(warningText(w), style = MaterialTheme.typography.bodyMedium, fontWeight = if (w.highlighted) FontWeight.SemiBold else FontWeight.Normal)
            Row {
                if (w.highlighted) TextButton(onClick = { onStatus(WarningStatus.ACKNOWLEDGED) }) { Text(stringResource(R.string.action_understood)) }
                TextButton(onClick = { onStatus(WarningStatus.IGNORED) }) { Text(stringResource(R.string.action_dont_show)) }
            }
        }
    }
}

/** /LF558/ Entfallene Blöcke: eingeklappt, kein Nachholen; „Trotzdem starten" öffnet den Ablauf. */
@Composable
internal fun DroppedSection(s: TodayUiState.Content, onOpenRoute: (Any) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(onClick = { open = !open }) { Text(stringResource(R.string.dropped_title, s.dropped.size)) }
        if (open) {
            s.dropped.forEach { b ->
                val (title, route) = when (b) {
                    is ProgramBlock.Shock -> R.string.block_shock to ShockRoute()
                    is ProgramBlock.Ladder -> R.string.block_ladder to LadderRoute()
                    is ProgramBlock.Bss -> R.string.block_bss to BssRoute
                    is ProgramBlock.Density -> R.string.block_density to DensityRoute
                    is ProgramBlock.SetBlock -> R.string.block_sets to de.martin.trainingsplan.ui.nav.SetBlockRoute(b.itemKey)
                    else -> R.string.block_tech_check to null
                }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp)) {
                        Text(stringResource(title) + " · " + statusLabel(b.status), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (route != null) TextButton(onClick = { onOpenRoute(route) }) { Text(stringResource(R.string.dropped_start)) }
                    }
                }
            }
        }
    }
}

/** /PF5740/ Belastungshinweis am Block mit „Übung ersetzen" und „Volumen senken" (Entscheidung beim Nutzer). */
@Composable
internal fun ConflictCard(c: LoadConflict, itemKey: String, s: TodayUiState.Content, vm: TodayViewModel) {
    var choose by rememberSaveable { mutableStateOf(false) }
    val row = s.status(itemKey)
    val changed = row?.overrideExerciseId != null || row?.volumePct != null
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.conflict_hint, c.areas.map { areaLabel(it) }.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
            if (row?.volumePct != null) Text(stringResource(R.string.block_volume_reduced), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (c.replacements.isNotEmpty() && (itemKey == ItemKeys.SHOCK || itemKey == ItemKeys.DENSITY)) {
                    OutlinedButton(onClick = { choose = true }) { Text(stringResource(R.string.action_replace_exercise)) }
                }
                if (row?.volumePct == null) {
                    OutlinedButton(onClick = { vm.reduceBlock(itemKey, true) }) { Text(stringResource(R.string.action_reduce_volume)) }
                }
            }
            // M7 /PF5740/ „Einheit verschieben" → Tausch heute ↔ morgen (/PF5050/)
            OutlinedButton(onClick = { vm.moveToTomorrow() }) { Text(stringResource(R.string.action_move_tomorrow)) }
            if (changed) {
                TextButton(onClick = {
                    vm.reduceBlock(itemKey, false)
                    vm.replaceExercise(itemKey, null)
                }) { Text(stringResource(R.string.action_reset_block)) }
            }
        }
    }
    if (choose) {
        AlertDialog(
            onDismissRequest = { choose = false },
            title = { Text(stringResource(R.string.conflict_replace_title)) },
            text = {
                Column {
                    c.replacements.forEach { id ->
                        TextButton(onClick = { vm.replaceExercise(itemKey, id); choose = false }) { Text(builtinText(s.exercises[id]?.name ?: id)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choose = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
