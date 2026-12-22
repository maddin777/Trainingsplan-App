package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.ActivityBlock
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderAction
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.repo.ActivityBlockRepository
import de.martin.trainingsplan.domain.repo.ReminderConfigRepository
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.model.TrainingDay
import de.martin.trainingsplan.domain.model.UserProfile
import de.martin.trainingsplan.domain.model.WeekTemplate
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.GtgRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingKey
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.WarningEvent
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.SelfAssessment
import de.martin.trainingsplan.domain.model.WeekReview
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSet
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.Ladder
import de.martin.trainingsplan.domain.model.LadderRung
import de.martin.trainingsplan.domain.model.LadderReduction
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.DensitySet
import de.martin.trainingsplan.domain.model.BssSession
import de.martin.trainingsplan.domain.model.BssSet
import de.martin.trainingsplan.domain.model.AssessmentRef
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.WarningRepository
import de.martin.trainingsplan.domain.repo.AssessmentRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

/** In-Memory-Repositories für Use-Case-Tests. */
class FakeSettingsRepository : SettingsRepository {
    /** Use-Case-Tests rechnen mit 8 Tagessätzen; der App-Standard ist seit 16.11.2026 5 (siehe VolumeAndTargetsTest). */
    val state = MutableStateFlow(Settings.DEFAULTS.with(SettingsCatalog.gtgTargetSets, 8))
    override fun observe(): Flow<Settings> = state
    override suspend fun current(): Settings = state.value
    override suspend fun <T> set(key: SettingKey<T>, value: T): Boolean = setAny(key, value)
    override suspend fun setAny(key: SettingKey<*>, value: Any?): Boolean {
        if (!key.validateAny(value) || !SettingsCatalog.crossValidate(state.value, key, value)) return false
        val deps = SettingsCatalog.dependentUpdates(state.value, key, value)
        var s = state.value.with(key, value)
        deps.forEach { (k, v) -> s = s.with(k, v) }
        state.value = s
        return true
    }
    override suspend fun reset(key: SettingKey<*>) {
        state.value = Settings(state.value.rawValues() - key.key)
    }
    override suspend fun resetGroup(group: SettingGroup, deactivateCustomRows: Boolean) {
        state.value = Settings(state.value.rawValues().filterKeys { SettingsCatalog.find(it)?.group != group })
    }
}

class FakeProfileRepository(start: LocalDate) : ProfileRepository {
    val state = MutableStateFlow<UserProfile?>(UserProfile(null, start, null, null))
    override fun observe(): Flow<UserProfile?> = state
    override suspend fun setProgramStart(date: LocalDate) {
        state.value = state.value?.copy(programStartDate = date)
    }
    override suspend fun completeOnboarding(at: Instant, disclaimerAccepted: Boolean) {
        state.value = state.value?.copy(onboardingCompletedAt = at, disclaimerAcceptedAt = if (disclaimerAccepted) at else null)
    }
}

class FakePlanRepository(templates: List<WeekTemplate>) : PlanRepository {
    val templates = MutableStateFlow(templates)
    val days = MutableStateFlow<Map<LocalDate, TrainingDay>>(emptyMap())
    val adjustments = MutableStateFlow<List<DayAdjustment>>(emptyList())
    val statuses = MutableStateFlow<List<DayItemStatus>>(emptyList())
    val overrides = MutableStateFlow<Map<LocalDate, DeloadOverride>>(emptyMap())
    val pauses = MutableStateFlow<List<Pause>>(emptyList())

