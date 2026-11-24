package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.PauseOrigin
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.model.ReentryDecision
import de.martin.trainingsplan.domain.pause.EndPauseResult
import de.martin.trainingsplan.domain.pause.PausePolicy
import de.martin.trainingsplan.domain.pause.ReentrySuggestion
import de.martin.trainingsplan.domain.plan.DayProgramBuilder
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject

/** Ergebnis eines Pausen-Schreibvorgangs. */
enum class PauseWriteResult { OK, OVERLAP, INVALID }

/** Zustand für Heute / Pause-Screen. */
data class PauseOverview(
    val activePause: Pause?,
    val activeReduced: Pause?,
    val reentry: ReentrySuggestion?,
    val all: List<Pause>,
)

/** Beobachtet aktive Pause, reduzierten Modus und offenen Wiedereinstieg (/PF6380/). */
class ObservePausesUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
) {
    operator fun invoke(date: LocalDate = clock.today()): Flow<PauseOverview> =
        combine(planRepo.observePauses(), settingsRepo.observe()) { pauses, s ->
            val reentry = if (s[SettingsCatalog.pauseReentrySuggestion]) {
                PausePolicy.pendingReentry(pauses, date, s[SettingsCatalog.pauseReentryTiers], s[SettingsCatalog.pauseReentryDurationDays])
            } else {
                null
            }
            PauseOverview(PausePolicy.activePause(pauses, date), PausePolicy.activeReduced(pauses, date), reentry, pauses.sortedByDescending { it.startDate })
        }
}

/**
 * /PF5810/ /PF5830/ Pause bzw. reduzierten Modus starten: „ab sofort" (`start = heute`), Zeitraum oder unbefristet;
 * Grund + Freitext; `counters_mode` = Momentaufnahme /LE991/. Zeiträume gleicher Art überlappen nicht.
 * Bereits Erledigtes bleibt gespeichert. Erfüllt /LF552/, /LF556/, /LB380/.
 */
class StartPauseUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend fun pause(start: LocalDate, end: LocalDate?, reason: PauseReason, text: String?): PauseWriteResult =
        write(PauseKind.PAUSE, start, end, reason, text, null)

    suspend fun reduced(start: LocalDate, end: LocalDate?, pct: Int, reason: PauseReason = PauseReason.OTHER, text: String? = null): PauseWriteResult {
        if (!PausePolicy.validPct(pct)) return PauseWriteResult.INVALID
        return write(PauseKind.REDUCED, start, end, reason, text, pct)
    }

    private suspend fun write(kind: PauseKind, start: LocalDate, end: LocalDate?, reason: PauseReason, text: String?, pct: Int?): PauseWriteResult {
        if (end != null && end.isBefore(start)) return PauseWriteResult.INVALID
        if (start.isBefore(clock.today())) return PauseWriteResult.INVALID
        val p = Pause(
            id = Ids.newId(),
            kind = kind,
            startDate = start,
            endDate = end,
            volumeFactorPct = pct,
            countersMode = settingsRepo.current()[SettingsCatalog.pauseCountersMode].name,
            reasonCategory = reason,
            reason = text?.take(500)?.ifBlank { null },
            origin = PauseOrigin.USER,
            startedAt = clock.now(),
        )
        if (PausePolicy.overlaps(p, planRepo.observePauses().first())) return PauseWriteResult.OVERLAP
        planRepo.savePause(p)
        bus.emit(DomainEvent.PauseChanged)
        return PauseWriteResult.OK
    }
}

/**
 * /PF5820/ Pause bzw. reduzierten Modus beenden: `end_date = gestern` (heute ist wieder Trainingstag), am Starttag →
 * löschen. Liefert ggf. den Wiedereinstieg-Vorschlag (/LE993/, /LE995/).
 */
class EndPauseUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(id: String): ReentrySuggestion? {
        val pause = planRepo.observePauses().first().firstOrNull { it.id == id } ?: return null
        val today = clock.today()
        val result = PausePolicy.end(pause, today)
        val suggestion = when (result) {
            is EndPauseResult.Deleted -> {
                planRepo.deletePause(result.id)
                null
            }
            is EndPauseResult.Ended -> {
                planRepo.savePause(result.pause)
                val s = settingsRepo.current()
                if (s[SettingsCatalog.pauseReentrySuggestion]) {
                    PausePolicy.suggestion(result.pause, s[SettingsCatalog.pauseReentryTiers], s[SettingsCatalog.pauseReentryDurationDays])
                } else {
                    null
                }
            }
        }
        bus.emit(DomainEvent.PauseChanged)
        return suggestion
    }
}

