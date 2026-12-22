package de.martin.trainingsplan.ui.nav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.feature.bss.BssScreen
import de.martin.trainingsplan.feature.density.DensityScreen
import de.martin.trainingsplan.feature.exercises.ExerciseDetailScreen
import de.martin.trainingsplan.feature.exercises.ExercisesScreen
import de.martin.trainingsplan.feature.gtg.GtgScreen
import de.martin.trainingsplan.feature.history.HistoryScreen
import de.martin.trainingsplan.feature.ladder.LadderScreen
import de.martin.trainingsplan.feature.maxtest.MaxTestScreen
import de.martin.trainingsplan.feature.onboarding.OnboardingScreen
import de.martin.trainingsplan.feature.placeholder.PlaceholderScreen
import de.martin.trainingsplan.feature.reliability.ReliabilityScreen
import de.martin.trainingsplan.feature.session.rememberElapsed
import de.martin.trainingsplan.feature.settings.SettingsGroupScreen
import de.martin.trainingsplan.feature.settings.SettingsScreen
import de.martin.trainingsplan.feature.shock.ShockScreen
import de.martin.trainingsplan.feature.tables.AppointmentsScreen
import de.martin.trainingsplan.feature.tables.ReminderWindowsScreen
import de.martin.trainingsplan.feature.today.TodayScreen
import de.martin.trainingsplan.feature.week.WeekEditScreen
import de.martin.trainingsplan.feature.week.WeekScreen
import de.martin.trainingsplan.platform.notify.AppIntents
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.Formats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.reflect.KClass