    override fun observeTemplates(): Flow<List<WeekTemplate>> = templates
    override suspend fun saveTemplate(validFrom: LocalDate, days: List<TemplateDay>) {
        templates.value = templates.value.filter { it.validFrom != validFrom } +
            WeekTemplate("wt-$validFrom", validFrom, days.associateBy { it.dayOfWeek })
    }
    override fun observeTrainingDays(from: LocalDate, to: LocalDate) =
        days.map { m -> m.values.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun getTrainingDay(date: LocalDate) = days.value[date]
    override suspend fun ensureTrainingDay(day: TrainingDay) {
        if (day.date !in days.value) days.value = days.value + (day.date to day)
    }
    override suspend fun updateTrainingDayCache(day: TrainingDay) {
        val e = days.value[day.date] ?: return
        days.value = days.value + (day.date to e.copy(effectiveType = day.effectiveType, isDeload = day.isDeload, paused = day.paused, volumeFactorPct = day.volumeFactorPct))
    }
    override suspend fun updatePlannedType(date: LocalDate, type: DayType) {
        val e = days.value[date] ?: return
        days.value = days.value + (date to e.copy(plannedType = type))
    }
    override suspend fun saveNote(date: LocalDate, note: String?, weekStart: LocalDate, plannedType: DayType) {
        val e = days.value[date] ?: TrainingDay(date, weekStart, plannedType, plannedType, false, false, 100, null, null)
        days.value = days.value + (date to e.copy(note = note))
    }
    override fun observeAdjustments(from: LocalDate, to: LocalDate) =
        adjustments.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun addAdjustment(adjustment: DayAdjustment) {
        adjustments.value = adjustments.value + adjustment
    }
    override suspend fun markAdjustmentsUndone(ids: List<String>, at: Instant) {
        adjustments.value = adjustments.value.map { if (it.id in ids) it.copy(undone = true) else it }
    }
    override fun observeItemStatuses(from: LocalDate, to: LocalDate) = statuses
    override suspend fun setItemStatus(status: DayItemStatus) {
        statuses.value = statuses.value.filterNot { it.date == status.date && it.itemKey == status.itemKey } + status
    }
    override suspend fun getItemStatus(date: LocalDate, itemKey: String) =
        statuses.value.firstOrNull { it.date == date && it.itemKey == itemKey }
    override suspend fun latestTrainingDayDate(): LocalDate? = days.value.keys.maxOrNull()
    override fun observeWeekOverrides() = overrides
    override suspend fun setWeekOverride(weekStart: LocalDate, override: DeloadOverride?) {
        overrides.value = if (override == null) overrides.value - weekStart else overrides.value + (weekStart to override)
    }
    override fun observePauses() = pauses
    override suspend fun autoAdjustmentsFrom(from: LocalDate) = adjustments.value.filter {
        !it.date.isBefore(from) && it.cause in de.martin.trainingsplan.domain.adjust.AdjustmentReconciler.AUTO_CAUSES
    }
    override suspend fun updateAdjustment(adjustment: DayAdjustment) {
        adjustments.value = adjustments.value.map { if (it.id == adjustment.id) adjustment else it }
    }
    override suspend fun supersedeAdjustment(id: String) {
        adjustments.value = adjustments.value.map { if (it.id == id) it.copy(superseded = true) else it }
    }
    override suspend fun updateCompletion(date: LocalDate, completion: Double?) {
        val e = days.value[date] ?: return
        days.value = days.value + (date to e.copy(completion = completion))
    }
    override suspend fun savePause(pause: Pause) {
        pauses.value = pauses.value.filterNot { it.id == pause.id } + pause
    }
    override suspend fun deletePause(id: String) {
        pauses.value = pauses.value.filterNot { it.id == id }
    }
}

class FakeActivityRepository(templates: List<ActivityTemplate> = TestData.activityTemplates) : ActivityRepository {
    val templates = MutableStateFlow(templates)
    val entries = MutableStateFlow<List<ActivityEntry>>(emptyList())
    override fun observeTemplates() = this.templates
    override fun observeEntries(from: LocalDate, to: LocalDate) = entries.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun entriesFrom(from: LocalDate) = entries.value.filter { !it.date.isBefore(from) }
    override suspend fun getEntry(id: String) = entries.value.firstOrNull { it.id == id }
    override suspend fun latestEntry() = entries.value.maxByOrNull { it.createdAt }
    override suspend fun saveEntry(entry: ActivityEntry) {
        entries.value = entries.value.filterNot { it.id == entry.id } + entry
    }
    override suspend fun deleteEntry(id: String) {
        entries.value = entries.value.filterNot { it.id == id }
    }
    override suspend fun saveTemplate(template: ActivityTemplate) {
        templates.value = templates.value.filterNot { it.id == template.id } + template
    }
    override suspend fun deleteOrDeactivateTemplate(id: String): Boolean {
        if (entries.value.any { it.templateId == id }) {
            templates.value = templates.value.map { if (it.id == id) it.copy(active = false) else it }
            return false
        }
        templates.value = templates.value.filterNot { it.id == id }
        return true
    }
}

class FakeWarningRepository : WarningRepository {
    val events = MutableStateFlow<List<WarningEvent>>(emptyList())
    override fun observe(from: LocalDate, to: LocalDate) = events.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun between(from: LocalDate, to: LocalDate) = events.value.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }
    override suspend fun insert(event: WarningEvent) {
        events.value = events.value + event
    }
    override suspend fun setStatus(id: String, status: WarningStatus, resolvedAt: Instant?) {
        events.value = events.value.map { if (it.id == id) it.copy(status = status, resolvedAt = resolvedAt) else it }
    }
}

