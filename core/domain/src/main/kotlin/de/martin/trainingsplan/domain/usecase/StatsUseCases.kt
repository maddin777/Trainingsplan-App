package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.AssessmentContext
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.SelfAssessment
import de.martin.trainingsplan.domain.model.WeekReview
import de.martin.trainingsplan.domain.plan.PlanContext
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AssessmentRepository
import de.martin.trainingsplan.domain.repo.GtgRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.stats.CompletionCalculator
import de.martin.trainingsplan.domain.stats.TrainingLogs
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject

/** Beobachtet alle Protokolle eines Zeitraums (/PF5860/–/PF5880/). */
class ObserveTrainingLogsUseCase @Inject constructor(
    private val gtgRepo: GtgRepository,
    private val sessionRepo: SessionRepository,
    private val maxTestRepo: MaxTestRepository,
    private val activityRepo: ActivityRepository,
) {
    operator fun invoke(from: LocalDate, to: LocalDate): Flow<TrainingLogs> {
        val sessions = combine(
            sessionRepo.observeShockBetween(from, to),
            sessionRepo.observeLadderBetween(from, to),
            sessionRepo.observeDensityBetween(from, to),
            sessionRepo.observeBssBetween(from, to),
        ) { s, l, d, b -> TrainingLogs(shock = s, ladder = l, density = d, bss = b) }
        val withSets = combine(sessions, sessionRepo.observeSetLogs(from, to)) { s, sets -> s.copy(setLogs = sets) }
        return combine(gtgRepo.observeSets(from, to), withSets, maxTestRepo.observeMaxTests(), activityRepo.observeEntries(from, to)) { g, s, m, a ->
            s.copy(gtgSets = g, maxTests = m.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }, activities = a)
        }
    }

    suspend fun snapshot(from: LocalDate, to: LocalDate): TrainingLogs = invoke(from, to).first()
}

/** Ein Tag im Verlauf (/PF6300/): Tagestyp, Erledigungsgrad, Fremdeinheiten, Anpassungen, Notiz. */
data class HistoryDay(
    val date: LocalDate,
    val planned: DayType,
    val effective: DayType?,
    val paused: Boolean,
    val isDeload: Boolean,
    /** null = Ruhe-/Pausentag bzw. Zukunft. */
    val completion: Double?,
    val activities: List<ActivityEntry>,
    val adjustments: List<DayAdjustment>,
    val note: String?,
    val hasLogs: Boolean,
)

object HistoryAssembler {
    fun days(ctx: PlanContext, from: LocalDate, to: LocalDate, today: LocalDate, logs: TrainingLogs): List<HistoryDay> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { d ->
            val program = ctx.program(d)
            val dayLogs = logs.on(d)
            HistoryDay(
                date = d,
                planned = program.effective.planned,
                effective = program.effective.type,
                paused = program.effective.paused,
                isDeload = program.isDeload,
                completion = if (d.isAfter(today)) null else CompletionCalculator.compute(program, logs),
                activities = dayLogs.activities,
                adjustments = ctx.adjustmentsOn(d),
                note = ctx.trainingDay(d)?.note,
                hasLogs = !dayLogs.isEmpty,
            )
        }.toList()
}

/** /PF6300/ Kalender/Liste des Verlaufs. Erfüllt /LF470/, /LF534/. */
class ObserveHistoryUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
    private val observeLogs: ObserveTrainingLogsUseCase,
    private val clock: AppClock,
) {
    operator fun invoke(from: LocalDate, to: LocalDate): Flow<List<HistoryDay>> =
        combine(observeContext(from, to), observeLogs(from, to)) { ctx, logs -> HistoryAssembler.days(ctx, from, to, clock.today(), logs) }
}

/** /PF5860/ Pipeline-Schritt: `training_day.completion` (Cache) für ein Datum aktualisieren. */
class UpdateCompletionUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
    private val observeLogs: ObserveTrainingLogsUseCase,
    private val planRepo: PlanRepository,
) {
    suspend operator fun invoke(date: LocalDate) {
        if (planRepo.getTrainingDay(date) == null) return
        val ctx = observeContext.snapshot(date, date)
        planRepo.updateCompletion(date, CompletionCalculator.compute(ctx.program(date), observeLogs.snapshot(date, date)))
    }
}

/**
 * /PF5660/ Gelenk-/Ermüdungsabfrage (Ellbogen, Brust, Schultern 1–5) und /PF4220/ Notiz der Wochenauswertung.
 * Erfüllt /LF432/, /LF434/, /LF474/.
 */
class SaveAssessmentUseCase @Inject constructor(
    private val assessmentRepo: AssessmentRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun joints(date: LocalDate, context: AssessmentContext, elbows: Int?, chest: Int?, shoulders: Int?): SelfAssessment? {
        if (listOfNotNull(elbows, chest, shoulders).any { it !in 1..5 }) return null
        if (elbows == null && chest == null && shoulders == null) return null
        val a = SelfAssessment(Ids.newId(), date, clock.now(), context, elbows, chest, shoulders)
        assessmentRepo.add(a)
        bus.emit(DomainEvent.SessionChanged(date))
        return a
    }

    suspend fun reviewNote(weekStart: LocalDate, note: String?, completed: Boolean) {
        assessmentRepo.saveReview(WeekReview(weekStart, if (completed) clock.now() else null, note?.take(2000)?.ifBlank { null }))
    }
}
