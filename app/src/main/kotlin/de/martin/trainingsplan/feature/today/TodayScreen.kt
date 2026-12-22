package de.martin.trainingsplan.feature.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.usecase.GtgExerciseState
import de.martin.trainingsplan.feature.gtg.GtgEvent
import de.martin.trainingsplan.feature.activity.EntryRow
import de.martin.trainingsplan.feature.pause.ReentryCard
import de.martin.trainingsplan.ui.components.pauseReasonLabel
import de.martin.trainingsplan.ui.nav.ActivityRoute
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.AssistChip
import de.martin.trainingsplan.feature.gtg.GtgExerciseRow
import de.martin.trainingsplan.feature.gtg.loggedMessage
import de.martin.trainingsplan.feature.gtg.showUndo
import de.martin.trainingsplan.ui.components.DayTypeBand
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.TextResolver
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.weekdayLabel
import de.martin.trainingsplan.ui.nav.PlaceholderKind
import de.martin.trainingsplan.ui.nav.BssRoute
import de.martin.trainingsplan.ui.nav.DensityRoute
import de.martin.trainingsplan.ui.nav.LadderRoute
import de.martin.trainingsplan.ui.nav.ReliabilityRoute
import de.martin.trainingsplan.ui.nav.ShockRoute
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.feature.reliability.notificationsBlocked
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

/**
 * /PF6210/ Screen **Heute**. Zustände: Trainingstag, Ruhetag, Pause. /PF6040/ Aktionszone im unteren Bereich.
 * Erfüllt /LB010/, /LF100/, /LZ010/, /LF550/ (Tagestyp ändern), /LF478/ (Notiz).
 */
@Composable
fun TodayScreen(
    onOpenGtg: () -> Unit,
    onOpenMaxTest: (String?) -> Unit,
    onOpenPlaceholder: (PlaceholderKind) -> Unit,
    onOpenRoute: (Any) -> Unit = {},
    vm: TodayViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshReliability()
        vm.refreshWaveHint()
    }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undoLabel = stringResource(R.string.action_undo)
    val saveFailed = stringResource(R.string.error_save_failed)

    LaunchedEffect(Unit) {
        vm.events.collect { te ->
            when (te) {
                is TodayEvent.QuickAdded -> scope.launch {
                    val msg = context.getString(R.string.act_quick_added, TextResolver.resolve(context, te.templateName))
                    if (snackbar.showUndo(msg, undoLabel)) vm.undoQuickActivity(te.entryId)
                }
                is TodayEvent.Gtg -> when (val e = te.event) {
                    is GtgEvent.Logged -> scope.launch {
                        val content = vm.state.value as? TodayUiState.Content
                        val ex = content?.gtg?.firstOrNull { it.exercise.id == e.result.set.exerciseId }
                        val msg = loggedMessage(context, e.result, ex)
                        if (snackbar.showUndo(msg, undoLabel)) vm.undoSet(e.result.set.id)
                    }
                    GtgEvent.SaveFailed -> scope.launch { snackbar.showSnackbar(saveFailed) }
                }
                is TodayEvent.Moved -> scope.launch {
                    val w = te.warnings
                    snackbar.showSnackbar(
                        when {
                            w == null -> context.getString(R.string.m7_invalid)
                            w.isEmpty() -> context.getString(R.string.swap_moved_tomorrow)
                            else -> context.getString(R.string.swap_done_warnings, w.joinToString(", ") { warningTypeTitle(context, it) })
                        },
                    )
                }
            }
        }
    }
    // M7 /PF5360/ Technik-Check-Dialog nach dem Abhaken
    de.martin.trainingsplan.feature.gtg.TechCheckHost(vm.techCheck) { id ->
        TextResolver.resolve(context, (state as? TodayUiState.Content)?.exercises?.get(id)?.name)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        when (val s = state) {
            TodayUiState.Loading -> LoadingBox()
            is TodayUiState.Error -> Text(s.message, Modifier.padding(padding).padding(16.dp))
            is TodayUiState.Content -> TodayContent(
                s, Modifier.padding(padding), vm, onOpenGtg, onOpenMaxTest, onOpenPlaceholder, onOpenRoute,
            )
        }
    }
}