class FakeAssessmentRepository : AssessmentRepository {
    val items = MutableStateFlow<List<SelfAssessment>>(emptyList())
    val reviews = MutableStateFlow<Map<LocalDate, WeekReview>>(emptyMap())
    override fun observe(from: LocalDate, to: LocalDate) = items.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun add(assessment: SelfAssessment) {
        items.value = items.value + assessment
    }
    override fun observeReview(weekStart: LocalDate) = reviews.map { it[weekStart] }
    override suspend fun saveReview(review: WeekReview) {
        reviews.value = reviews.value + (review.weekStart to review)
    }
}

/** Minimaler Sitzungs-Fake (Lesen für Warnungen/Verlauf). */
class FakeSessionRepository : SessionRepository {
    val setLogs = MutableStateFlow<List<de.martin.trainingsplan.domain.model.SetLog>>(emptyList())
    override fun observeSetLogs(from: LocalDate, to: LocalDate) =
        setLogs.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun addSetLog(s: de.martin.trainingsplan.domain.model.SetLog) { setLogs.value = setLogs.value + s }
    override suspend fun deleteSetLog(id: String) { setLogs.value = setLogs.value.filterNot { it.id == id } }
    val shock = MutableStateFlow<List<ShockSession>>(emptyList())
    val ladder = MutableStateFlow<List<LadderSession>>(emptyList())
    val density = MutableStateFlow<List<DensityBlock>>(emptyList())
    val bss = MutableStateFlow<List<BssSession>>(emptyList())
    private fun <T> Flow<List<T>>.between(from: LocalDate, to: LocalDate, date: (T) -> LocalDate) =
        map { l -> l.filter { !date(it).isBefore(from) && !date(it).isAfter(to) } }
    override fun observeShock(date: LocalDate) = shock.between(date, date) { it.date }
    override fun observeShockBetween(from: LocalDate, to: LocalDate) = shock.between(from, to) { it.date }
    override suspend fun saveShockSession(s: ShockSession) {
        shock.value = shock.value.filterNot { it.id == s.id } + s
    }
    override suspend fun addShockSet(s: ShockSet) {
        shock.value = shock.value.map { if (it.id == s.sessionId) it.copy(sets = it.sets + s) else it }
    }
    override fun observeLadder(date: LocalDate) = ladder.between(date, date) { it.date }
    override suspend fun latestCompletedLadderBefore(before: LocalDate): LadderSession? = null
    override suspend fun createLadderSession(s: LadderSession) {
        ladder.value = ladder.value + s
    }
    override suspend fun updateLadderSession(id: String, status: SessionStatus, endedAt: Instant?, rir: Int?) = Unit
    override suspend fun updateLadder(l: Ladder) = Unit
    override suspend fun addRung(r: LadderRung) = Unit
    override suspend fun addReduction(r: LadderReduction) = Unit
    override fun observeDensity(date: LocalDate) = density.between(date, date) { it.date }
    override suspend fun latestCompletedDensityBefore(exerciseId: String, before: LocalDate): DensityBlock? = null
    override suspend fun saveDensityBlock(b: DensityBlock) {
        density.value = density.value.filterNot { it.id == b.id } + b
    }
    override suspend fun addDensitySet(s: DensitySet) = Unit
    override suspend fun setDensitySetCounts(id: String, counts: Boolean) = Unit
    override suspend fun deleteDensitySet(id: String) = Unit
    override fun observeBss(date: LocalDate) = bss.between(date, date) { it.date }
    override suspend fun saveBssSession(s: BssSession) {
        bss.value = bss.value.filterNot { it.id == s.id } + s
    }
    override suspend fun addBssSet(s: BssSet) = Unit
    override suspend fun deleteBssSet(id: String) = Unit
    override suspend fun addSessionRir(date: LocalDate, at: Instant, rir: Int, ref: AssessmentRef, refId: String) = Unit
    override fun observeLadderBetween(from: LocalDate, to: LocalDate) = ladder.between(from, to) { it.date }
    override fun observeDensityBetween(from: LocalDate, to: LocalDate) = density.between(from, to) { it.date }
    override fun observeBssBetween(from: LocalDate, to: LocalDate) = bss.between(from, to) { it.date }
}

