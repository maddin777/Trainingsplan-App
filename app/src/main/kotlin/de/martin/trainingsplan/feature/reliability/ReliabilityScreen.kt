package de.martin.trainingsplan.feature.reliability

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.diag.ErrorLog
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ReminderDelayStats
import de.martin.trainingsplan.platform.Reliability
import de.martin.trainingsplan.platform.ReliabilityChecker
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.util.Locale
import javax.inject.Inject

/** /PF2420/ /PF2430/ Zustand **Zuverlässigkeit**. */
@HiltViewModel
class ReliabilityViewModel @Inject constructor(
    private val checker: ReliabilityChecker,
    private val alarms: AlarmCoordinator,
    logRepo: ReminderLogRepository,
    private val clock: AppClock,
    private val errorLog: ErrorLog,
    private val app: android.app.Application,
) : ViewModel() {
    val status = MutableStateFlow(checker.check())
    val nextAlarm = MutableStateFlow<String?>(null)

    /** /PF3070/ Fehlerprotokoll: Anzahl Einträge, Größe, Inhalt (nur bei geöffneter Anzeige geladen). */
    data class ErrorLogState(val entries: Int = 0, val sizeBytes: Long = 0, val text: String? = null)
    val errors = MutableStateFlow(ErrorLogState())

    fun refreshErrors(withText: Boolean = errors.value.text != null) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val text = errorLog.read()
            errors.value = ErrorLogState(errorLog.entryCount(), errorLog.sizeBytes(), if (withText) text else null)
        }
    }

    fun hideErrors() { errors.value = errors.value.copy(text = null) }

    fun clearErrors() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            errorLog.clear()
            errors.value = ErrorLogState()
        }
    }

    /** Export per SAF (keine Speicher-Berechtigung). */
    fun exportErrors(uri: android.net.Uri?, onDone: (Boolean) -> Unit) {
        if (uri == null) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val ok = runCatching {
                app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(errorLog.read().toByteArray(Charsets.UTF_8)) } != null
            }.getOrDefault(false)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onDone(ok) }
        }
    }

    fun exportFileName(): String = "trainingsplan-fehlerprotokoll-${clock.today()}.txt"

    val delays: StateFlow<ReminderDelayStats> = logRepo.observeSince(clock.now().minus(Duration.ofDays(7)))
        .map { ReminderDelayStats.of(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReminderDelayStats(0, 0, 0, 0))

    fun refresh() {
        status.value = checker.check()
        viewModelScope.launch {
            val plan = runCatching { alarms.rescheduleAll("reliability") }.getOrNull()
            nextAlarm.value = plan?.plan?.next?.at?.let { Formats.time(it, clock.zone()) }
        }
    }

    fun checker() = checker
}

/** Hersteller-spezifischer Hilfetext (offline, /PF2420/). */
fun manufacturerHelp(manufacturer: String): Int = when (manufacturer.lowercase(Locale.ROOT)) {
    "samsung" -> R.string.rel_help_samsung
    "xiaomi", "redmi", "poco" -> R.string.rel_help_xiaomi
    "huawei", "honor" -> R.string.rel_help_huawei
    "oppo", "oneplus", "realme" -> R.string.rel_help_oppo
    else -> R.string.rel_help_generic
}

/**
 * /PF2420/ Screen **Zuverlässigkeit**: Ampelstatus (Benachrichtigungen, exakte Alarme, Akku-Ausnahme, Kanal),
 * Hersteller-Hilfetext, Verspätung der letzten 7 Tage (/PF2430/). Erfüllt /LQ010/, /LQ100/.
 */
