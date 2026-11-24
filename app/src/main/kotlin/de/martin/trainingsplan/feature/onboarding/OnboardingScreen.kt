package de.martin.trainingsplan.feature.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.QuietKind
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.ReminderConfigRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.domain.settings.FirstDayOfWeek
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.CompleteOnboardingUseCase
import de.martin.trainingsplan.domain.usecase.OnboardingStageUseCase
import de.martin.trainingsplan.domain.usecase.SaveAppointmentUseCase
import de.martin.trainingsplan.domain.usecase.SaveReminderConfigUseCase
import de.martin.trainingsplan.domain.usecase.SaveWeekTemplateUseCase
import de.martin.trainingsplan.domain.usecase.WeekPlanDefaults
import de.martin.trainingsplan.platform.ReliabilityChecker
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.BigActionButton
import de.martin.trainingsplan.ui.components.DaysMaskChips
import de.martin.trainingsplan.ui.components.Formats
import de.martin.trainingsplan.ui.components.TimeStepper
import de.martin.trainingsplan.ui.components.ValueStepper
import de.martin.trainingsplan.ui.components.builtinText
import de.martin.trainingsplan.ui.components.dayTypeLabel
import de.martin.trainingsplan.ui.components.optionLabel
import de.martin.trainingsplan.ui.components.weekdayLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

/** Entwurf der Ersteinrichtung (Werte werden je Schritt bzw. am Ende gespeichert). */
data class OnboardingDraft(
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val days: Map<DayOfWeek, TemplateDay> = WeekPlanDefaults.days().associateBy { it.dayOfWeek },
    val boxing: FixedAppointment? = null,
    val windows: List<ReminderWindow> = emptyList(),
    val night: QuietPeriod? = null,
    val exercises: List<Exercise> = emptyList(),
    val stages: List<ExerciseStage> = emptyList(),
    /** Gewählte Startstufe je Übung (null = aktuelle). */
    val chosenStage: Map<String, String> = emptyMap(),
    /** Max-Test-Eingabe je Übung (leer = später). */
    val maxText: Map<String, String> = emptyMap(),
)