class FakeExerciseRepository(exercises: List<Exercise>, stages: List<ExerciseStage>) : ExerciseRepository, ExerciseCatalogRepository {
    val exercises = MutableStateFlow(exercises)
    val stageState = MutableStateFlow(stages)
    val changes = MutableStateFlow<List<ProgressionChange>>(emptyList())
    /** M8: Protokollbezüge je Übungs-/Stufen-ID (für Löschen vs. Deaktivieren). */
    val references = mutableMapOf<String, Int>()
    override fun observeExercises() = exercises
    override fun observeStages(): Flow<List<ExerciseStage>> = stageState.map { l -> l.sortedWith(compareBy({ it.exerciseId }, { it.orderIndex })) }
    override suspend fun getExercise(id: String) = exercises.value.firstOrNull { it.id == id }
    override suspend fun getStages(exerciseId: String) = stageState.value.filter { it.exerciseId == exerciseId }.sortedBy { it.orderIndex }
    override suspend fun insertExercise(exercise: Exercise, firstStage: ExerciseStage) {
        exercises.value = exercises.value + exercise
        stageState.value = stageState.value + firstStage
    }
    override suspend fun updateExercise(exercise: Exercise) {
        exercises.value = exercises.value.map { if (it.id == exercise.id) exercise else it }
    }
    override suspend fun insertStage(stage: ExerciseStage) {
        check(stageState.value.none { it.exerciseId == stage.exerciseId && it.orderIndex == stage.orderIndex }) { "UQ order_index" }
        stageState.value = stageState.value + stage
    }
    override suspend fun updateStage(stage: ExerciseStage) {
        stageState.value = stageState.value.map { if (it.id == stage.id) stage else it }
    }
    override suspend fun reorderStages(exerciseId: String, orderedIds: List<String>) {
        stageState.value = stageState.value.map { s -> if (s.exerciseId == exerciseId) s.copy(orderIndex = orderedIds.indexOf(s.id)) else s }
    }
    override suspend fun deleteExercise(id: String) {
        exercises.value = exercises.value.filterNot { it.id == id }
        stageState.value = stageState.value.filterNot { it.exerciseId == id }
    }
    override suspend fun deleteStage(id: String) {
        stageState.value = stageState.value.filterNot { it.id == id }
    }
    override suspend fun exerciseReferences(id: String) = references[id] ?: 0
    override suspend fun stageReferences(id: String) = references[id] ?: 0
    override suspend fun changeStage(change: ProgressionChange) {
        exercises.value = exercises.value.map { if (it.id == change.exerciseId) it.copy(currentStageId = change.newStageId) else it }
        changes.value = changes.value + change
    }
    override suspend fun setGtgEnabled(exerciseId: String, enabled: Boolean) {
        exercises.value = exercises.value.map { if (it.id == exerciseId) it.copy(gtgEnabled = enabled) else it }
    }
    override suspend fun setSetSizeOverride(exerciseId: String, value: Int?, at: Instant) {
        exercises.value = exercises.value.map { if (it.id == exerciseId) it.copy(setSizeOverride = value) else it }
    }
    override fun observeProgressionChanges(exerciseId: String) = changes.map { l -> l.filter { it.exerciseId == exerciseId } }
}