@Composable
private fun TodayContent(
    s: TodayUiState.Content,
    modifier: Modifier,
    vm: TodayViewModel,
    onOpenGtg: () -> Unit,
    onOpenMaxTest: (String?) -> Unit,
    onOpenPlaceholder: (PlaceholderKind) -> Unit,
    onOpenRoute: (Any) -> Unit,
) {
    var showTypeDialog by rememberSaveable { mutableStateOf(false) }
    var hideNotifBanner by rememberSaveable { mutableStateOf(false) }
    var hideExactBanner by rememberSaveable { mutableStateOf(false) }
    val reliability by vm.reliability.collectAsStateWithLifecycle()
    val delays by vm.delays.collectAsStateWithLifecycle()
    val interrupted by vm.interruptedSince.collectAsStateWithLifecycle()
    val waveDays by vm.waveHint.collectAsStateWithLifecycle()
    var moveFor by remember { mutableStateOf<de.martin.trainingsplan.domain.model.FixedAppointment?>(null) }
    val context = LocalContext.current
    val eff = s.effective
    moveFor?.let { a ->
        de.martin.trainingsplan.feature.week.MoveAppointmentDialog(
            appointment = a,
            date = s.date,
            today = vm.today(),
            onMove = { newDate, start, end -> vm.moveAppointment(a.id, newDate, start, end); moveFor = null },
            onDismiss = { moveFor = null },
        )
    }

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Kopf: Datum, Wochentag, Tagestyp-Band, Kennzeichen
            item {
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.today_header, weekdayLabel(s.date.dayOfWeek), Formats.date(s.date), s.weekNumber),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.WAVES)
                }
            }
            item {
                val marks = buildList {
                    if (s.isDeload) add(stringResource(R.string.mark_deload))
                    if (eff.isAdjusted) add(stringResource(R.string.mark_adjusted, dayTypeLabel(eff.planned)))
                }.joinToString(" · ").ifEmpty { null }
                DayTypeBand(eff.type, subtitle = marks)
            }
            // Banner
            if (s.isDeload) item { BannerCard(stringResource(R.string.banner_deload)) }
            // /PF6210/ /PF6480/ Pausenbanner mit „Pause beenden", Wiedereinstieg, reduzierter Modus
            s.activePause?.let { p ->
                item {
                    val reason = listOfNotNull(pauseReasonLabel(p.reasonCategory), p.reason).joinToString(" – ")
                    val end = p.endDate
                    val text = if (end == null) stringResource(R.string.banner_pause_since, Formats.shortDate(p.startDate), reason)
                    else stringResource(R.string.banner_pause_until, Formats.shortDate(p.startDate), Formats.shortDate(end), reason)
                    BannerCard(text) { TextButton(onClick = { vm.endPause(p) }) { Text(stringResource(R.string.action_end_pause)) } }
                }
            }
            if (eff.paused && s.activePause == null) item { BannerCard(stringResource(R.string.banner_paused)) }
            s.reentry?.let { r -> item { ReentryCard(r) { d, pct, days -> vm.decideReentry(r, d, pct, days) } } }
            s.reduced?.let { r ->
                item {
                    val rEnd = r.endDate
                    BannerCard(
                        if (rEnd != null) stringResource(R.string.banner_reduced, r.volumeFactorPct ?: 100, Formats.shortDate(rEnd))
                        else stringResource(R.string.banner_reduced_open, r.volumeFactorPct ?: 100),
                    ) { TextButton(onClick = { onOpenPlaceholder(PlaceholderKind.PAUSE) }) { Text(stringResource(R.string.action_details)) } }
                }
            }
            // /PF5780/ /PF5790/ Banner automatische Absenkung/Anhebung mit „Rückgängig"
            items(s.banners.size, key = { "auto-$it" }) { i -> AutoBannerCard(s.banners[i], s, vm) }
            if (s.canUndoManual) {
                item {
                    BannerCard(stringResource(R.string.banner_manual, dayTypeLabel(eff.planned), dayTypeLabel(eff.type ?: DayType.REST))) {
                        TextButton(onClick = { vm.undoDayType() }) { Text(stringResource(R.string.action_undo)) }
                    }
                }
            }
            // M8 /PF5690/ Wellen-Hinweis (höchstens einmal je 14 Tage)
            waveDays?.let { n ->
                item(key = "wave") {
                    SectionCard(stringResource(R.string.wave_hint_title)) {
                        Text(stringResource(R.string.wave_hint_text), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.wave_hint_detail, n), style = MaterialTheme.typography.bodySmall)
                        androidx.compose.foundation.layout.Row {
                            TextButton(onClick = { vm.acknowledgeWaveHint() }) { Text(stringResource(R.string.wave_hint_ok)) }
                            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.WAVES)
                        }
                    }
                }
            }
            if (s.openMaxTests.isNotEmpty()) {
                item {
                    val names = s.openMaxTests.map { builtinText(it.name) }.joinToString(", ")
                    BannerCard(stringResource(R.string.banner_open_max_tests, names)) {
                        TextButton(onClick = { onOpenMaxTest(s.openMaxTests.first().id) }) { Text(stringResource(R.string.action_start_max_test)) }
                    }
                }
            }
            // Zuverlässigkeit (/PF2330/, /PF2430/)
            if (reliability.notificationsBlocked() && !hideNotifBanner) {
                item {
                    BannerCard(stringResource(R.string.banner_notifications_off)) {
                        TextButton(onClick = { runCatching { context.startActivity(vm.notificationSettingsIntent()) } }) { Text(stringResource(R.string.action_allow)) }
                        TextButton(onClick = { hideNotifBanner = true }) { Text(stringResource(R.string.action_dismiss)) }
                    }
                }
            }
            if (!reliability.exactAlarmsAllowed && !hideExactBanner) {
                item {
                    BannerCard(stringResource(R.string.banner_exact_off)) {
                        TextButton(onClick = { onOpenRoute(ReliabilityRoute) }) { Text(stringResource(R.string.action_check)) }
                        TextButton(onClick = { hideExactBanner = true }) { Text(stringResource(R.string.action_dismiss)) }
                    }
                }
            }
            if (delays.showHint) {
                item {
                    BannerCard(stringResource(R.string.banner_delays)) {
                        TextButton(onClick = { onOpenRoute(ReliabilityRoute) }) { Text(stringResource(R.string.action_check)) }
                    }
                }
            }
            // M7 /PF5950/ „Erinnerungen waren unterbrochen" (Lücke im reminder_log)
            interrupted?.let { since ->
                item {
                    BannerCard(stringResource(R.string.banner_interrupted, Formats.shortDate(since))) {
                        TextButton(onClick = { onOpenRoute(ReliabilityRoute) }) { Text(stringResource(R.string.action_check)) }
                        TextButton(onClick = { vm.dismissInterruption() }) { Text(stringResource(R.string.action_dismiss)) }
                    }
                }
            }
            // M7 /PF5750/ unbestätigte geplante Einheiten vergangener Tage
            if (s.unconfirmed.isNotEmpty()) {
                items(s.unconfirmed, key = { "unc-" + it.id }) { e ->
                    val t = s.templates.firstOrNull { it.id == e.templateId }
                    BannerCard(stringResource(R.string.followup_unconfirmed, builtinText(t?.name), Formats.shortDate(e.date))) {
                        TextButton(onClick = { vm.answerFollowup(e.id, true) }) { Text(stringResource(R.string.followup_yes)) }
                        TextButton(onClick = { vm.answerFollowup(e.id, false) }) { Text(stringResource(R.string.followup_no)) }
                    }
                }
            }
            // Laufende Einheit (/PF3060/)
            s.running.firstOrNull()?.let { run ->
                item {
                    val title = stringResource(
                        when (run.itemKey) {
                            ItemKeys.SHOCK -> R.string.block_shock
                            ItemKeys.LADDER -> R.string.block_ladder
                            ItemKeys.BSS -> R.string.block_bss
                            else -> R.string.block_density
                        },
                    )
                    BannerCard(stringResource(R.string.today_running_session, title)) {
                        TextButton(onClick = { onOpenRoute(routeFor(run.itemKey)) }) { Text(stringResource(R.string.action_continue)) }
                    }
                }
            }
            // Fremdtermin-Hinweis (/LE170/, /PF5760/) mit „Heute aussetzen" (/LF160/)
            if (s.appointments.isNotEmpty() && !eff.paused) {
                items(s.appointments, key = { "appt-" + it.id }) { a ->
                    val suspended = a.id in s.suspendedAppointmentIds
                    val moved = s.movedAppointments[a.id]
                    val text = if (moved != null) {
                        // M7 /PF5760/ verschoben (nicht ausgesetzt)
                        stringResource(R.string.week_appointment_moved, builtinText(a.name), Formats.shortDate(moved.newDate ?: s.date), Formats.minutes(moved.newStartMin ?: a.startMin))
                    } else {
                        stringResource(
                            if (suspended) R.string.today_appointment_suspended else R.string.today_appointment,
                            builtinText(a.name), Formats.minutes(a.startMin), Formats.minutes(a.endMin),
                        )
                    }
                    SectionCard(null) {
                        Text(text, style = MaterialTheme.typography.bodyLarge)
                        if (s.shoulderHint && !suspended && moved == null) Text(stringResource(R.string.today_shoulder_hint), style = MaterialTheme.typography.bodyMedium)
                        val inactive = suspended || moved != null
                        androidx.compose.foundation.layout.Row {
                            TextButton(onClick = { vm.setAppointmentSuspended(a.id, !inactive) }) {
                                Text(stringResource(if (inactive) R.string.action_restore_appointment else R.string.action_suspend_appointment))
                            }
                            // M8 /PF5760/ Verschieben auch in Heute (Lücke aus M7, Abweichung 45 aufgehoben)
                            if (!inactive) TextButton(onClick = { moveFor = a }) { Text(stringResource(R.string.today_move_appointment)) }
                        }
                    }
                }
            }
            // M7 /PF5760/ auf heute verschobene Termine (mit Schulter-Hinweis /LE170/)
            if (s.movedIn.isNotEmpty() && !eff.paused) {
                items(s.movedIn, key = { "moved-" + it.second.id }) { (a, ex) ->
                    SectionCard(null) {
                        Text(
                            stringResource(
                                R.string.week_appointment_moved_in, builtinText(a.name), Formats.minutes(ex.newStartMin ?: a.startMin),
                                Formats.minutes(ex.newEndMin ?: a.endMin), Formats.shortDate(ex.date),
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (s.shoulderHint) Text(stringResource(R.string.today_shoulder_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            // „nächste Erinnerung um …" (/PF6210/, /PF5340/)
            s.reminders?.takeIf { it.active }?.let { r ->
                item {
                    Column {
                        val next = r.plan.next
                        Text(
                            if (next != null) stringResource(R.string.today_next_reminder, Formats.time(next.at, s.zone))
                            else stringResource(R.string.today_no_more_reminders),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (r.plan.unscheduledSets > 0) {
                            Text(stringResource(R.string.today_unscheduled, r.plan.unscheduledSets), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            // /LF534/ Fremdeinheiten des Tages mit Belastungshinweis
            if (s.activitiesEnabled && s.activities.isNotEmpty()) {
                item { Text(stringResource(R.string.act_today_title), style = MaterialTheme.typography.titleMedium) }
                items(s.activities, key = { "act-" + it.id }) { e ->
                    EntryRow(e, s.templates.firstOrNull { it.id == e.templateId }, showDate = false) { onOpenRoute(ActivityRoute(entryId = e.id)) }
                }
            }
            // /PF5670/ Warnkarten (nie blockierend)
            if (s.warnings.isNotEmpty() && !eff.paused) {
                items(s.warnings, key = { "w-" + it.dedupeKey }) { w -> WarningCard(w, onStatus = { st -> vm.setWarning(w, st) }) }
            }

            // Blockliste
            items(s.blocks, key = { it.itemKey }) { block ->
                BlockCard(block, s, vm, onOpenGtg, onOpenPlaceholder, onOpenRoute)
            }
            if (s.blocks.isEmpty() && !eff.paused) item { Text(stringResource(R.string.today_no_blocks)) }
            // /LF558/ entfallene Blöcke: eingeklappt, kein Nachholen, manuell startbar
            if (s.dropped.isNotEmpty()) item { DroppedSection(s, onOpenRoute) }

            // Tagestyp ändern (/PF5060/)
            item {
                OutlinedButton(onClick = { showTypeDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_change_day_type))
                }
            }
            // Notiz (/PF5890/)
            item { NoteField(s, vm) }
        }

        // Untere Aktionszone (/PF6040/, /PF6210/): Schnellaktion „Heute: Fremdeinheit" (/PF6470/) + Pause (/PF6480/)
        if (s.activitiesEnabled && s.templates.any { it.active }) {
            LazyRow(
                Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Text(stringResource(R.string.act_quick_title), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp)) }
                items(s.templates.filter { it.active }, key = { "q-" + it.id }) { t ->
                    AssistChip(onClick = { vm.quickActivity(t) }, label = { Text(builtinText(t.name)) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (s.activitiesEnabled) {
                OutlinedButton(onClick = { onOpenPlaceholder(PlaceholderKind.ACTIVITY) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.action_activity_quick))
                }
            }
            OutlinedButton(onClick = { onOpenPlaceholder(PlaceholderKind.PAUSE) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(stringResource(R.string.action_pause_training))
            }
        }
    }

    if (showTypeDialog) {
        DayTypeDialog(
            current = eff.type,
            planned = eff.planned,
            onSelect = { vm.setDayType(it); showTypeDialog = false },
            onDismiss = { showTypeDialog = false },
        )
    }
}

@Composable
internal fun BannerCard(text: String, action: @Composable () -> Unit = {}) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            action()
        }
    }
}

@Composable
internal fun statusLabel(status: ItemStatus): String = stringResource(
    when (status) {
        ItemStatus.OPEN -> R.string.status_open
        ItemStatus.DONE -> R.string.status_done
        ItemStatus.SKIPPED_TODAY -> R.string.status_skipped
        ItemStatus.DROPPED -> R.string.status_dropped
    },
)

@Composable
private fun BlockCard(
    block: ProgramBlock,
    s: TodayUiState.Content,
    vm: TodayViewModel,
    onOpenGtg: () -> Unit,
    onOpenPlaceholder: (PlaceholderKind) -> Unit,
    onOpenRoute: (Any) -> Unit,
) {
    fun exName(id: String) = s.exercises[id]?.name
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BlockCardInner(block, s, vm, onOpenGtg, onOpenPlaceholder, onOpenRoute, ::exName)
        s.conflicts[block.itemKey]?.let { c -> ConflictCard(c, block.itemKey, s, vm) }
    }
}

@Composable
private fun BlockCardInner(
    block: ProgramBlock,
    s: TodayUiState.Content,
    vm: TodayViewModel,
    onOpenGtg: () -> Unit,
    onOpenPlaceholder: (PlaceholderKind) -> Unit,
    onOpenRoute: (Any) -> Unit,
    exName: (String) -> String?,
) {
    when (block) {
        is ProgramBlock.Gtg -> SectionCard(stringResource(R.string.block_gtg)) {
            s.gtg.forEach { ex: GtgExerciseState ->
                GtgExerciseRow(ex, compact = true, onLog = { vm.logSet(ex.exercise.id) }, onOpen = onOpenGtg)
            }
            TextButton(onClick = onOpenGtg) { Text(stringResource(R.string.action_open_gtg)) }
        }
        is ProgramBlock.Shock -> SessionBlock(
            title = stringResource(R.string.block_shock),
            detail = stringResource(R.string.block_shock_detail, builtinText(exName(block.exerciseId)), block.sets, block.reps),
            status = block.status,
            onOpen = { onOpenRoute(ShockRoute(chain = true)) },
            onSkip = { vm.setBlockSkipped(block.itemKey, it) },
        )
        is ProgramBlock.Ladder -> SessionBlock(
            title = stringResource(R.string.block_ladder),
            detail = stringResource(R.string.block_ladder_detail, block.ladderCount, block.pushTopRung, block.pullTopRung),
            status = block.status,
            onOpen = { onOpenRoute(LadderRoute(chain = true)) },
            onSkip = { vm.setBlockSkipped(block.itemKey, it) },
        )
        is ProgramBlock.Bss -> SessionBlock(
            title = stringResource(R.string.block_bss),
            detail = stringResource(R.string.block_bss_detail, block.setsPerSide),
            status = block.status,
            onOpen = { onOpenRoute(BssRoute) },
            onSkip = { vm.setBlockSkipped(block.itemKey, it) },
        )
        is ProgramBlock.Density -> SessionBlock(
            title = stringResource(R.string.block_density),
            detail = stringResource(R.string.block_density_detail, builtinText(exName(block.exerciseId)), block.durationMin),
            status = block.status,
            onOpen = { onOpenRoute(DensityRoute) },
            onSkip = { vm.setBlockSkipped(block.itemKey, it) },
        )
        is ProgramBlock.SetBlock -> SessionBlock(
            title = builtinText(exName(block.exerciseId)),
            detail = stringResource(R.string.block_sets_detail, block.sets, block.reps, block.restSec),
            status = block.status,
            onOpen = { onOpenRoute(de.martin.trainingsplan.ui.nav.SetBlockRoute(block.itemKey)) },
            onSkip = { vm.setBlockSkipped(block.itemKey, it) },
        )
        is ProgramBlock.TechCheck -> SessionBlock(
            title = stringResource(R.string.block_tech_check),
            detail = stringResource(R.string.block_tech_check_detail),
            status = block.status,
            onOpen = onOpenGtg,
            onSkip = { vm.setBlockSkipped(block.itemKey, it) },
        )
        ProgramBlock.RestInfo -> SectionCard(stringResource(R.string.block_rest)) {
            if (s.showRecoveryHints) Text(stringResource(R.string.rest_hints), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.rest_no_reminders), style = MaterialTheme.typography.bodyMedium)
        }
        ProgramBlock.InterimReview -> SessionBlock(
            title = stringResource(R.string.block_interim_review),
            detail = stringResource(R.string.block_interim_review_detail),
            status = null,
            onOpen = { onOpenPlaceholder(PlaceholderKind.REST_DAY) },
            onSkip = null,
        )
        ProgramBlock.JointCheck -> SessionBlock(
            title = stringResource(R.string.block_joint_check),
            detail = stringResource(R.string.block_joint_check_detail),
            status = null,
            onOpen = { onOpenPlaceholder(PlaceholderKind.REST_DAY) },
            onSkip = null,
        )
    }
}

@Composable
internal fun SessionBlock(
    title: String,
    detail: String,
    status: ItemStatus?,
    onOpen: () -> Unit,
    onSkip: ((Boolean) -> Unit)?,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (status != null) Text(statusLabel(status), style = MaterialTheme.typography.labelLarge)
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            if (onSkip != null && status != null && status != ItemStatus.DONE) {
                val skipped = status == ItemStatus.SKIPPED_TODAY
                TextButton(onClick = { onSkip(!skipped) }) {
                    Text(stringResource(if (skipped) R.string.action_unskip else R.string.action_skip_today))
                }
            }
        }
    }
}

@Composable
private fun NoteField(s: TodayUiState.Content, vm: TodayViewModel) {
    var text by rememberSaveable(s.date) { mutableStateOf(s.note.orEmpty()) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it.take(2000)
            vm.onNoteChanged(s.date, text)
        },
        label = { Text(stringResource(R.string.note_label)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
    )
}

@Composable
fun DayTypeDialog(
    current: DayType?,
    planned: DayType,
    onSelect: (DayType) -> Unit,
    onDismiss: () -> Unit,
    onUndo: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_day_type_title)) },
        dismissButton = {
            if (onUndo != null) TextButton(onClick = onUndo) { Text(stringResource(R.string.action_reset_to_plan)) }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.dialog_day_type_planned, dayTypeLabel(planned)))
                DayType.entries.reversed().forEach { t ->
                    val selected = t == current
                    if (selected) {
                        Button(onClick = { onSelect(t) }, Modifier.fillMaxWidth()) { Text(dayTypeLabel(t)) }
                    } else {
                        OutlinedButton(onClick = { onSelect(t) }, Modifier.fillMaxWidth()) { Text(dayTypeLabel(t)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Route einer laufenden Einheit (/PF3060/). */
fun routeFor(itemKey: String): Any = when (itemKey) {
    ItemKeys.SHOCK -> ShockRoute()
    ItemKeys.LADDER -> LadderRoute()
    ItemKeys.BSS -> BssRoute
    else -> DensityRoute
}