private data class TopLevel(val graph: Any, val graphClass: KClass<*>, val labelRes: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val topLevels = listOf(
    TopLevel(TodayGraph, TodayGraph::class, R.string.nav_today, Icons.Filled.Home),
    TopLevel(WeekGraph, WeekGraph::class, R.string.nav_week, Icons.Filled.DateRange),
    TopLevel(HistoryGraph, HistoryGraph::class, R.string.nav_history, Icons.AutoMirrored.Filled.List),
    TopLevel(ExercisesGraph, ExercisesGraph::class, R.string.nav_exercises, Icons.Filled.Star),
    TopLevel(SettingsGraph, SettingsGraph::class, R.string.nav_settings, Icons.Filled.Settings),
)

/** Zugriff auf den laufenden Timer für die Timer-Leiste (/PF6130/). */
@HiltViewModel
class TimerBarViewModel @Inject constructor(val timers: TimerController) : ViewModel()

/** Route des Ablaufs zu einem Timer (Tipp auf Leiste/Benachrichtigung → zurück zum Ablauf). */
fun routeForTimer(kind: TimerKind?, refId: String? = null): Any = when (kind) {
    TimerKind.DENSITY -> DensityRoute
    TimerKind.LADDER_REST -> LadderRoute()
    TimerKind.SHOCK_REST -> ShockRoute()
    TimerKind.STOPWATCH -> StopwatchRoute()
    TimerKind.SET_REST -> if (refId != null) SetBlockRoute(refId) else TodayRoute
    else -> TodayRoute
}

/** Sprungziel „ziel[:referenz]" aus Benachrichtigung/Verknüpfung → Route (M7: Auswertung, Max-Test, Fremdeinheit, Technik-Check). */
fun routeForOpen(open: String, timerKind: TimerKind?, timerRef: String? = null): Any? {
    val target = open.substringBefore(':')
    val ref = open.substringAfter(':', "").ifEmpty { null }
    return when (target) {
        AppIntents.OPEN_GTG -> GtgRoute()
        AppIntents.OPEN_TIMER -> routeForTimer(timerKind, timerRef)
        AppIntents.OPEN_DATA -> DataRoute
        AppIntents.OPEN_REVIEW -> ReviewRoute(weekStart = ref)
        AppIntents.OPEN_MAXTEST -> MaxTestRoute()
        AppIntents.OPEN_ACTIVITY -> ActivityRoute(entryId = ref)
        AppIntents.OPEN_TECHCHECK -> GtgRoute(techCheck = ref)
        AppIntents.OPEN_TODAY -> TodayRoute
        else -> null
    }
}

/**
 * /PF6110/ Hauptnavigation: NavigationBar mit genau fünf Zielen, je Ziel eigener Back-Stack.
 * /PF6120/ Direkteinstieg aus Heute in die Abläufe, schwerer Tag verkettet (Schock → Leitern → BSS).
 * /PF6130/ Timer-Leiste über der NavigationBar.
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    pendingOpen: MutableStateFlow<String?> = MutableStateFlow(null),
    timerVm: TimerBarViewModel = hiltViewModel(),
) {
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    var lastTab by rememberSaveable { mutableIntStateOf(0) }
    val currentTab = topLevels.indexOfFirst { t -> destination?.hierarchy?.any { it.hasRoute(t.graphClass) } == true }
        .takeIf { it >= 0 }?.also { lastTab = it } ?: lastTab
    val timerStates by timerVm.timers.states.collectAsStateWithLifecycle()
    val activeTimer = timerStates.firstOrNull { it.isActive }
    val open by pendingOpen.collectAsStateWithLifecycle()

    // M5/M6: frühere Platzhalter-Ziele führen jetzt auf die echten Screens.
    val openPlaceholder: (PlaceholderKind) -> Unit = { navController.navigate(routeFor(it)) }
    val openRoute: (Any) -> Unit = { navController.navigate(it) }
    val openMaxTest: (String?) -> Unit = { navController.navigate(MaxTestRoute(it)) }
    val back: () -> Unit = { navController.popBackStack() }

    // Sprungziel aus Benachrichtigung / App-Verknüpfung (/PF6420/, /PF2520/)
    LaunchedEffect(open) {
        val o = open
        if (o != null) {
            (timerStates.firstOrNull { it.isActive } ?: timerStates.firstOrNull()).let { routeForOpen(o, it?.kind, it?.refId) }?.let { navController.navigate(it) }
            pendingOpen.value = null
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        de.martin.trainingsplan.ui.components.LocalOpenHelp provides { topic -> navController.navigate(HelpRoute(topic.name)) },
    ) {
    Scaffold(
        bottomBar = {
            Column {
                if (activeTimer != null) TimerBar(activeTimer, timerVm.timers) { navController.navigate(routeForTimer(activeTimer.kind, activeTimer.refId)) }
                NavigationBar {
                    topLevels.forEachIndexed { i, t ->
                        NavigationBarItem(
                            selected = currentTab == i,
                            onClick = {
                                navController.navigate(t.graph) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(stringResource(t.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(navController, startDestination = TodayGraph, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            navigation<TodayGraph>(startDestination = TodayRoute) {
                composable<TodayRoute> {
                    TodayScreen(
                        onOpenGtg = { navController.navigate(GtgRoute()) },
                        onOpenMaxTest = openMaxTest,
                        onOpenPlaceholder = openPlaceholder,
                        onOpenRoute = openRoute,
                    )
                }
            }
            navigation<WeekGraph>(startDestination = WeekRoute) {
                composable<WeekRoute> {
                    WeekScreen(onEdit = { navController.navigate(WeekEditRoute) }, onOpenPlaceholder = openPlaceholder, onOpenRoute = openRoute)
                }
                composable<WeekEditRoute> { WeekEditScreen(onBack = back) }
            }
            navigation<HistoryGraph>(startDestination = HistoryRoute) {
                composable<HistoryRoute> { HistoryScreen(onOpenRoute = openRoute) }
            }
            navigation<ExercisesGraph>(startDestination = ExercisesRoute) {
                composable<ExercisesRoute> {
                    ExercisesScreen(
                        onOpen = { navController.navigate(ExerciseDetailRoute(it)) },
                        onMaxTest = { openMaxTest(null) },
                    )
                }
                composable<ExerciseDetailRoute> { ExerciseDetailScreen(onBack = back, onMaxTest = openMaxTest) }
            }
            navigation<SettingsGraph>(startDestination = SettingsRoute) {
                composable<SettingsRoute> {
                    SettingsScreen(
                        onOpenGroup = { g, key -> navController.navigate(SettingsGroupRoute(g.name, key)) },
                        onOpenPlaceholder = openPlaceholder,
                        onOpenRoute = openRoute,
                    )
                }
                composable<SettingsGroupRoute> { SettingsGroupScreen(onBack = back, onOpenRoute = openRoute) }
            }
            composable<GtgRoute> { entry -> GtgScreen(onBack = back, onMaxTest = openMaxTest, techCheckFor = entry.toRoute<GtgRoute>().techCheck) }
            composable<MaxTestRoute> { MaxTestScreen(onBack = back) }
            composable<ReliabilityRoute> { ReliabilityScreen(onBack = back) }
            composable<OnboardingRoute> { OnboardingScreen(onDone = back, onBack = back) }
            composable<AppointmentsRoute> { AppointmentsScreen(onBack = back) }
            composable<ReminderWindowsRoute> { ReminderWindowsScreen(onBack = back) }
            composable<ShockRoute> { entry ->
                val chain = entry.toRoute<ShockRoute>().chain
                ShockScreen(onBack = back, chain = chain, onNext = {
                    navController.navigate(LadderRoute(chain = true)) { popUpTo<ShockRoute> { inclusive = true } }
                })
            }
            composable<LadderRoute> { entry ->
                val chain = entry.toRoute<LadderRoute>().chain
                LadderScreen(onBack = back, chain = chain, onNext = {
                    navController.navigate(BssRoute) { popUpTo<LadderRoute> { inclusive = true } }
                })
            }
            composable<BssRoute> {
                BssScreen(onBack = back, onSummary = {
                    navController.navigate(DaySummaryRoute()) { popUpTo<BssRoute> { inclusive = true } }
                })
            }
            // M5
            composable<ActivityRoute> { de.martin.trainingsplan.feature.activity.ActivityScreen(onBack = back, onOpenRoute = openRoute) }
            composable<ActivityTypesRoute> { de.martin.trainingsplan.feature.activity.ActivityTypesScreen(onBack = back) }
            composable<PauseRoute> { de.martin.trainingsplan.feature.pause.PauseScreen(onBack = back) }
            // M6
            composable<DayDetailRoute> { de.martin.trainingsplan.feature.history.DayDetailScreen(onBack = back, onOpenRoute = openRoute) }
            composable<ChartsRoute> { de.martin.trainingsplan.feature.history.ChartsScreen(onBack = back) }
            composable<ReviewRoute> { de.martin.trainingsplan.feature.review.ReviewScreen(onBack = back, onOpenRoute = openRoute) }
            composable<DaySummaryRoute> { de.martin.trainingsplan.feature.review.DaySummaryScreen(onBack = back) }
            composable<DataRoute> { de.martin.trainingsplan.feature.data.DataScreen(onBack = back) }
            composable<HelpRoute> { entry -> de.martin.trainingsplan.feature.help.HelpScreen(onBack = back, topic = entry.toRoute<HelpRoute>().topic) }
            composable<DensityRoute> { DensityScreen(onBack = back) }
            composable<CompositionRoute> { de.martin.trainingsplan.feature.composition.CompositionScreen(onBack = back) }
            composable<SetBlockRoute> { de.martin.trainingsplan.feature.setblock.SetBlockScreen(onBack = back) }
            composable<PlaceholderRoute> { entry ->
                val kind = runCatching { PlaceholderKind.valueOf(entry.toRoute<PlaceholderRoute>().kind) }.getOrNull()
                PlaceholderScreen(kind = kind, onBack = back)
            }
            // M7
            composable<StopwatchRoute> {
                de.martin.trainingsplan.feature.activity.StopwatchScreen(
                    onBack = back,
                    onStopped = { id -> navController.navigate(ActivityRoute(entryId = id)) { popUpTo<StopwatchRoute> { inclusive = true } } },
                )
            }
        }
    }
    }
}

/** Abbildung der historischen Platzhalter-Ziele auf die M5/M6-Screens. */
fun routeFor(kind: PlaceholderKind): Any = when (kind) {
    PlaceholderKind.REST_DAY -> ReviewRoute(interim = true)
    PlaceholderKind.WEEK_REVIEW -> ReviewRoute()
    PlaceholderKind.ACTIVITY -> ActivityRoute()
    PlaceholderKind.ACTIVITY_TYPES -> ActivityTypesRoute
    PlaceholderKind.PAUSE -> PauseRoute
    PlaceholderKind.DATA -> DataRoute
    PlaceholderKind.HELP -> HelpRoute()
    PlaceholderKind.HISTORY_PLACEHOLDER -> HistoryRoute
}

/** /PF6130/ Leiste bei laufendem Timer: Typ, Restzeit, Pause/Weiter, Tipp → zurück zum Ablauf. */
@Composable
private fun TimerBar(t: TimerState, timers: TimerController, onOpen: () -> Unit) {
    val now = rememberElapsed(timers::nowElapsed)
    val scope = rememberCoroutineScope()
    val label = stringResource(
        when (t.kind) {
            TimerKind.DENSITY -> R.string.timer_kind_density
            TimerKind.LADDER_REST -> R.string.timer_kind_ladder
            TimerKind.SHOCK_REST -> R.string.timer_kind_shock
            TimerKind.STOPWATCH -> R.string.timer_kind_stopwatch
            TimerKind.SET_REST -> R.string.timer_set_rest_label
        },
    )
    val remaining = ((t.remainingMs(now) ?: t.elapsedMs(now)) + 999) / 1000
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.timerbar_text, label, Formats.countdown(remaining)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (t.state == TimerRunState.PAUSED) {
                TextButton(onClick = { scope.launch { timers.resume(t.kind) } }) { Text(stringResource(R.string.action_resume_timer)) }
            } else {
                TextButton(onClick = { scope.launch { timers.pause(t.kind) } }) { Text(stringResource(R.string.action_pause_timer)) }
            }
        }
    }
}