class FakeMaxTestRepository : MaxTestRepository {
    val tests = MutableStateFlow<List<MaxTest>>(emptyList())
    val requests = MutableStateFlow<List<MaxTestRequest>>(emptyList())
    override fun observeMaxTests() = tests
    override fun observeOpenRequests() = requests.map { l -> l.filter { it.isOpen } }
    override suspend fun recordTest(test: MaxTest) {
        tests.value = tests.value + test
        requests.value = requests.value.map { if (it.exerciseId == test.exerciseId && it.isOpen) it.copy(fulfilledByTestId = test.id) else it }
    }
    override suspend fun addRequest(request: MaxTestRequest) {
        requests.value = requests.value + request
    }
    override suspend fun dismissRequest(id: String, at: Instant) {
        requests.value = requests.value.map { if (it.id == id) it.copy(dismissedAt = at) else it }
    }
    override suspend fun openRequests(exerciseId: String) = requests.value.filter { it.exerciseId == exerciseId && it.isOpen }
}

class FakeGtgRepository : GtgRepository {
    val sets = MutableStateFlow<List<GtgSet>>(emptyList())
    override fun observeSets(from: LocalDate, to: LocalDate) =
        sets.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun lastSet(exerciseId: String) = sets.value.filter { it.exerciseId == exerciseId }.maxByOrNull { it.performedAt }
    override suspend fun insert(set: GtgSet) {
        sets.value = sets.value + set
    }
    override suspend fun delete(id: String) {
        sets.value = sets.value.filterNot { it.id == id }
    }
    override suspend fun getSet(id: String) = sets.value.firstOrNull { it.id == id }
}

class FakeAppointmentRepository(initial: List<FixedAppointment> = emptyList()) : AppointmentRepository {
    val appointments = MutableStateFlow(initial)
    val exceptions = MutableStateFlow<List<AppointmentException>>(emptyList())
    override fun observeFixedAppointments(): Flow<List<FixedAppointment>> = appointments
    override fun observeExceptions(from: LocalDate, to: LocalDate) =
        exceptions.map { l -> l.filter { !it.date.isBefore(from) && !it.date.isAfter(to) } }
    override suspend fun upsertException(exception: AppointmentException) {
        exceptions.value = exceptions.value.filterNot { it.appointmentId == exception.appointmentId && it.date == exception.date } + exception
    }
    override suspend fun deleteException(appointmentId: String, date: LocalDate) {
        exceptions.value = exceptions.value.filterNot { it.appointmentId == appointmentId && it.date == date }
    }
    override suspend fun saveAppointment(appointment: FixedAppointment) {
        appointments.value = appointments.value.filterNot { it.id == appointment.id } + appointment
    }
    override suspend fun deleteAppointment(id: String) {
        appointments.value = appointments.value.filterNot { it.id == id }
    }
}