@Composable
fun ReliabilityScreen(onBack: () -> Unit, vm: ReliabilityViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val s by vm.status.collectAsStateWithLifecycle()
    val delays by vm.delays.collectAsStateWithLifecycle()
    val next by vm.nextAlarm.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }
    LaunchedEffect(Unit) { vm.refresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_reliability), onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text(stringResource(R.string.rel_intro), style = MaterialTheme.typography.bodyMedium) }
            item {
                StatusRow(stringResource(R.string.rel_notifications), s.notificationsEnabled) {
                    if (s.needsNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        TextButton(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.rel_request_permission)) }
                    }
                    TextButton(onClick = { runCatching { context.startActivity(vm.checker().notificationSettingsIntent()) } }) {
                        Text(stringResource(R.string.rel_open_settings))
                    }
                }
            }
            item {
                StatusRow(stringResource(R.string.rel_exact), s.exactAlarmsAllowed) {
                    TextButton(onClick = { runCatching { context.startActivity(vm.checker().exactAlarmIntent()) } }) { Text(stringResource(R.string.rel_open_settings)) }
                }
            }
            item {
                StatusRow(stringResource(R.string.rel_battery), s.batteryOptimizationIgnored) {
                    Text(stringResource(R.string.rel_battery_hint), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { runCatching { context.startActivity(vm.checker().batteryIntent()) } }) { Text(stringResource(R.string.rel_request_permission)) }
                }
            }
            item {
                StatusRow(stringResource(R.string.rel_channel), s.setsChannelEnabled) {
                    TextButton(onClick = { runCatching { context.startActivity(vm.checker().notificationSettingsIntent()) } }) { Text(stringResource(R.string.rel_open_settings)) }
                }
            }
            item {
                SectionCard(stringResource(R.string.rel_manufacturer, s.manufacturer)) {
                    Text(stringResource(manufacturerHelp(s.manufacturer)), style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                SectionCard(stringResource(R.string.rel_delays_title)) {
                    if (delays.count == 0) {
                        Text(stringResource(R.string.rel_delays_none))
                    } else {
                        Text(stringResource(R.string.rel_delays, delays.count, delays.medianSec.toInt(), delays.maxSec.toInt(), delays.over5Min))
                    }
                    next?.let { Text(stringResource(R.string.rel_next, it)) }
                }
            }
            item { ErrorLogCard(vm) }
        }
    }
}

/** /PF3070/ Fehlerprotokoll anzeigen, exportieren (SAF), leeren. */
@Composable
private fun ErrorLogCard(vm: ReliabilityViewModel) {
    val e by vm.errors.collectAsStateWithLifecycle()
    var confirmClear by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var exportResult by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Boolean?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        vm.exportErrors(uri) { exportResult = it }
    }
    LaunchedEffect(Unit) { vm.refreshErrors() }
    SectionCard(stringResource(R.string.rel_errors_title)) {
        Text(
            if (e.entries == 0) stringResource(R.string.rel_errors_none)
            else stringResource(R.string.rel_errors_count, e.entries, ((e.sizeBytes + 1023) / 1024).toInt()),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(stringResource(R.string.rel_errors_hint), style = MaterialTheme.typography.bodySmall)
        exportResult?.let {
            Text(stringResource(if (it) R.string.rel_errors_exported else R.string.rel_errors_export_failed), style = MaterialTheme.typography.bodySmall)
        }
        if (e.entries > 0) {
            Row {
                if (e.text == null) TextButton(onClick = { vm.refreshErrors(withText = true) }) { Text(stringResource(R.string.rel_errors_show)) }
                else TextButton(onClick = { vm.hideErrors() }) { Text(stringResource(R.string.rel_errors_hide)) }
                TextButton(onClick = { export.launch(vm.exportFileName()) }) { Text(stringResource(R.string.rel_errors_export)) }
                TextButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.rel_errors_clear)) }
            }
        }
        e.text?.let {
            // Nur das Ende anzeigen (jüngste Einträge); vollständig über „Exportieren".
            Text(
                it.takeLast(6_000),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            )
        }
    }
    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.rel_errors_clear_title)) },
            text = { Text(stringResource(R.string.rel_errors_clear_text)) },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearErrors() }) { Text(stringResource(R.string.rel_errors_clear)) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean, actions: @Composable () -> Unit) {
    SectionCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (ok) R.string.rel_ok else R.string.rel_problem),
                color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828),
                fontWeight = FontWeight.Bold,
            )
        }
        if (!ok) Column(Modifier.fillMaxWidth()) { actions() }
    }
}

/** Kurzzustand für Heute (Banner /PF2330/). */
fun Reliability.notificationsBlocked() = !notificationsEnabled || !setsChannelEnabled
