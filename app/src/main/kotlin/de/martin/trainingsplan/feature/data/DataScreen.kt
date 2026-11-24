package de.martin.trainingsplan.feature.data

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.ExportFormat
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.transfer.ImportException
import de.martin.trainingsplan.domain.transfer.ImportKind
import de.martin.trainingsplan.domain.transfer.ImportPreview
import de.martin.trainingsplan.domain.usecase.DataTransferUseCase
import de.martin.trainingsplan.domain.usecase.ExportFile
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.SectionCard
import de.martin.trainingsplan.ui.components.optionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject

/** Ausstehender Import nach Vorschau (/PF4520/ Schritt 5: Bestätigung). */
data class PendingImport(val content: String, val preview: ImportPreview)

/**
 * /PF6360/ Daten: Export JSON/CSV über SAF (`CreateDocument`, keine Speicher-Berechtigung), Import (`OpenDocument`,
 * Zusammenfassung, Bestätigung, Ergebnisbericht), Backup = vollständiger JSON-Export, „Alle Daten löschen" mit
 * doppelter Bestätigung (Dialog + Eingabe „LÖSCHEN"). Erfüllt /LF482/, /LF484/, /LF486/, /LF488/, /LF490/, /LE930/.
 */
@HiltViewModel
class DataViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    private val transfer: DataTransferUseCase,
    settingsRepo: SettingsRepository,
    private val clock: AppClock,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsRepo.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings.DEFAULTS)
    val pending = MutableStateFlow<PendingImport?>(null)
    private var pendingExport: ExportFile? = null
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun fileName(format: ExportFormat) = transfer.fileName(format)

    /** M7: Umfang dieses Exports (Vorauswahl /LE915/) und Zeitraum für RANGE (Datumsauswahl). */
    val scope = MutableStateFlow<de.martin.trainingsplan.domain.settings.ExportScope?>(null)
    val rangeFrom = MutableStateFlow(clock.today().minusDays(29))
    val rangeTo = MutableStateFlow(clock.today())
    fun today(): java.time.LocalDate = clock.today()

    fun effectiveScope() = scope.value ?: settings.value[SettingsCatalog.exportScope]

    fun setRange(from: java.time.LocalDate, to: java.time.LocalDate) {
        val t = minOf(to, clock.today())
        rangeTo.value = t
        rangeFrom.value = minOf(from, t)
    }

    /** Schritt 1: Inhalt erzeugen, danach öffnet die UI den Dateidialog. */
    suspend fun prepareExport(format: ExportFormat): ExportFile? = runCatching {
        val sc = if (format == ExportFormat.JSON) effectiveScope() else de.martin.trainingsplan.domain.settings.ExportScope.FULL
        val range = sc == de.martin.trainingsplan.domain.settings.ExportScope.RANGE
        transfer.export(format, sc, if (range) rangeFrom.value else null, if (range) rangeTo.value else null)
    }.getOrNull().also { pendingExport = it }

    fun writeExport(uri: Uri?) = viewModelScope.launch {
        val file = pendingExport ?: return@launch
        pendingExport = null
        if (uri == null) return@launch
        val ok = runCatching {
            withContext(Dispatchers.IO) {
                app.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    if (file.mimeType == "text/csv") out.write(file.content.toByteArray(Charsets.UTF_8))
                    else out.write(file.content.toByteArray(Charsets.UTF_8))
                } ?: error("kein Stream")
            }
        }.isSuccess
        if (ok && file.mimeType == "application/json") transfer.markExported()
        _messages.send(app.getString(if (ok) R.string.data_exported else R.string.data_export_failed))
    }

    fun readImport(uri: Uri?) = viewModelScope.launch {
        if (uri == null) return@launch
        try {
            val content = withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("kein Stream")
            }
            pending.value = PendingImport(content, transfer.preview(content))
        } catch (e: ImportException) {
            _messages.send(errorText(e))
        } catch (e: Exception) {
            _messages.send(app.getString(R.string.data_import_error_other))
        }
    }

    fun confirmImport() = viewModelScope.launch {
        val p = pending.value ?: return@launch
        pending.value = null
        try {
            val r = transfer.import(p.content)
            _messages.send(app.getString(R.string.data_import_report, r.insertedTotal, r.skippedTotal, r.rejectedTotal))
        } catch (e: ImportException) {
            _messages.send(errorText(e))
        } catch (e: Exception) {
            _messages.send(app.getString(R.string.data_import_error_other))
        }
    }

    fun deleteAll() = viewModelScope.launch {
        runCatching { transfer.deleteAll() }
        _messages.send(app.getString(R.string.data_deleted))
    }

    private fun errorText(e: ImportException): String = when (e.code) {
        ImportException.Code.NOT_AN_EXPORT -> app.getString(R.string.data_import_error_format)
        ImportException.Code.NEWER_VERSION -> app.getString(R.string.data_import_error_version)
        ImportException.Code.TOO_LARGE -> app.getString(R.string.data_import_error_size)
        ImportException.Code.INVALID_ROW, ImportException.Code.CONSTRAINT -> app.getString(R.string.data_import_error_row, e.detail)
        ImportException.Code.TIMER_RUNNING -> app.getString(R.string.data_import_error_timer)
    }

    fun lastExport(): Instant? = settings.value[SettingsCatalog.backupLastExportAt]?.let(Instant::ofEpochMilli)
    fun zone() = clock.zone()
}