class FakeReminderConfigRepository(
    windows: List<ReminderWindow> = TestData.windows,
    quiet: List<QuietPeriod> = listOf(TestData.night),
) : ReminderConfigRepository {
    val windows = MutableStateFlow(windows)
    val quiet = MutableStateFlow(quiet)
    override fun observeWindows() = windows
    override fun observeQuietPeriods() = quiet
    override suspend fun saveWindow(window: ReminderWindow) {
        windows.value = windows.value.filterNot { it.id == window.id } + window
    }
    override suspend fun deleteWindow(id: String) {
        windows.value = windows.value.filterNot { it.id == id }
    }
    override suspend fun saveQuietPeriod(period: QuietPeriod) {
        quiet.value = quiet.value.filterNot { it.id == period.id } + period
    }
    override suspend fun deleteQuietPeriod(id: String) {
        quiet.value = quiet.value.filterNot { it.id == id }
    }
}

class FakeReminderLogRepository : ReminderLogRepository {
    val entries = MutableStateFlow<List<ReminderLogEntry>>(emptyList())
    override suspend fun insert(entry: ReminderLogEntry) {
        entries.value = entries.value + entry
    }
    override suspend fun setAction(id: String, action: ReminderAction, at: Instant) {
        entries.value = entries.value.map { if (it.id == id) it.copy(action = action, actionAt = at) else it }
    }
    override fun observeSince(from: Instant) = entries.map { l -> l.filter { !it.firedAt.isBefore(from) } }
    override suspend fun since(from: Instant) = entries.value.filter { !it.firedAt.isBefore(from) }
}

class FakeTrainingHistoryRepository : de.martin.trainingsplan.domain.repo.TrainingHistoryRepository {
    val shock = MutableStateFlow<Map<String, LocalDate>>(emptyMap())
    val density = MutableStateFlow<Map<String, LocalDate>>(emptyMap())
    val active = MutableStateFlow<Set<LocalDate>>(emptySet())
    override fun observeLastShockDates() = shock
    override fun observeLastDensityDates() = density
    override fun observeActiveDates() = active
}

class FakeActivityBlockRepository : ActivityBlockRepository {
    val blocks = MutableStateFlow<List<ActivityBlock>>(emptyList())
    override fun observeBlocks(date: LocalDate): Flow<List<ActivityBlock>> = blocks
}

/** Verdrahtet alle Fakes und Use Cases für einen Test. */
class TestEnv(val clock: AppClock, start: LocalDate = TestData.MONDAY) {
    val settings = FakeSettingsRepository()
    val profile = FakeProfileRepository(start)
    val plan = FakePlanRepository(listOf(TestData.template(start)))
    val exercises = FakeExerciseRepository(TestData.exercises, TestData.stages)
    val maxTests = FakeMaxTestRepository()
    val gtg = FakeGtgRepository()
    val bus = DomainEventBus()

    val history = FakeTrainingHistoryRepository()
    val observeContext = ObservePlanContextUseCase(settings, profile, plan, exercises, clock, history)
    val ensureDay = EnsureTrainingDayUseCase(plan, observeContext, clock)
    val setManual = SetManualDayTypeUseCase(plan, observeContext, clock, bus)
    val undoManual = UndoManualAdjustmentUseCase(plan, observeContext, clock, bus)
    val saveTemplate = SaveWeekTemplateUseCase(plan, observeContext, clock, bus)
    val saveNote = SaveDayNoteUseCase(plan, observeContext)
    val logSet = LogGtgSetUseCase(gtg, exercises, maxTests, settings, clock, bus)
    val deleteSet = DeleteGtgSetUseCase(gtg, clock, bus)
    val observeGtg = ObserveGtgDayUseCase(observeContext, exercises, gtg, maxTests)
    val recordMax = RecordMaxTestUseCase(maxTests, exercises, settings, clock, bus)
    val changeStage = ChangeStageUseCase(exercises, maxTests, settings, clock, bus)
    val setItemStatus = SetItemStatusUseCase(plan, bus)
    val skipGtg = SkipGtgTodayUseCase(setItemStatus, clock)

