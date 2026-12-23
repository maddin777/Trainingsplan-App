package de.martin.trainingsplan.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import de.martin.trainingsplan.domain.settings.BoolKey
import de.martin.trainingsplan.domain.settings.EnumKey
import de.martin.trainingsplan.domain.settings.EnumSetKey
import de.martin.trainingsplan.domain.settings.InstantKey
import de.martin.trainingsplan.domain.settings.IntKey
import de.martin.trainingsplan.domain.settings.NullableIntKey
import de.martin.trainingsplan.domain.settings.ReentryTiersKey
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingKey
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.settings.StringKey
import de.martin.trainingsplan.domain.settings.TimeKey
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.TextResolver
import de.martin.trainingsplan.ui.components.groupLabel
import de.martin.trainingsplan.ui.components.optionLabel
import de.martin.trainingsplan.ui.components.settingLabel
import de.martin.trainingsplan.ui.nav.AppointmentsRoute
import de.martin.trainingsplan.ui.nav.OnboardingRoute
import de.martin.trainingsplan.ui.nav.PlaceholderKind
import de.martin.trainingsplan.ui.nav.ReliabilityRoute
import de.martin.trainingsplan.ui.nav.ReminderWindowsRoute
import de.martin.trainingsplan.feature.placeholder.titleRes
import java.util.Locale

private val userGroups = SettingGroup.entries.filter { it != SettingGroup.INTERNAL }

/**
 * /PF6320/ Einstellungen: Gruppen G01–G14 (= Lastenheft 7.1–7.14), Suchfeld über Name, Gruppe und Synonyme,
 * Zusatzeinträge Zuverlässigkeit, Daten, Hilfe (Platzhalter bis M3/M6). Erfüllt /LB120/, /LZ080/.
 */
