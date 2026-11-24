package de.martin.trainingsplan.feature.week

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.feature.today.DayTypeDialog
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.DayTypeChip
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.weekdayLabel
import de.martin.trainingsplan.ui.nav.PlaceholderKind

/** /PF6220/ Screen **Woche** (Anzeige + Bearbeiten + manuelle Tagesanpassung). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun WeekScreen(
    onEdit: () -> Unit,
    onOpenPlaceholder: (PlaceholderKind) -> Unit,
    onOpenRoute: (Any) -> Unit = {},
    vm: WeekViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val deload by vm.deloadInfo.collectAsStateWithLifecycle()
    var dialogFor by remember { mutableStateOf<WeekDayRow?>(null) }
    var swapOpen by remember { mutableStateOf(false) }
    var moveFor by remember { mutableStateOf<Pair<WeekDayRow, de.martin.trainingsplan.domain.model.FixedAppointment>?>(null) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.events.collect { e ->
            val msg = when (e) {
                is WeekEvent.Swapped -> if (e.warnings.isEmpty()) context.getString(R.string.swap_done)
                else context.getString(R.string.swap_done_warnings, e.warnings.joinToString(", ") { de.martin.trainingsplan.feature.today.warningTypeTitle(context, it) })
                WeekEvent.Invalid -> context.getString(R.string.m7_invalid)
                WeekEvent.Done -> context.getString(R.string.m7_saved)
            }
            snackbar.showSnackbar(msg)
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(stringResource(R.string.nav_week)) {
                de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.SWAP)
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit_week_plan)) }
            }
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        when (val s = state) {
            WeekUiState.Loading -> LoadingBox()
            is WeekUiState.Content -> {
                var drag = 0f
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .pointerInput(Unit) {
                            // Wochenwechsel per Wischen (/PF6220/)
                            detectHorizontalDragGestures(
                                onDragStart = { drag = 0f },
                                onDragEnd = {
                                    if (drag > 120) vm.previousWeek() else if (drag < -120) vm.nextWeek()
                                },
                            ) { _, amount -> drag += amount }
                        },
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = vm::previousWeek) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.action_prev_week))
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(R.string.week_title, s.weekNumber), style = MaterialTheme.typography.titleLarge)
                                Text(
                                    stringResource(R.string.week_range, Formats.shortDate(s.weekStart), Formats.date(s.weekStart.plusDays(6))),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (s.programWeek >= 1) Text(stringResource(R.string.week_program_week, s.programWeek), style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = vm::nextWeek) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.action_next_week))
                            }
                        }
                    }
                    if (s.isDeload) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                                Text(stringResource(R.string.banner_deload), Modifier.padding(12.dp))
                            }
                        }
                    }
                    if (!s.isCurrentWeek) {
                        item { TextButton(onClick = vm::currentWeek) { Text(stringResource(R.string.action_current_week)) } }
                    }
                    items(s.rows, key = { it.date.toString() }) { row ->
                        DayRow(
                            row, s.templates, onClick = { if (row.editable) dialogFor = row },
                            onToggleAppointment = { id, s -> vm.setSuspended(id, row.date, s) },
                            onMove = { a -> moveFor = row to a },
                        )
                    }
                    // M7 /PF5050/ Tag tauschen, /PF5620/ Deload vorziehen/verschieben
                    item {
                        OutlinedButton(onClick = { swapOpen = true }, Modifier.fillMaxWidth(), enabled = s.rows.count { it.editable } >= 1) {
                            Text(stringResource(R.string.swap_action))
                        }
                    }
                    deload?.let { d -> item { DeloadCard(d, vm) } }
                    // /PF6220/ Warnliste der Woche (nie blockierend)
                    if (s.warnings.isNotEmpty()) {
                        item { Text(stringResource(R.string.warnings_title), style = MaterialTheme.typography.titleMedium) }
                        items(s.warnings, key = { "w-" + it.dedupeKey }) { w ->
                            de.martin.trainingsplan.feature.today.WarningCard(w, onStatus = { st -> vm.setWarning(w, st) })
                        }
                    }
                    // /LF536/ Wochenübersicht der Fremdbelastung mit Vorwoche (nur Information, /LF530/)
                    if (s.activitiesEnabled) {
                        item { ActivityLoadCard(s) }
                        if (s.isCurrentWeek) {
                            item {
                                Text(stringResource(R.string.act_quick_title), style = MaterialTheme.typography.labelLarge)
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    s.templates.filter { it.active }.forEach { t ->
                                        androidx.compose.material3.AssistChip(onClick = { vm.quick(t.id) }, label = { Text(builtinText(t.name)) })
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onEdit, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_edit_week_plan)) }
                            OutlinedButton(onClick = { onOpenPlaceholder(PlaceholderKind.ACTIVITY) }, Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.action_plan_activity))
                            }
                            OutlinedButton(onClick = { onOpenPlaceholder(PlaceholderKind.WEEK_REVIEW) }, Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.title_week_review))
                            }
                        }
                    }
                }
            }
        }
    }

    dialogFor?.let { row ->
        DayTypeDialog(
            current = row.effective.type,
            planned = row.effective.planned,
            onSelect = { vm.setDayType(row.date, it); dialogFor = null },
            onDismiss = { dialogFor = null },
            onUndo = if (row.canUndo) ({ vm.undo(row.date); dialogFor = null }) else null,
        )
    }
    if (swapOpen) {
        (state as? WeekUiState.Content)?.let { s ->
            SwapDialog(
                start = s.rows.firstOrNull { r -> r.editable }?.date ?: vm.today(),
                onSwap = { a, b -> vm.swap(a, b); swapOpen = false },
                onDismiss = { swapOpen = false },
            )
        }
    }
    moveFor?.let { (row, a) ->
        MoveAppointmentDialog(
            appointment = a,
            date = row.date,
            today = vm.today(),
            onMove = { newDate, start, end -> vm.move(a.id, row.date, newDate, start, end); moveFor = null },
            onDismiss = { moveFor = null },
        )
    }
}

/** /PF5620/ Deload vorziehen (laufende/nächste Woche) bzw. verschieben (berechnete Deload-Woche); Overrides rückgängig. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DeloadCard(d: de.martin.trainingsplan.domain.usecase.DeloadShiftInfo, vm: WeekViewModel) {
    de.martin.trainingsplan.ui.components.SectionCard(stringResource(R.string.deload_shift_title)) {
        Text(
            d.nextDeloadWeek?.let { stringResource(R.string.deload_next, Formats.date(it)) } ?: stringResource(R.string.deload_none),
            style = MaterialTheme.typography.bodyMedium,
        )
        val next = d.currentWeek.plusWeeks(1)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!d.currentIsDeload) OutlinedButton(onClick = { vm.pullDeloadForward(d.currentWeek) }) { Text(stringResource(R.string.deload_pull_this)) }
            if (d.nextDeloadWeek != next) OutlinedButton(onClick = { vm.pullDeloadForward(next) }) { Text(stringResource(R.string.deload_pull_next)) }
            d.nextDeloadWeek?.let { w -> OutlinedButton(onClick = { vm.postponeDeload(w) }) { Text(stringResource(R.string.deload_postpone)) } }
        }
        d.overrides.filterKeys { !it.isBefore(d.currentWeek) }.toSortedMap().forEach { (w, o) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (o == de.martin.trainingsplan.domain.model.DeloadOverride.FORCE_ON) R.string.deload_override_on else R.string.deload_override_off, Formats.date(w)),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { vm.undoDeloadOverride(w) }) { Text(stringResource(R.string.action_undo)) }
            }
        }
    }
}

/** /PF5050/ Zwei Daten wählen (beide ≥ heute, Abstand ≤ 7 Tage). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SwapDialog(start: java.time.LocalDate, onSwap: (java.time.LocalDate, java.time.LocalDate) -> Unit, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var b by remember { mutableStateOf<java.time.LocalDate?>(null) }
    val days = (0L..13L).map { start.plusDays(it) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.swap_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.swap_text), style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    days.forEach { d ->
                        val selected = d == a || d == b
                        val reachable = a == null || d == a || kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(a, d)) <= 7
                        androidx.compose.material3.FilterChip(
                            selected = selected,
                            enabled = reachable,
                            onClick = {
                                when {
                                    d == a -> { a = b; b = null }
                                    d == b -> b = null
                                    a == null -> a = d
                                    else -> b = d
                                }
                            },
                            label = { Text("${weekdayLabel(d.dayOfWeek).take(2)} ${Formats.shortDate(d)}") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { val x = a; val y = b; if (x != null && y != null) onSwap(x, y) }, enabled = a != null && b != null) {
                Text(stringResource(R.string.swap_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** /PF5760/ Fremdtermin für ein Datum verschieben: neues Datum (±7 Tage) und Uhrzeit (15-Min-Raster). */
