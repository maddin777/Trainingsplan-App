package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.adjust.AdjustmentReconciler
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.SelfAssessment
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.WarningEvent
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.plan.PlanContext
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.AssessmentRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.repo.WarningRepository
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.warning.DetectedWarning
import de.martin.trainingsplan.domain.warning.WarningChange
import de.martin.trainingsplan.domain.warning.WarningDay
import de.martin.trainingsplan.domain.warning.WarningEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import javax.inject.Inject

/** Warnung zur Anzeige (Heute/Woche): erkannte Regel + gespeicherter Status. */
data class WarningView(
    val type: WarningType,
    val date: LocalDate,
    val dedupeKey: String,
    val status: WarningStatus,
    val context: Map<String, String>,
) {
    val highlighted: Boolean get() = status == WarningStatus.OPEN
}

/** Baut die Tagesfakten für die [WarningEngine] (/PF5670/). */
object WarningInputs {
    fun days(
        ctx: PlanContext,
        from: LocalDate,
        to: LocalDate,
        today: LocalDate,
        entries: List<ActivityEntry>,
        appointments: List<FixedAppointment>,
        exceptions: List<AppointmentException>,
        shock: List<ShockSession>,
        assessments: List<SelfAssessment>,
    ): List<WarningDay> = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { d ->
        val program = ctx.program(d)
        val eff = program.effective
        val done = shock.any { it.date == d && it.sets.isNotEmpty() }
        val shockBlock = program.blocks.filterIsInstance<ProgramBlock.Shock>().firstOrNull()
        // /PF5520/ geplante, nicht entfallene/ausgelassene Blöcke der restlichen Tage (heute und später)
        val planned = !d.isBefore(today) && !done && shockBlock != null &&
            shockBlock.status != ItemStatus.SKIPPED_TODAY && shockBlock.status != ItemStatus.DROPPED
        WarningDay(
            date = d,
            effectiveType = eff.type,
            paused = eff.paused,
            shockPlanned = planned,
            shockDone = done,
            appointment = AdjustmentReconciler.appointmentTakesPlace(d, appointments, exceptions),
            activities = entries.filter { it.date == d },
            rirValues = assessments.filter { it.date == d }.mapNotNull { it.rir },
        )
    }.toList()

    fun contextJson(map: Map<String, String>): String = JsonObject(map.mapValues { JsonPrimitive(it.value) }).toString()

    fun parseContext(json: String): Map<String, String> = runCatching {
        Json.parseToJsonElement(json).jsonObject.mapValues { it.value.jsonPrimitive.content }
    }.getOrDefault(emptyMap())
}

/**
 * /PF5670/ Beobachtet die Warnungen einer Woche: Regeln werden live ausgewertet (auch für Zukunftswochen), der
 * Status kommt aus `warning_event`; IGNORED wird ausgeblendet. Erfüllt /LF440/–/LF464/, /LB020/.
 */
class ObserveWeekWarningsUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
    private val activityRepo: ActivityRepository,
    private val appointmentRepo: AppointmentRepository,
    private val sessionRepo: SessionRepository,
    private val assessmentRepo: AssessmentRepository,
    private val warningRepo: WarningRepository,
    private val clock: AppClock,
) {
    operator fun invoke(weekStart: LocalDate): Flow<List<WarningView>> {
        val from = weekStart.minusDays(1)
        val to = weekStart.plusDays(7)
        val facts = combine(
            activityRepo.observeEntries(from, to),
            appointmentRepo.observeFixedAppointments(),
            appointmentRepo.observeExceptions(from.minusDays(7), to.plusDays(7)),
            sessionRepo.observeShockBetween(from, to),
            assessmentRepo.observe(from, to),
        ) { e, a, x, s, r -> Facts(e, a, x, s, r) }
        return combine(observeContext(from, to), facts, warningRepo.observe(from, to)) { ctx, f, stored ->
            val days = WarningInputs.days(ctx, from, to, clock.today(), f.entries, f.appointments, f.exceptions, f.shock, f.assessments)
            val detected = WarningEngine.detect(weekStart, days, ctx.settings)
            val byKey = stored.associateBy { it.dedupeKey }
            detected.mapNotNull { w ->
                val status = byKey[w.dedupeKey]?.status?.takeIf { it != WarningStatus.RESOLVED } ?: WarningStatus.OPEN
                if (status == WarningStatus.IGNORED) null else WarningView(w.type, w.date, w.dedupeKey, status, w.context)
            }
        }
    }

    private data class Facts(
        val entries: List<ActivityEntry>,
        val appointments: List<FixedAppointment>,
        val exceptions: List<AppointmentException>,
        val shock: List<ShockSession>,
        val assessments: List<SelfAssessment>,
    )

    suspend fun detect(weekStart: LocalDate): List<DetectedWarning> {
        val from = weekStart.minusDays(1)
        val to = weekStart.plusDays(7)
        val ctx = observeContext.snapshot(from, to)
        val days = WarningInputs.days(
            ctx, from, to, clock.today(),
            activityRepo.observeEntries(from, to).first(),
            appointmentRepo.observeFixedAppointments().first(),
            appointmentRepo.observeExceptions(from.minusDays(7), to.plusDays(7)).first(),
            sessionRepo.observeShockBetween(from, to).first(),
            assessmentRepo.observe(from, to).first(),
        )
        return WarningEngine.detect(weekStart, days, ctx.settings)
    }
}

/**
 * /PF5680/ Pipeline-Schritt: Lebenszyklus der Warnungen der laufenden Woche in `warning_event` abgleichen
 * (neu → OPEN, entfallen → RESOLVED, IGNORED bleibt).
 */
class ReconcileWarningsUseCase @Inject constructor(
    private val observeWarnings: ObserveWeekWarningsUseCase,
    private val observeContext: ObservePlanContextUseCase,
    private val warningRepo: WarningRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(): List<WarningChange> {
        val today = clock.today()
        val weekStart = observeContext.snapshot(today, today).weekCalc.weekStart(today)
        val detected = observeWarnings.detect(weekStart)
        val existing = warningRepo.between(weekStart.minusDays(1), weekStart.plusDays(7))
        val changes = WarningEngine.lifecycle(weekStart, detected, existing, clock.now(), Ids::newId, WarningInputs::contextJson)
        changes.forEach { c ->
            when (c) {
                is WarningChange.Insert -> warningRepo.insert(c.event)
                is WarningChange.SetStatus -> warningRepo.setStatus(c.id, c.status, c.resolvedAt)
            }
        }
        return changes
    }
}

/** /PF5680/ „Verstanden" → ACKNOWLEDGED, „Nicht mehr zeigen" → IGNORED (auch für Zukunftswochen). */
class SetWarningStatusUseCase @Inject constructor(
    private val warningRepo: WarningRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
) {
    suspend operator fun invoke(view: WarningView, status: WarningStatus) {
        val existing = warningRepo.between(view.date.minusDays(8), view.date.plusDays(8)).firstOrNull { it.dedupeKey == view.dedupeKey }
        if (existing != null) {
            warningRepo.setStatus(existing.id, status, null)
        } else {
            val ws = observeContext.snapshot(view.date, view.date).weekCalc.weekStart(view.date)
            warningRepo.insert(
                WarningEvent(Ids.newId(), view.type, view.date, ws, view.dedupeKey, WarningInputs.contextJson(view.context), status, clock.now()),
            )
        }
    }
}
