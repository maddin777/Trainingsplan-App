package de.martin.trainingsplan.feature.gtg

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.gtg.MinGapPolicy
import de.martin.trainingsplan.domain.usecase.GtgExerciseState
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.HelpButton
import de.martin.trainingsplan.ui.components.HelpTopic
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * /PF6230/ Screen **Verteilte Sätze**: je aktiver Übung große Abhak-Fläche (≥ 1/3 Höhe), Übung, Stufe,
 * Satzgröße (Kennzeichen „manuell"), „5 / 8 Sätze", letzter Satz, Countdown Mindestabstand, Satzliste mit
 * Rückgängig, Fußzeile Faustregel (/LF310/), „Heute auslassen" je Übung. M7: Technik-Check (/PF5360/) nach dem
 * Abhaken bzw. manuell; `techCheckFor` öffnet ihn direkt (Benachrichtigung „Auffällig").
 */
@Composable
fun GtgScreen(onBack: () -> Unit, onMaxTest: (String?) -> Unit, techCheckFor: String? = null, vm: GtgViewModel = hiltViewModel()) {
    LaunchedEffect(techCheckFor) { techCheckFor?.let { vm.techCheck.open(it) } }
    val state by vm.state.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.action_undo)
    val saveFailed = stringResource(R.string.error_save_failed)
    var repsFor by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is GtgEvent.Logged -> scope.launch {
                    val ex = (vm.state.value as? GtgUiState.Content)?.overview?.exercises?.firstOrNull { it.exercise.id == e.result.set.exerciseId }
                    if (snackbar.showUndo(loggedMessage(context, e.result, ex), undoLabel)) vm.delete(e.result.set.id)
                }
                GtgEvent.SaveFailed -> scope.launch { snackbar.showSnackbar(saveFailed) }
            }
        }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.title_gtg), onBack) { HelpButton(HelpTopic.GTG) } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val s = state) {
            GtgUiState.Loading -> LoadingBox()
            is GtgUiState.Content -> {
                val exercises = s.overview.exercises
                val minCardHeight = (LocalConfiguration.current.screenHeightDp / 3).dp
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (exercises.isEmpty()) {
                        item { Text(stringResource(R.string.gtg_none_today), style = MaterialTheme.typography.bodyLarge) }
                    }
                    items(exercises, key = { it.exercise.id }) { ex ->
                        val log: () -> Unit = { if (s.askReps) repsFor = ex.exercise.id else vm.log(ex.exercise.id) }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            GtgExerciseRow(
                                ex = ex,
                                compact = false,
                                onLog = log,
                                onOpen = {},
                                onLongPress = { repsFor = ex.exercise.id },
                                modifier = Modifier.heightIn(min = minCardHeight),
                                extra = { GapInfo(ex, now, s.zone) },
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { vm.setSkipped(ex.exercise.id, !ex.isSkipped) }) {
                                    Text(stringResource(if (ex.isSkipped) R.string.action_unskip else R.string.action_skip_today))
                                }
                                if (!ex.setSize.hasMaxTest) {
                                    TextButton(onClick = { onMaxTest(ex.exercise.id) }) { Text(stringResource(R.string.action_start_max_test)) }
                                }
                                TextButton(onClick = { vm.techCheck.open(ex.exercise.id) }) { Text(stringResource(R.string.tc_manual)) }
                            }
                        }
                    }
                    // Satzliste des Tages mit Rückgängig
                    val allSets = exercises.flatMap { e -> e.sets.map { e to it } }.sortedByDescending { it.second.performedAt }
                    if (allSets.isNotEmpty()) {
                        item { Text(stringResource(R.string.gtg_sets_today), style = MaterialTheme.typography.titleMedium) }
                        items(allSets, key = { it.second.id }) { (ex, set) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(
                                            R.string.gtg_set_row,
                                            Formats.time(set.performedAt, s.zone),
                                            builtinText(ex.exercise.name),
                                            set.actualReps,
                                        ),
                                    )
                                    if (set.belowMinGap) Text(stringResource(R.string.gtg_set_early), style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { vm.delete(set.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete_set))
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                    item {
                        Text(
                            stringResource(R.string.gtg_rule_of_thumb),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                TechCheckHost(vm.techCheck) { id ->
                    de.martin.trainingsplan.ui.components.TextResolver.resolve(context, exercises.firstOrNull { it.exercise.id == id }?.exercise?.name)
                }
                repsFor?.let { id ->
                    val ex = exercises.firstOrNull { it.exercise.id == id }
                    RepsDialog(
                        initial = ex?.setSize?.value ?: 1,
                        onConfirm = { vm.log(id, it); repsFor = null },
                        onDismiss = { repsFor = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun GapInfo(ex: GtgExerciseState, now: Instant, zone: ZoneId) {
    val last = ex.lastSetAt
    if (last != null) {
        Text(stringResource(R.string.gtg_last_set, Formats.time(last, zone)), style = MaterialTheme.typography.bodyMedium)
    }
    val remaining = MinGapPolicy.remaining(last, now, ex.minGapMin)
    Text(
        if (remaining.isZero) stringResource(R.string.gtg_ready)
        else stringResource(R.string.gtg_gap_countdown, Formats.countdown(remaining.seconds)),
        style = MaterialTheme.typography.bodyMedium,
    )
}