    // M3
    val appointments = FakeAppointmentRepository(listOf(TestData.boxing))
    val reminderConfig = FakeReminderConfigRepository()
    val reminderLog = FakeReminderLogRepository()
    val activities = FakeActivityBlockRepository()
    val availability = AvailabilityInputSource(settings, reminderConfig, appointments, activities)
    val observeReminders = ObserveReminderPlanUseCase(clock, observeGtg, observeContext, availability, reminderLog, plan)
    val snooze = SnoozeGtgUseCase(plan, settings, availability, clock, bus)
    val suspendAppointment = SuspendAppointmentUseCase(appointments, clock, bus)
    val restoreAppointment = RestoreAppointmentUseCase(appointments, clock, bus)
    val rollover = DayRolloverUseCase(plan, ensureDay, clock, bus, observeContext, maxTests)
    val onboarding = CompleteOnboardingUseCase(profile, exercises, settings, clock, bus)

    // M5/M6
    val activityRepo = FakeActivityRepository()
    val warnings = FakeWarningRepository()
    val assessments = FakeAssessmentRepository()
    val sessions = FakeSessionRepository()
    val saveActivity = SaveActivityUseCase(activityRepo, clock, bus)
    val quickActivity = QuickActivityUseCase(activityRepo, clock, bus)
    val duplicateActivity = DuplicateLastActivityUseCase(activityRepo, clock, bus)
    val changeActivity = ChangeActivityUseCase(activityRepo, bus)
    val reconcile = ReconcileAdjustmentsUseCase(plan, activityRepo, appointments, settings, observeContext, clock)
    val autoActions = AutoAdjustmentActionsUseCase(plan, observeContext, clock, bus)
    val observePauses = ObservePausesUseCase(plan, settings, clock)
    val startPause = StartPauseUseCase(plan, settings, clock, bus)
    val endPause = EndPauseUseCase(plan, settings, clock, bus)
    val decideReentry = DecideReentryUseCase(plan, maxTests, observeContext, clock, bus)
    val observeWarnings = ObserveWeekWarningsUseCase(observeContext, activityRepo, appointments, sessions, assessments, warnings, clock)
    val reconcileWarnings = ReconcileWarningsUseCase(observeWarnings, observeContext, warnings, clock)
    val setWarningStatus = SetWarningStatusUseCase(warnings, observeContext, clock)
    val observeLogs = ObserveTrainingLogsUseCase(gtg, sessions, maxTests, activityRepo)
    val updateCompletion = UpdateCompletionUseCase(observeContext, observeLogs, plan)
    val observeHistory = ObserveHistoryUseCase(observeContext, observeLogs, clock)
    val recoveryHint = RecoveryHintUseCase(observeContext)

    // M7
    val swapDays = SwapDaysUseCase(plan, observeContext, observeWarnings, clock, bus)
    val deloadShift = DeloadShiftUseCase(plan, observeContext, clock, bus)
    val moveAppointment = MoveAppointmentUseCase(appointments, clock, bus)
    val stopwatch = StopwatchUseCase(activityRepo, clock, bus)
    val followup = ActivityFollowupUseCase(activityRepo, bus)
    val setOverride = SetSetSizeOverrideUseCase(exercises, clock, bus)
    val techCheck = TechCheckUseCase(observeGtg, plan, sessions, setOverride, clock, bus)
    val hintPlanning = HintPlanningUseCase(settings, observeContext, maxTests, activityRepo, clock)
    val shockLive = ShockLiveCounterUseCase(settings)
    val morningHint = MorningHintUseCase(observeContext)
    val weeklySummary = WeeklyReviewSummaryUseCase(observeContext, observeLogs, clock)
    val onboardingStage = OnboardingStageUseCase(exercises, maxTests, recordMax, clock, bus)
    val resetGroup = ResetSettingsGroupUseCase(settings, saveTemplate, bus)
    // M8
    val catalog = ExerciseCatalogUseCase(exercises, exercises, clock, bus)
}
