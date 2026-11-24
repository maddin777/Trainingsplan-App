package de.martin.trainingsplan

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.usecase.DayRolloverUseCase
import de.martin.trainingsplan.feature.onboarding.OnboardingScreen
import de.martin.trainingsplan.platform.notify.AppIntents
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.ui.components.LoadingBox
import de.martin.trainingsplan.ui.nav.AppNavHost
import de.martin.trainingsplan.ui.theme.TrainingsplanTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Start-Zustand: null = lädt, true = Ersteinrichtung nötig (/PF6340/), false = App. */
@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepo: SettingsRepository,
    profileRepo: ProfileRepository,
    private val rollover: DayRolloverUseCase,
    private val planCoordinator: de.martin.trainingsplan.platform.PlanCoordinator,
    private val timers: TimerController,
    private val quickActivity: de.martin.trainingsplan.domain.usecase.QuickActivityUseCase,
    private val activityRepo: de.martin.trainingsplan.domain.repo.ActivityRepository,
) : ViewModel() {
    /** M8 /PF6470/ Ergebnis einer Schnellaktion aus der App-Verknüpfung (Name der Art) für einen kurzen Hinweis. */
    val quickResult = MutableStateFlow<String?>(null)

    /** M8 /PF6470/ Dynamische Verknüpfung „Heute: Radfahren": Eintrag anlegen (ID wird geprüft), dann **Heute**. */
    fun quickActivity(templateId: String, resolve: (String) -> String) {
        viewModelScope.launch {
            val entry = runCatching { quickActivity(templateId) }.getOrNull()
            if (entry != null) {
                val raw = runCatching { activityRepo.observeTemplates().first().firstOrNull { it.id == entry.templateId }?.name }.getOrNull()
                quickResult.value = raw?.let(resolve) ?: ""
            }
            pendingOpen.value = AppIntents.OPEN_TODAY
        }
    }
    val settings: StateFlow<Settings> = settingsRepo.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings.DEFAULTS)

    val needsOnboarding: StateFlow<Boolean?> = profileRepo.observe().map { it != null && it.onboardingCompletedAt == null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Sprungziel aus Benachrichtigung/Verknüpfung (/PF6420/, /PF2520/). */
    val pendingOpen = MutableStateFlow<String?>(null)

    /** /PF2270/ Rückkehr in den Vordergrund: Tageswechsel nachholen, Alarme neu stellen, Timer-Dienst sicherstellen. */
    fun onResume() {
        viewModelScope.launch {
            runCatching { rollover() }
            runCatching { planCoordinator.run() }
            runCatching { timers.ensureServiceForActive() }
        }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Nach Neuerstellung (z. B. Drehen) das Sprungziel nicht erneut ausführen (keine doppelte Schnellaktion).
        if (savedInstanceState == null) handleIntent(intent)
        // TODO: SplashScreen-API (/PF6060/) – Lücke.
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val onboarding by vm.needsOnboarding.collectAsStateWithLifecycle()
            val quick by vm.quickResult.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(quick) {
                quick?.let {
                    android.widget.Toast.makeText(this@MainActivity, getString(R.string.quick_shortcut_done, it), android.widget.Toast.LENGTH_LONG).show()
                    vm.quickResult.value = null
                }
            }
            TrainingsplanTheme(
                themeMode = settings[SettingsCatalog.uiTheme],
                palette = settings[SettingsCatalog.uiDayColors],
                largeButtons = settings[SettingsCatalog.uiLargeButtons],
            ) {
                Surface(Modifier.fillMaxSize()) {
                    when (onboarding) {
                        null -> LoadingBox()
                        true -> OnboardingScreen(onDone = {})
                        false -> AppNavHost(pendingOpen = vm.pendingOpen)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val open = intent?.getStringExtra(AppIntents.EXTRA_OPEN) ?: return
        // Extra verbrauchen: ein erneutes Zustellen desselben Intents löst nichts doppelt aus.
        intent.removeExtra(AppIntents.EXTRA_OPEN)
        if (open.startsWith(AppIntents.OPEN_QUICK_ACTIVITY + ":")) {
            val templateId = open.substringAfter(':')
            vm.quickActivity(templateId) { raw -> de.martin.trainingsplan.ui.components.TextResolver.resolve(applicationContext, raw) }
            return
        }
        vm.pendingOpen.value = open
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