/**
 * /PF5820/ Wiedereinstieg-Entscheidung: Übernehmen/Anpassen → reduzierter Modus (origin REENTRY) ab heute für
 * `days` Tage mit `pct`; bei `maxTest` je GtG- und Dichteblock-Übung `max_test_request (REENTRY)`.
 * Ablehnen → nur Entscheidung speichern. Erfüllt /LF554/.
 */
class DecideReentryUseCase @Inject constructor(
    private val planRepo: PlanRepository,
    private val maxTestRepo: MaxTestRepository,
    private val observeContext: ObservePlanContextUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(pauseId: String, decision: ReentryDecision, pct: Int, days: Int, maxTest: Boolean): Boolean {
        if (decision == ReentryDecision.DECLINED) return decide(pauseId, decision, 100, 1, false)
        return decide(pauseId, decision, pct, days, maxTest)
    }

    private suspend fun decide(pauseId: String, decision: ReentryDecision, pct: Int, days: Int, maxTest: Boolean): Boolean {
        val pauses = planRepo.observePauses().first()
        val pause = pauses.firstOrNull { it.id == pauseId } ?: return false
        val today = clock.today()
        if (decision != ReentryDecision.DECLINED) {
            if (!PausePolicy.validPct(pct) || days !in 1..28) return false
            // Höchstens ein reduzierter Modus: ein aktiver wird zum Vortag beendet bzw. gelöscht.
            pauses.filter { it.kind == PauseKind.REDUCED && (it.endDate == null || !it.endDate.isBefore(today)) }.forEach { r ->
                when (val res = PausePolicy.end(r, today)) {
                    is EndPauseResult.Deleted -> planRepo.deletePause(res.id)
                    is EndPauseResult.Ended -> planRepo.savePause(res.pause)
                }
            }
            planRepo.savePause(
                Pause(
                    id = Ids.newId(), kind = PauseKind.REDUCED, startDate = today, endDate = today.plusDays(days - 1L),
                    volumeFactorPct = pct, countersMode = pause.countersMode, reasonCategory = pause.reasonCategory,
                    origin = PauseOrigin.REENTRY, reentryOf = pause.id, startedAt = clock.now(),
                ),
            )
            if (maxTest) requestMaxTests(today, MaxTestReason.REENTRY)
        }
        planRepo.savePause(pause.copy(reentryDecision = decision))
        bus.emit(DomainEvent.PauseChanged)
        return true
    }

    /** Je aktiver GtG-Übung und je Dichteblock-Übung der gültigen Vorlage eine Anforderung (ohne Duplikat). */
    private suspend fun requestMaxTests(today: LocalDate, reason: MaxTestReason) {
        MaxTestPlanning.request(observeContext.snapshot(today, today), today, reason, maxTestRepo)
    }
}

/** /PF5240/ /PF5820/ Übungen, für die nach Deload bzw. Wiedereinstieg ein Max-Test angefordert wird. */
object MaxTestPlanning {
    /** Je aktiver GtG-Übung und je Übung, die in der gültigen Vorlage als Dichteblock-Übung vorkommt. */
    fun exercisesToTest(ctx: de.martin.trainingsplan.domain.plan.PlanContext, date: LocalDate): List<String> {
        val gtg = DayProgramBuilder.gtgExercises(ctx.allExercises).map { it.id }
        val template = ctx.planResolver.templateFor(date)
        val density = template?.days?.values.orEmpty()
            .filter { it.densityMode != de.martin.trainingsplan.domain.model.DensityMode.NONE }
            .flatMap { listOfNotNull(it.densityExerciseId, it.densityAltExerciseId) }
        return (gtg + density).distinct().filter { id -> ctx.exercise(id)?.active == true }
    }

    /** Legt fehlende Anforderungen an (keine zweite offene Anforderung gleichen Grundes je Übung). */
    suspend fun request(ctx: de.martin.trainingsplan.domain.plan.PlanContext, date: LocalDate, reason: MaxTestReason, repo: MaxTestRepository): List<String> =
        exercisesToTest(ctx, date).filter { exId ->
            val missing = repo.openRequests(exId).none { it.reason == reason }
            if (missing) repo.addRequest(MaxTestRequest(Ids.newId(), exId, reason, date, null, null))
            missing
        }
}