@Composable
internal fun MoveAppointmentDialog(
    appointment: de.martin.trainingsplan.domain.model.FixedAppointment,
    date: java.time.LocalDate,
    today: java.time.LocalDate,
    onMove: (java.time.LocalDate, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var offset by remember { mutableStateOf(0L) }
    var startMin by remember { mutableStateOf(appointment.startMin) }
    var duration by remember { mutableStateOf(appointment.endMin - appointment.startMin) }
    val newDate = date.plusDays(offset)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_title, builtinText(appointment.name))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                de.martin.trainingsplan.ui.components.ValueStepper(
                    stringResource(R.string.move_date), "${weekdayLabel(newDate.dayOfWeek).take(2)} ${Formats.shortDate(newDate)}",
                    canDec = offset > -7 && newDate.minusDays(1) >= today, canInc = offset < 7, onDec = { offset-- }, onInc = { offset++ },
                )
                de.martin.trainingsplan.ui.components.TimeStepper(stringResource(R.string.move_start), startMin, max = 1440 - duration) { startMin = it }
                de.martin.trainingsplan.ui.components.ValueStepper(
                    stringResource(R.string.move_duration), stringResource(R.string.act_duration_min, duration),
                    canDec = duration > 15, canInc = startMin + duration + 15 <= 1440, onDec = { duration -= 15 }, onInc = { duration += 15 },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onMove(newDate, startMin, startMin + duration) }) { Text(stringResource(R.string.move_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ActivityLoadCard(s: WeekUiState.Content) {
    de.martin.trainingsplan.ui.components.SectionCard(stringResource(R.string.week_activity_load)) {
        val t = s.activityTotals
        val p = s.activityTotalsPrev
        if (t.count == 0 && p.count == 0) {
            Text(stringResource(R.string.review_no_activities), style = MaterialTheme.typography.bodySmall)
        } else {
            Text(stringResource(R.string.review_activities, t.count, t.durationMin, p.count, p.durationMin), style = MaterialTheme.typography.bodyMedium)
            if (t.areas.isNotEmpty()) {
                val areas = t.areas.entries.map { "${de.martin.trainingsplan.ui.components.areaLabel(it.key)} ${de.martin.trainingsplan.ui.components.loadLabel(it.value)}" }
                Text(stringResource(R.string.review_areas, areas.joinToString(", ")), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DayRow(
    row: WeekDayRow,
    templates: List<de.martin.trainingsplan.domain.model.ActivityTemplate>,
    onClick: () -> Unit,
    onToggleAppointment: (String, Boolean) -> Unit,
    onMove: (de.martin.trainingsplan.domain.model.FixedAppointment) -> Unit = {},
) {
    val colors = if (row.isToday) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    } else {
        CardDefaults.cardColors()
    }
    Card(Modifier.fillMaxWidth().clickable(enabled = row.editable, onClick = onClick), colors = colors) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${weekdayLabel(row.date.dayOfWeek)} ${Formats.shortDate(row.date)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (row.isToday) FontWeight.Bold else FontWeight.Normal,
                )
                if (row.effective.isAdjusted) {
                    Text(stringResource(R.string.week_planned, dayTypeLabel(row.effective.planned)), style = MaterialTheme.typography.bodySmall)
                }
                // /LF534/ Fremdeinheiten (Art, Uhrzeit, Dauer, Intensität)
                row.activities.forEach { e ->
                    val t = templates.firstOrNull { it.id == e.templateId }
                    val zone = runCatching { java.time.ZoneId.of(e.zoneId) }.getOrDefault(java.time.ZoneId.systemDefault())
                    Text(
                        stringResource(
                            R.string.act_entry_row, builtinText(t?.name), e.startAt?.let { Formats.time(it, zone) } ?: stringResource(R.string.act_entry_no_time),
                            stringResource(R.string.act_duration_min, e.durationMin ?: t?.typicalDurationMin ?: 0),
                            de.martin.trainingsplan.ui.components.intensityLabel(e.intensity),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                row.appointments.forEach { a ->
                    val ex = row.exceptions.firstOrNull { it.appointmentId == a.id }
                    val suspended = a.id in row.suspendedIds
                    val moved = ex?.kind == de.martin.trainingsplan.domain.model.AppointmentExceptionKind.MOVED
                    Text(
                        when {
                            moved -> stringResource(
                                R.string.week_appointment_moved, builtinText(a.name), Formats.shortDate(ex!!.newDate ?: row.date),
                                Formats.minutes(ex.newStartMin ?: a.startMin),
                            )
                            suspended -> stringResource(R.string.week_appointment_suspended, builtinText(a.name))
                            else -> stringResource(R.string.week_appointment, builtinText(a.name), Formats.minutes(a.startMin), Formats.minutes(a.endMin))
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (row.editable) {
                        Row {
                            TextButton(onClick = { onToggleAppointment(a.id, !suspended) }) {
                                Text(stringResource(if (suspended) R.string.action_restore_appointment else R.string.action_suspend))
                            }
                            if (!suspended) TextButton(onClick = { onMove(a) }) { Text(stringResource(R.string.move_action)) }
                        }
                    }
                }
                // /PF5760/ hierher verschobene Termine
                row.movedIn.forEach { (a, ex) ->
                    Text(
                        stringResource(
                            R.string.week_appointment_moved_in, builtinText(a.name), Formats.minutes(ex.newStartMin ?: a.startMin),
                            Formats.minutes(ex.newEndMin ?: a.endMin), Formats.shortDate(ex.date),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                DayTypeChip(row.effective.type)
                row.completion?.let { Text(stringResource(R.string.week_completion, (it * 100).toInt()), style = MaterialTheme.typography.labelSmall) }
                if (row.hasWarning) Text(stringResource(R.string.week_warning_mark), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