/**
 * /PF6340/ Vollständige Ersteinrichtung (M7): (1) Hinweis/Datenschutz, (2) Programmstart + Wochenbeginn, (3) Wochenplan
 * (Standard vorbelegt), (4) Boxtermine (Tage, Zeiten, Puffer), (5) Zeitfenster und Nachtruhe, (6) „Klimmzugstange
 * vorhanden?", (7) Startstufen + Max-Tests (jetzt oder später), (8) Berechtigungen. Überspringbar, später erneut
 * aufrufbar. Schritte 2–5 werden beim „Weiter" gespeichert, 6–7 beim Abschluss. Erfüllt /LB140/, /LF506/.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val complete: CompleteOnboardingUseCase,
    private val profileRepo: ProfileRepository,
    private val clock: AppClock,
    val reliability: ReliabilityChecker,
    private val settingsRepo: SettingsRepository,
    private val planRepo: PlanRepository,
    private val appointmentRepo: AppointmentRepository,
    private val configRepo: ReminderConfigRepository,
    private val exerciseRepo: ExerciseRepository,
    private val saveTemplate: SaveWeekTemplateUseCase,
    private val saveAppointment: SaveAppointmentUseCase,
    private val saveConfig: SaveReminderConfigUseCase,
    private val stageUseCase: OnboardingStageUseCase,
) : ViewModel() {
    val draft = MutableStateFlow(OnboardingDraft())

    /** Entwurf geladen (vorher Ladeanzeige, damit Eingaben nicht überschrieben werden). */
    val loaded = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            runCatching {
                val s = settingsRepo.current()
                val template = planRepo.observeTemplates().first().maxByOrNull { it.validFrom }
                draft.value = OnboardingDraft(
                    firstDayOfWeek = s[SettingsCatalog.firstDayOfWeek],
                    days = template?.days?.takeIf { it.size == 7 } ?: OnboardingDraft().days,
                    boxing = appointmentRepo.observeFixedAppointments().first().firstOrNull { it.id == BOXING_ID },
                    windows = configRepo.observeWindows().first().filter { it.dayScope == de.martin.trainingsplan.domain.model.DayScope.ALL }.sortedBy { it.startMin },
                    night = configRepo.observeQuietPeriods().first().firstOrNull { it.kind == QuietKind.NIGHT },
                    exercises = exerciseRepo.observeExercises().first().filter { it.active && it.gtgCapable }.sortedBy { it.sortOrder },
                    stages = exerciseRepo.observeStages().first(),
                )
            }
            loaded.value = true
        }
    }

    fun today(): LocalDate = clock.today()

    suspend fun currentStart(): LocalDate = profileRepo.observe().first()?.programStartDate ?: clock.today()

    fun update(f: (OnboardingDraft) -> OnboardingDraft) = draft.update(f)

    /** /PF7080/ Wochenbeginn. */
    fun saveFirstDay() = viewModelScope.launch { runCatching { settingsRepo.set(SettingsCatalog.firstDayOfWeek, draft.value.firstDayOfWeek) } }

    /** (3) Wochenplan: neuer Tagestyp erhält eine Standardbelegung (Schock bzw. Dichteblock), gilt sofort. */
    fun setDayType(dow: DayOfWeek, type: DayType) = draft.update { d ->
        val defaults = WeekPlanDefaults.days().associateBy { it.dayOfWeek }
        val old = d.days[dow]
        val new = when {
            old?.dayType == type -> old
            defaults[dow]?.dayType == type -> defaults[dow]!!
            type == DayType.HEAVY -> TemplateDay(dow, type, shockExerciseId = "ex-jump-squat")
            type == DayType.MEDIUM -> TemplateDay(dow, type, densityMode = DensityMode.FIXED, densityExerciseId = "ex-bss")
            else -> TemplateDay(dow, type)
        }
        d.copy(days = d.days + (dow to new))
    }

    fun saveWeekPlan() = viewModelScope.launch {
        runCatching { saveTemplate(DayOfWeek.entries.map { draft.value.days[it] ?: TemplateDay(it, DayType.REST) }, ChangeAppliesFrom.IMMEDIATELY) }
    }

    fun saveBoxing() = viewModelScope.launch { draft.value.boxing?.let { runCatching { saveAppointment(it) } } }

    fun saveWindows() = viewModelScope.launch {
        runCatching {
            // Reihenfolge: zuerst verkleinern/verschieben ohne Überlappung – einzeln gespeichert, abgelehnte bleiben unverändert.
            draft.value.windows.forEach { saveConfig.saveWindow(it) }
            draft.value.night?.let { saveConfig.saveQuiet(it) }
        }
    }

    fun finish(start: LocalDate, hasBar: Boolean?, onDone: () -> Unit) = viewModelScope.launch {
        runCatching { complete(CompleteOnboardingUseCase.Input(start, hasBar, disclaimerAccepted = true)) }
        val d = draft.value
        d.exercises.forEach { ex ->
            val stage = if (ex.id == CompleteOnboardingUseCase.PULL_ID) null else d.chosenStage[ex.id]
            val reps = d.maxText[ex.id]?.trim()?.toIntOrNull()?.takeIf { it in 0..500 }
            runCatching { stageUseCase(ex.id, stage, reps) }
        }
        onDone()
    }

    fun skip(onDone: () -> Unit) = viewModelScope.launch {
        runCatching { complete.skip() }
        onDone()
    }

    companion object {
        const val BOXING_ID = "appt-boxing"
        const val STEPS = 8
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit, onBack: (() -> Unit)? = null, vm: OnboardingViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var startEpoch by rememberSaveable { mutableStateOf<Long?>(null) }
    var hasBar by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val draft by vm.draft.collectAsStateWithLifecycle()
    val start = startEpoch?.let(LocalDate::ofEpochDay) ?: vm.today()
    LaunchedEffect(Unit) { if (startEpoch == null) startEpoch = vm.currentStart().toEpochDay() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val next: () -> Unit = { step = (step + 1).coerceAtMost(OnboardingViewModel.STEPS - 1) }

    val loaded by vm.loaded.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_onboarding), onBack) }) { padding ->
        if (!loaded) {
            de.martin.trainingsplan.ui.components.LoadingBox()
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.onb_step, step + 1, OnboardingViewModel.STEPS), style = MaterialTheme.typography.labelLarge)
            when (step) {
                0 -> {
                    Text(stringResource(R.string.onb_welcome_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_welcome_text), style = MaterialTheme.typography.bodyLarge)
                    BigActionButton(stringResource(R.string.onb_accept), onClick = next)
                }
                1 -> {
                    Text(stringResource(R.string.onb_start_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_start_text), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.onb_start_value, Formats.date(start)), style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { startEpoch = start.minusWeeks(1).toEpochDay() }) { Text(stringResource(R.string.onb_minus_week)) }
                        OutlinedButton(onClick = { startEpoch = vm.today().toEpochDay() }) { Text(stringResource(R.string.onb_today)) }
                        OutlinedButton(
                            onClick = { startEpoch = start.plusWeeks(1).toEpochDay() },
                            enabled = !start.plusWeeks(1).isAfter(vm.today().plusDays(365)),
                        ) { Text(stringResource(R.string.onb_plus_week)) }
                    }
                    Text(stringResource(R.string.onb_first_day), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FirstDayOfWeek.entries.forEach { f ->
                            FilterChip(selected = draft.firstDayOfWeek == f, onClick = { vm.update { it.copy(firstDayOfWeek = f) } }, label = { Text(optionLabel(f)) })
                        }
                    }
                    BigActionButton(stringResource(R.string.onb_next), onClick = { vm.saveFirstDay(); next() })
                }
                2 -> {
                    Text(stringResource(R.string.onb_plan_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_plan_text), style = MaterialTheme.typography.bodyMedium)
                    DayOfWeek.entries.forEach { dow ->
                        Text(weekdayLabel(dow), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(DayType.HEAVY, DayType.MEDIUM, DayType.LIGHT, DayType.REST).forEach { t ->
                                FilterChip(selected = draft.days[dow]?.dayType == t, onClick = { vm.setDayType(dow, t) }, label = { Text(dayTypeLabel(t)) })
                            }
                        }
                    }
                    BigActionButton(stringResource(R.string.onb_next), onClick = { vm.saveWeekPlan(); next() })
                }
                3 -> {
                    Text(stringResource(R.string.onb_boxing_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_boxing_text), style = MaterialTheme.typography.bodyMedium)
                    val b = draft.boxing
                    if (b != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.onb_boxing_active, builtinText(b.name)), Modifier.weight(1f))
                            Switch(checked = b.active, onCheckedChange = { on -> vm.update { it.copy(boxing = b.copy(active = on)) } })
                        }
                        if (b.active) {
                            DaysMaskChips(b.daysMask) { m -> vm.update { it.copy(boxing = b.copy(daysMask = m)) } }
                            TimeStepper(stringResource(R.string.appt_start), b.startMin, max = b.endMin - 15) { v -> vm.update { it.copy(boxing = b.copy(startMin = v)) } }
                            TimeStepper(stringResource(R.string.appt_end), b.endMin, min = b.startMin + 15, max = 1425) { v -> vm.update { it.copy(boxing = b.copy(endMin = v)) } }
                            ValueStepper(
                                stringResource(R.string.onb_buffer_before), stringResource(R.string.act_duration_min, b.bufferBeforeMin),
                                b.bufferBeforeMin >= 15, b.bufferBeforeMin <= 285,
                                { vm.update { it.copy(boxing = b.copy(bufferBeforeMin = b.bufferBeforeMin - 15)) } },
                                { vm.update { it.copy(boxing = b.copy(bufferBeforeMin = b.bufferBeforeMin + 15)) } },
                            )
                            ValueStepper(
                                stringResource(R.string.onb_buffer_after), stringResource(R.string.act_duration_min, b.bufferAfterMin),
                                b.bufferAfterMin >= 15, b.bufferAfterMin <= 165,
                                { vm.update { it.copy(boxing = b.copy(bufferAfterMin = b.bufferAfterMin - 15)) } },
                                { vm.update { it.copy(boxing = b.copy(bufferAfterMin = b.bufferAfterMin + 15)) } },
                            )
                        }
                    }
                    BigActionButton(stringResource(R.string.onb_next), onClick = { vm.saveBoxing(); next() })
                }
                4 -> {
                    Text(stringResource(R.string.onb_windows_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_windows_text), style = MaterialTheme.typography.bodyMedium)
                    draft.windows.forEachIndexed { i, w ->
                        val prevEnd = draft.windows.getOrNull(i - 1)?.endMin ?: 0
                        val nextStart = draft.windows.getOrNull(i + 1)?.startMin ?: 1440
                        Text(stringResource(R.string.onb_window_n, i + 1), style = MaterialTheme.typography.titleSmall)
                        TimeStepper(stringResource(R.string.appt_start), w.startMin, min = prevEnd, max = w.endMin - 15) { v ->
                            vm.update { d -> d.copy(windows = d.windows.map { if (it.id == w.id) it.copy(startMin = v) else it }) }
                        }
                        TimeStepper(stringResource(R.string.appt_end), w.endMin, min = w.startMin + 15, max = nextStart) { v ->
                            vm.update { d -> d.copy(windows = d.windows.map { if (it.id == w.id) it.copy(endMin = v) else it }) }
                        }
                    }
                    draft.night?.let { n ->
                        Text(stringResource(R.string.onb_night), style = MaterialTheme.typography.titleSmall)
                        TimeStepper(stringResource(R.string.appt_start), n.startMin) { v -> vm.update { it.copy(night = n.copy(startMin = v)) } }
                        TimeStepper(stringResource(R.string.appt_end), n.endMin) { v -> vm.update { it.copy(night = n.copy(endMin = v)) } }
                    }
                    BigActionButton(stringResource(R.string.onb_next), onClick = { vm.saveWindows(); next() })
                }
                5 -> {
                    Text(stringResource(R.string.onb_bar_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_bar_question), style = MaterialTheme.typography.titleMedium)
                    BigActionButton(stringResource(R.string.onb_bar_yes), onClick = { hasBar = true; next() }, outlined = hasBar != true)
                    BigActionButton(stringResource(R.string.onb_bar_no), onClick = { hasBar = false; next() }, outlined = hasBar != false)
                }
                6 -> {
                    Text(stringResource(R.string.onb_stages_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_stages_text), style = MaterialTheme.typography.bodyMedium)
                    draft.exercises.forEach { ex ->
                        Text(builtinText(ex.name), style = MaterialTheme.typography.titleMedium)
                        if (ex.id == CompleteOnboardingUseCase.PULL_ID) {
                            // Ziehen-Stufe folgt aus „Klimmzugstange vorhanden?" (Schritt 6), damit Leitern und GtG übereinstimmen.
                            Text(stringResource(if (hasBar == true) R.string.onb_pull_pullup else R.string.onb_pull_row), style = MaterialTheme.typography.bodySmall)
                        } else {
                            val current = draft.chosenStage[ex.id] ?: ex.currentStageId
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                draft.stages.filter { it.exerciseId == ex.id && it.active }.sortedBy { it.orderIndex }.forEach { st ->
                                    FilterChip(
                                        selected = st.id == current,
                                        onClick = { vm.update { it.copy(chosenStage = it.chosenStage + (ex.id to st.id)) } },
                                        label = { Text(builtinText(st.name)) },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = draft.maxText[ex.id].orEmpty(),
                            onValueChange = { v -> vm.update { it.copy(maxText = it.maxText + (ex.id to v.filter(Char::isDigit).take(3))) } },
                            label = { Text(stringResource(R.string.onb_max_field)) },
                            supportingText = { Text(stringResource(R.string.onb_max_later)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    BigActionButton(stringResource(R.string.onb_next), onClick = next)
                }
                else -> {
                    Text(stringResource(R.string.onb_permissions_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.onb_permissions_text), style = MaterialTheme.typography.bodyMedium)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.onb_allow_notifications))
                        }
                    }
                    OutlinedButton(onClick = { runCatching { context.startActivity(vm.reliability.batteryIntent()) } }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.onb_battery))
                    }
                    BigActionButton(stringResource(R.string.onb_finish), onClick = { vm.finish(start, hasBar, onDone) })
                }
            }
            Spacer(Modifier.padding(4.dp))
            Row {
                if (step > 0) TextButton(onClick = { step -= 1 }) { Text(stringResource(R.string.onb_back)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.skip(onDone) }) { Text(stringResource(R.string.onb_skip)) }
            }
        }
    }
}
