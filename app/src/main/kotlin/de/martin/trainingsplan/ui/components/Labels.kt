package de.martin.trainingsplan.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.LoadArea
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.usecase.WarningView

/** M5/M6: Anzeige-Texte der neuen Aufzählungen (/PF4030/: Texte nur aus Ressourcen). */

@Composable
fun intensityLabel(i: Intensity): String = stringResource(
    when (i) {
        Intensity.LIGHT -> R.string.intensity_light
        Intensity.MEDIUM -> R.string.intensity_medium
        Intensity.HARD -> R.string.intensity_hard
    },
)

@Composable
fun loadLabel(l: LoadLevel): String = stringResource(
    when (l) {
        LoadLevel.NONE -> R.string.load_none
        LoadLevel.LIGHT -> R.string.load_light
        LoadLevel.MEDIUM -> R.string.load_medium
        LoadLevel.HIGH -> R.string.load_high
    },
)

@Composable
fun areaLabel(a: LoadArea): String = stringResource(
    when (a) {
        LoadArea.LEGS -> R.string.area_legs
        LoadArea.PUSH -> R.string.area_push
        LoadArea.PULL_SHOULDERS -> R.string.area_pull_shoulders
        LoadArea.CORE -> R.string.area_core
        LoadArea.ENDURANCE -> R.string.area_endurance
    },
)

@Composable
fun activityStatusLabel(s: ActivityStatus): String = stringResource(
    when (s) {
        ActivityStatus.PLANNED -> R.string.activity_status_planned
        ActivityStatus.RUNNING -> R.string.activity_status_running
        ActivityStatus.DONE -> R.string.activity_status_done
        ActivityStatus.NOT_HAPPENED -> R.string.activity_status_not_happened
    },
)

@Composable
fun pauseReasonLabel(r: PauseReason): String = stringResource(
    when (r) {
        PauseReason.ILLNESS -> R.string.pause_reason_illness
        PauseReason.VACATION -> R.string.pause_reason_vacation
        PauseReason.OTHER -> R.string.pause_reason_other
    },
)

@Composable
fun causeLabel(c: AdjustmentCause): String = stringResource(
    when (c) {
        AdjustmentCause.AUTO_ACTIVITY -> R.string.adjustment_cause_auto_activity
        AdjustmentCause.AUTO_APPOINTMENT_CANCEL -> R.string.adjustment_cause_auto_appointment_cancel
        AdjustmentCause.MANUAL -> R.string.adjustment_cause_manual
        AdjustmentCause.SWAP -> R.string.adjustment_cause_swap
        AdjustmentCause.PAUSE -> R.string.adjustment_cause_pause
    },
)

@Composable
fun sessionStatusLabel(s: SessionStatus): String = stringResource(
    when (s) {
        SessionStatus.RUNNING -> R.string.session_status_running
        SessionStatus.COMPLETED -> R.string.session_status_completed
        SessionStatus.ABORTED -> R.string.session_status_aborted
    },
)

/** Warntext nach Anhang C. */
@Composable
fun warningText(w: WarningView): String = when (w.type) {
    WarningType.CONSECUTIVE_HEAVY -> stringResource(R.string.warn_consecutive_heavy, weekdayLabel(w.date.dayOfWeek), weekdayLabel(w.date.plusDays(1).dayOfWeek))
    WarningType.SHOCK_LIMIT -> stringResource(R.string.warn_shock_limit, w.context["count"]?.toIntOrNull() ?: 0, w.context["max"]?.toIntOrNull() ?: 2)
    WarningType.NO_REST_DAY -> stringResource(R.string.warn_no_rest_day)
    WarningType.HEAVY_ON_APPOINTMENT_DAY -> stringResource(R.string.warn_heavy_on_appointment, weekdayLabel(w.date.dayOfWeek))
    WarningType.ZERO_RIR -> stringResource(R.string.warn_zero_rir)
    else -> w.type.name
}

/** Einfache Segment-Auswahl als Chip-Reihe. */
@Composable
fun <T> ChipRow(options: List<T>, selected: T?, label: @Composable (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
        }
    }
}