@Composable
fun DataScreen(onBack: () -> Unit, vm: DataViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var ask1 by remember { mutableStateOf(false) }
    var ask2 by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { vm.writeExport(it) }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { vm.writeExport(it) }
    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.readImport(it) }

    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.title_data), onBack) {
            de.martin.trainingsplan.ui.components.HelpButton(de.martin.trainingsplan.ui.components.HelpTopic.DATA)
        }
    }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.data_backup_hint), style = MaterialTheme.typography.bodyMedium)
            val last = settings[SettingsCatalog.backupLastExportAt]
            Text(
                if (last != null) stringResource(R.string.data_last_export, Formats.date(Instant.ofEpochMilli(last).atZone(vm.zone()).toLocalDate()))
                else stringResource(R.string.data_last_export_never),
                style = MaterialTheme.typography.bodySmall,
            )
            SectionCard(stringResource(R.string.data_export)) {
                // M7: Umfang wählen (Vorauswahl /LE915/), bei „Zeitraum" mit Datumsauswahl
                val chosen by vm.scope.collectAsStateWithLifecycle()
                val sc = chosen ?: settings[SettingsCatalog.exportScope]
                Text(stringResource(R.string.data_export_scope, optionLabel(sc)), style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    de.martin.trainingsplan.domain.settings.ExportScope.entries.forEach { e ->
                        androidx.compose.material3.FilterChip(selected = sc == e, onClick = { vm.scope.value = e }, label = { Text(optionLabel(e)) })
                    }
                }
                if (sc == de.martin.trainingsplan.domain.settings.ExportScope.RANGE) {
                    val from by vm.rangeFrom.collectAsStateWithLifecycle()
                    val to by vm.rangeTo.collectAsStateWithLifecycle()
                    de.martin.trainingsplan.ui.components.ValueStepper(
                        stringResource(R.string.data_range_from), Formats.date(from), canDec = true, canInc = from < to,
                        onDec = { vm.setRange(from.minusDays(1), to) }, onInc = { vm.setRange(from.plusDays(1), to) },
                    )
                    de.martin.trainingsplan.ui.components.ValueStepper(
                        stringResource(R.string.data_range_to), Formats.date(to), canDec = to > from, canInc = to < vm.today(),
                        onDec = { vm.setRange(from, to.minusDays(1)) }, onInc = { vm.setRange(from, to.plusDays(1)) },
                    )
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7L to R.string.data_range_7, 30L to R.string.data_range_30, 90L to R.string.data_range_90, 365L to R.string.data_range_365)
                            .forEach { (days, label) ->
                                androidx.compose.material3.AssistChip(onClick = { vm.setRange(vm.today().minusDays(days - 1), vm.today()) }, label = { Text(stringResource(label)) })
                            }
                    }
                }
                val json = @Composable {
                    BigActionButton(stringResource(R.string.data_export_json), onClick = {
                        scope.launch { if (vm.prepareExport(ExportFormat.JSON) != null) exportJson.launch(vm.fileName(ExportFormat.JSON)) }
                    })
                }
                val csv = @Composable {
                    OutlinedButton(onClick = {
                        scope.launch { if (vm.prepareExport(ExportFormat.CSV) != null) exportCsv.launch(vm.fileName(ExportFormat.CSV)) }
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.data_export_csv)) }
                }
                // /LE910/ Vorauswahl: bevorzugtes Format zuerst
                if (settings[SettingsCatalog.exportDefaultFormat] == ExportFormat.CSV) { csv(); json() } else { json(); csv() }
            }
            SectionCard(stringResource(R.string.data_import)) {
                OutlinedButton(onClick = { importDoc.launch(arrayOf("application/json", "text/*", "text/csv", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.data_import_pick))
                }
            }
            SectionCard(stringResource(R.string.data_delete_all)) {
                TextButton(onClick = { ask1 = true }) { Text(stringResource(R.string.data_delete_all)) }
            }
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.pending.value = null },
            title = { Text(stringResource(R.string.data_import_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(if (p.preview.kind == ImportKind.JSON_FULL) R.string.data_import_full else R.string.data_import_merge))
                    Text(stringResource(R.string.data_import_counts, p.preview.counts.entries.joinToString(", ") { "${it.key}: ${it.value}" }), style = MaterialTheme.typography.bodySmall)
                    if (p.preview.from != null && p.preview.to != null) {
                        Text(stringResource(R.string.data_import_range, Formats.date(p.preview.from!!), Formats.date(p.preview.to!!)), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::confirmImport) { Text(stringResource(R.string.data_import_confirm)) } },
            dismissButton = { TextButton(onClick = { vm.pending.value = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (ask1) {
        AlertDialog(
            onDismissRequest = { ask1 = false },
            title = { Text(stringResource(R.string.data_delete_all)) },
            text = { Text(stringResource(R.string.data_delete_q1)) },
            confirmButton = { TextButton(onClick = { ask1 = false; ask2 = true }) { Text(stringResource(R.string.action_continue_q)) } },
            dismissButton = { TextButton(onClick = { ask1 = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (ask2) {
        var word by remember { mutableStateOf("") }
        val required = stringResource(R.string.data_delete_word)
        AlertDialog(
            onDismissRequest = { ask2 = false },
            title = { Text(stringResource(R.string.data_delete_all)) },
            text = {
                Column {
                    Text(stringResource(R.string.data_delete_q2))
                    OutlinedTextField(value = word, onValueChange = { word = it }, label = { Text(stringResource(R.string.data_delete_field)) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { ask2 = false; vm.deleteAll() }, enabled = word.trim() == required) { Text(stringResource(R.string.data_delete_all)) }
            },
            dismissButton = { TextButton(onClick = { ask2 = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
