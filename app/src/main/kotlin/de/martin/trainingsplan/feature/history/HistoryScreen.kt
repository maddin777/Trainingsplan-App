package de.martin.trainingsplan.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.HistoryDay
import de.martin.trainingsplan.domain.usecase.ObserveHistoryUseCase
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.DayTypeChip
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.components.TextResolver
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.weekdayLabel
import de.martin.trainingsplan.ui.nav.ChartsRoute
import de.martin.trainingsplan.ui.nav.DayDetailRoute
import de.martin.trainingsplan.ui.nav.ReviewRoute
import de.martin.trainingsplan.ui.theme.LocalDayTypeColors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import javax.inject.Inject

data class HistoryUi(val calendar: Boolean, val month: YearMonth, val days: List<HistoryDay>, val listDays: Long, val today: LocalDate)

/**
 * /PF6300/ Verlauf: Umschalter Kalender (Monatsraster, Zellfarbe = Tagestyp, Zahl = Erledigungsgrad, Punkt =
 * Fremdeinheit) / Liste (seitenweise je 60 Tage). Tipp → Tagesdetail; Diagramme; Statistik Fremdeinheiten.
 * Erfüllt /LB100/, /LF470/, /LF534/.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val clock: AppClock,
    private val observeHistory: ObserveHistoryUseCase,
) : ViewModel() {
    private val calendar = MutableStateFlow(true)
    private val month = MutableStateFlow(YearMonth.from(clock.today()))
    private val listDays = MutableStateFlow(PAGE)

    val state: StateFlow<HistoryUi?> = combine(calendar, month, listDays) { c, m, l -> Triple(c, m, l) }.flatMapLatest { (c, m, l) ->
        val today = clock.today()
        val (from, to) = if (c) m.atDay(1) to m.atEndOfMonth() else today.minusDays(l - 1) to today
        observeHistory(from, to).map { HistoryUi(c, m, it, l, today) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggle(calendarMode: Boolean) { calendar.value = calendarMode }
    fun shiftMonth(n: Long) = month.update { it.plusMonths(n) }
    fun more() = listDays.update { it + PAGE }

    companion object {
        /** /PF4050/ seitenweise 60 Tage. */
        const val PAGE = 60L
    }
}

@Composable
fun HistoryScreen(onOpenRoute: (Any) -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.nav_history)) }) { padding ->
        val s = ui ?: return@Scaffold LoadingBox()
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = s.calendar, onClick = { vm.toggle(true) }, label = { Text(stringResource(R.string.history_calendar)) })
                    FilterChip(selected = !s.calendar, onClick = { vm.toggle(false) }, label = { Text(stringResource(R.string.history_list)) })
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onOpenRoute(ChartsRoute) }) { Text(stringResource(R.string.history_charts)) }
                    OutlinedButton(onClick = { onOpenRoute(ReviewRoute()) }) { Text(stringResource(R.string.title_week_review)) }
                }
            }
            if (s.calendar) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.action_prev_week)) }
                        Text(
                            MONTH.format(s.month), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                        )
                        IconButton(onClick = { vm.shiftMonth(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.action_next_week)) }
                    }
                }
                item { MonthGrid(s, onOpen = { onOpenRoute(DayDetailRoute(it.toString())) }) }
                item { Text(stringResource(R.string.history_legend), style = MaterialTheme.typography.bodySmall) }
            } else {
                val days = s.days.filter { !it.date.isAfter(s.today) }.sortedByDescending { it.date }
                items(days, key = { it.date.toString() }) { d -> DayListRow(d) { onOpenRoute(DayDetailRoute(d.date.toString())) } }
                item { TextButton(onClick = vm::more) { Text(stringResource(R.string.history_more)) } }
            }
        }
    }
}

private val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", TextResolver.GERMAN)

@Composable
private fun MonthGrid(s: HistoryUi, onOpen: (LocalDate) -> Unit) {
    val first = s.month.atDay(1)
    val lead = first.dayOfWeek.value - 1 // Montag zuerst
    val cells: List<LocalDate?> = List(lead) { null } + (1..s.month.lengthOfMonth()).map { s.month.atDay(it) }
    val byDate = s.days.associateBy { it.date }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            DayOfWeek.entries.forEach { d ->
                Text(d.getDisplayName(TextStyle.SHORT, TextResolver.GERMAN), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
            }
        }
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val date = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f)) {
                        if (date != null) DayCell(date, byDate[date], date == s.today, onOpen)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, d: HistoryDay?, isToday: Boolean, onOpen: (LocalDate) -> Unit) {
    val colors = LocalDayTypeColors.current
    val type = d?.effective
    val bg = type?.let { colors.container(it) } ?: MaterialTheme.colorScheme.surfaceVariant
    val fg = type?.let { colors.content(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    val label = listOfNotNull(
        Formats.date(date),
        type?.let { dayTypeLabel(it) } ?: stringResource(R.string.today_paused_label).takeIf { d?.paused == true },
        d?.completion?.let { stringResource(R.string.history_completion, (it * 100).toInt()) },
        d?.activities?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.history_activities, it.size) },
    ).joinToString(", ")
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(bg).clickable { onOpen(date) }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), color = fg, style = if (isToday) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall)
            d?.completion?.let { Text("${(it * 100).toInt()}", color = fg, style = MaterialTheme.typography.labelSmall) }
        }
        if (d?.activities?.isNotEmpty() == true) {
            Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(6.dp).clip(CircleShape).background(fg))
        }
    }
}

@Composable
private fun DayListRow(d: HistoryDay, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.history_day_row, weekdayLabel(d.date.dayOfWeek), Formats.date(d.date)), style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(
                        d.completion?.let { stringResource(R.string.history_completion, (it * 100).toInt()) },
                        d.activities.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.history_activities, it.size) },
                        d.note?.take(60),
                    ).joinToString(" · ").ifEmpty { stringResource(R.string.history_no_value) },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            DayTypeChip(d.effective)
        }
    }
}