@Composable
fun SettingsScreen(
    onOpenGroup: (SettingGroup, String?) -> Unit,
    onOpenPlaceholder: (PlaceholderKind) -> Unit,
    onOpenRoute: (Any) -> Unit,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.nav_settings)) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.settings_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val q = query.trim().lowercase(Locale.GERMANY)
            if (q.isNotEmpty()) {
                val hits = SettingsCatalog.all.filter { !it.internal }.filter { key ->
                    val label = TextResolver.byName(context, TextResolver.settingResName(key)).orEmpty()
                    val group = TextResolver.byName(context, TextResolver.groupResName(key.group)).orEmpty()
                    (listOf(label, group, key.key) + key.searchTerms).any { it.lowercase(Locale.GERMANY).contains(q) }
                }
                if (hits.isEmpty()) item { Text(stringResource(R.string.settings_no_hits)) }
                items(hits, key = { it.key }) { key ->
                    Card(Modifier.fillMaxWidth().clickable { onOpenGroup(key.group, key.key) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(settingLabel(key), style = MaterialTheme.typography.bodyLarge)
                            Text(groupLabel(key.group), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else {
                items(userGroups, key = { it.name }) { g ->
                    Card(Modifier.fillMaxWidth().clickable { onOpenGroup(g, null) }) {
                        Text("${g.code} · ${groupLabel(g)}", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                item {
                    Card(Modifier.fillMaxWidth().clickable { onOpenRoute(ReliabilityRoute) }) {
                        Text(stringResource(R.string.title_reliability), Modifier.padding(16.dp))
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth().clickable { onOpenRoute(OnboardingRoute) }) {
                        Text(stringResource(R.string.title_onboarding), Modifier.padding(16.dp))
                    }
                }
                val extras = listOf(
                    PlaceholderKind.ACTIVITY_TYPES, PlaceholderKind.PAUSE, PlaceholderKind.DATA, PlaceholderKind.HELP,
                )
                items(extras, key = { "extra-" + it.name }) { k ->
                    Card(Modifier.fillMaxWidth().clickable { onOpenPlaceholder(k) }) {
                        Text(stringResource(k.titleRes()), Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}

/** /PF6320/ Screen einer Einstellungsgruppe. */
@Composable
fun SettingsGroupScreen(
    onBack: () -> Unit,
    onOpenRoute: (Any) -> Unit,
    vm: SettingsGroupViewModel = hiltViewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val programStart by vm.programStart.collectAsStateWithLifecycle()
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val invalid = stringResource(R.string.settings_invalid)
    LaunchedEffect(Unit) { vm.rejected.collect { snackbar.showSnackbar(invalid) } }

    Scaffold(
        topBar = { AppTopBar(groupLabel(vm.group), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val s = settings
        if (s == null) {
            LoadingBox()
            return@Scaffold
        }
        val keys = SettingsCatalog.inGroup(vm.group).filter { !it.internal }
        val tables = SettingsCatalog.tableSettings.filter { it.group == vm.group }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (vm.group == SettingGroup.WEEK_PLAN) {
                item {
                    Card(Modifier.fillMaxWidth().clickable { onOpenRoute(de.martin.trainingsplan.ui.nav.CompositionRoute) }) {
                        Text(stringResource(R.string.title_composition), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            items(keys, key = { it.key }) { key ->
                val highlighted = key.key == vm.highlightKey
                Card(
                    Modifier.fillMaxWidth(),
                    colors = if (highlighted) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer) else CardDefaults.cardColors(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(settingLabel(key), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            if (s.isCustomized(key)) {
                                TextButton(onClick = { vm.reset(key) }) { Text(stringResource(R.string.action_reset_default)) }
                            }
                        }
                        SettingEditor(key, s) { vm.set(key, it) }
                    }
                }
            }
            if (tables.isNotEmpty()) {
                item { Text(stringResource(R.string.settings_tables), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                // M3: eigene Editoren für Termine (G02) und Zeitfenster/Ruhezeiten (G13).
                when (vm.group) {
                    SettingGroup.APPOINTMENTS -> item {
                        Card(Modifier.fillMaxWidth().clickable { onOpenRoute(AppointmentsRoute) }) {
                            Text(stringResource(R.string.table_open_appointments), Modifier.padding(12.dp))
                        }
                    }
                    SettingGroup.REMINDERS -> item {
                        Card(Modifier.fillMaxWidth().clickable { onOpenRoute(ReminderWindowsRoute) }) {
                            Text(stringResource(R.string.table_open_windows), Modifier.padding(12.dp))
                        }
                    }
                    SettingGroup.ACTIVITIES -> item {
                        Card(Modifier.fillMaxWidth().clickable { onOpenRoute(de.martin.trainingsplan.ui.nav.ActivityTypesRoute) }) {
                            Text(stringResource(R.string.title_activity_types), Modifier.padding(12.dp))
                        }
                    }
                    SettingGroup.DATA -> item {
                        Card(Modifier.fillMaxWidth().clickable { onOpenRoute(de.martin.trainingsplan.ui.nav.DataRoute) }) {
                            Text(stringResource(R.string.title_data), Modifier.padding(12.dp))
                        }
                    }
                    else -> Unit
                }
                // Listen-Einstellungen, die in eigenen Screens bearbeitet werden: je Ziel eine Karte.
                val editors: List<Pair<Int, Any>> = when (vm.group) {
                    SettingGroup.WEEK_PLAN -> listOf(R.string.settings_open_week_plan to de.martin.trainingsplan.ui.nav.WeekEditRoute)
                    SettingGroup.DENSITY -> listOf(R.string.settings_open_density to de.martin.trainingsplan.ui.nav.WeekEditRoute)
                    SettingGroup.SHOCK -> listOf(R.string.settings_open_shock to de.martin.trainingsplan.ui.nav.WeekEditRoute)
                    SettingGroup.SET_SIZE -> listOf(R.string.settings_open_set_size to de.martin.trainingsplan.ui.nav.ExercisesRoute)
                    SettingGroup.GTG -> listOf(R.string.settings_open_gtg to de.martin.trainingsplan.ui.nav.ExercisesRoute)
                    SettingGroup.PROGRESSION -> listOf(R.string.settings_open_progression to de.martin.trainingsplan.ui.nav.ExercisesRoute)
                    else -> emptyList()
                }
                items(editors, key = { it.first }) { (label, route) ->
                    Card(Modifier.fillMaxWidth().clickable { onOpenRoute(route) }) {
                        Text(stringResource(label), Modifier.padding(12.dp))
                    }
                }
                if (vm.group == SettingGroup.WEEK_PLAN) item { ProgramStartCard(programStart) { vm.setProgramStart(it) } }
            }
            item {
                OutlinedButton(onClick = { confirmReset = true }, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(stringResource(R.string.action_reset_group))
                }
            }
        }
    }

    var askCustom by rememberSaveable { mutableStateOf(false) }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.dialog_reset_group_title)) },
            text = { Text(stringResource(R.string.dialog_reset_group_text, groupLabel(vm.group))) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    // /PF7002/ eigene Zusatzzeilen nur nach Rückfrage deaktivieren
                    if (vm.group in de.martin.trainingsplan.domain.usecase.ResetSettingsGroupUseCase.TABLE_GROUPS) askCustom = true else vm.resetGroup(false)
                }) { Text(stringResource(R.string.action_reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (askCustom) {
        AlertDialog(
            onDismissRequest = { askCustom = false },
            title = { Text(stringResource(R.string.reset_custom_title)) },
            text = { Text(stringResource(if (vm.group == SettingGroup.REMINDERS) R.string.reset_custom_text_delete else R.string.reset_custom_text)) },
            confirmButton = { TextButton(onClick = { askCustom = false; vm.resetGroup(true) }) { Text(stringResource(R.string.reset_custom_yes)) } },
            dismissButton = { TextButton(onClick = { askCustom = false; vm.resetGroup(false) }) { Text(stringResource(R.string.reset_custom_no)) } },
        )
    }
}

@Composable
private fun unitText(unit: String, v: Int): String = when (unit) {
    "min" -> stringResource(R.string.unit_min, v)
    "s" -> stringResource(R.string.unit_s, v)
    "%" -> stringResource(R.string.unit_pct, v)
    "cm" -> stringResource(R.string.unit_cm, v)
    "d" -> stringResource(R.string.unit_d, v)
    else -> stringResource(R.string.unit_none, v)
}

@Composable
private fun Stepper(text: String, canDec: Boolean, canInc: Boolean, onDec: () -> Unit, onInc: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onDec, enabled = canDec) { Text(stringResource(R.string.symbol_minus)) }
        Text(text, style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = onInc, enabled = canInc) { Text(stringResource(R.string.symbol_plus)) }
    }
}

/**
 * M7 /PF7950/ /LE950/ Tonauswahl über den System-Tonwähler (`RingtoneManager.ACTION_RINGTONE_PICKER`, keine
 * Berechtigung nötig); „Standard" setzt `signal.soundUri` auf null (Standard-Signalton).
 */
@Composable
private fun SoundPicker(current: String?, onChange: (String?) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val uri = result.data?.let {
                androidx.core.content.IntentCompat.getParcelableExtra(it, android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, android.net.Uri::class.java)
            }
            onChange(uri?.toString())
        }
    }
    val title = remember(current) {
        current?.let { runCatching { android.media.RingtoneManager.getRingtone(context, android.net.Uri.parse(it))?.getTitle(context) }.getOrNull() }
    }
    Text(title ?: stringResource(R.string.sound_default), style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val intent = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION or android.media.RingtoneManager.TYPE_ALARM)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.sound_pick_title))
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current?.let(android.net.Uri::parse))
            runCatching { launcher.launch(intent) }
        }) { Text(stringResource(R.string.sound_pick)) }
        if (current != null) TextButton(onClick = { onChange(null) }) { Text(stringResource(R.string.sound_default_action)) }
    }
}

/** Generischer Editor je Einstellungstyp (/PF7001/: Eingaben nur im zulässigen Wertebereich). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingEditor(key: SettingKey<*>, s: Settings, onChange: (Any?) -> Unit) {
    when (key) {
        is BoolKey -> Switch(checked = s[key], onCheckedChange = { onChange(it) })
        is IntKey -> {
            val v = s[key]
            Stepper(unitText(key.unit, v), v - key.step >= key.range.first, v + key.step <= key.range.last, { onChange(v - key.step) }, { onChange(v + key.step) })
        }
        is NullableIntKey -> {
            val v = s[key]
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = v != null, onCheckedChange = { on -> onChange(if (on) (key.default ?: key.range.first) else null) })
                if (v != null) {
                    Stepper(unitText(key.unit, v), v - key.step >= key.range.first, v + key.step <= key.range.last, { onChange(v - key.step) }, { onChange(v + key.step) })
                } else {
                    Text(stringResource(R.string.settings_value_off))
                }
            }
        }
        is TimeKey -> {
            val v = s[key]
            Stepper(Formats.minutes(v), v - 15 >= 0, v + 15 <= 1439, { onChange(v - 15) }, { onChange(v + 15) })
        }
        is EnumKey<*> -> {
            val current = s[key]
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                key.options.forEach { opt ->
                    FilterChip(selected = opt == current, onClick = { onChange(opt) }, label = { Text(optionLabel(opt)) })
                }
            }
        }
        is EnumSetKey<*> -> {
            val current: Set<Any?> = s[key].toSet()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                key.options.forEach { opt ->
                    val selected = opt in current
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(if (selected) current - opt else current + opt) },
                        label = { Text(optionLabel(opt)) },
                    )
                }
            }
        }
        is StringKey -> if (key == SettingsCatalog.signalSoundUri) {
            SoundPicker(s[key]) { onChange(it) }
        } else {
            Text(s[key] ?: stringResource(R.string.settings_value_default), style = MaterialTheme.typography.bodyMedium)
        }
        is ReentryTiersKey -> {
            val tiers = s[key]
            tiers.forEachIndexed { i, t ->
                val text = when {
                    t.maxDays != null -> stringResource(R.string.reentry_tier_upto, t.maxDays!!, t.pct)
                    else -> stringResource(R.string.reentry_tier_above, tiers.getOrNull(i - 1)?.maxDays ?: 0, t.pct)
                } + if (t.maxTest) stringResource(R.string.reentry_tier_maxtest) else ""
                Text(text, style = MaterialTheme.typography.bodyMedium)
                // M7 /PF7995/ Staffelung bearbeiten (Validierung im Schlüssel: aufsteigend, 25–100 %, letzte Stufe offen)
                fun replace(n: de.martin.trainingsplan.domain.settings.ReentryTier) = onChange(tiers.toMutableList().also { it[i] = n })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    t.maxDays?.let { d ->
                        val min = (tiers.getOrNull(i - 1)?.maxDays ?: 0) + 1
                        val max = tiers.getOrNull(i + 1)?.maxDays?.minus(1) ?: 365
                        Stepper(stringResource(R.string.reentry_days, d), d > min, d < max, { replace(t.copy(maxDays = d - 1)) }, { replace(t.copy(maxDays = d + 1)) })
                    }
                    Stepper(stringResource(R.string.unit_pct, t.pct), t.pct > 25, t.pct < 100, { replace(t.copy(pct = t.pct - 5)) }, { replace(t.copy(pct = t.pct + 5)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.reentry_maxtest_toggle), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = t.maxTest, onCheckedChange = { replace(t.copy(maxTest = it)) })
                }
            }
        }
        is InstantKey -> Unit
    }
}

/** /LE090/ Programm-Startdatum: ab hier zählen die Programmwochen (Deload, Wechsel im Wochenplan). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ProgramStartCard(start: java.time.LocalDate?, onSelect: (java.time.LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { open = start != null }) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.settings_program_start), style = MaterialTheme.typography.bodyLarge)
            if (start != null) Text(de.martin.trainingsplan.ui.components.Formats.date(start), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (open && start != null) {
        // Der Kalender rechnet in UTC-Tagen.
        val state = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = start.toEpochDay() * DAY_MS)
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onSelect(java.time.LocalDate.ofEpochDay(it.floorDiv(DAY_MS))) }
                    open = false
                }) { Text(stringResource(R.string.composition_save)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { androidx.compose.material3.DatePicker(state = state) }
    }
}

private const val DAY_MS = 86_400_000L
