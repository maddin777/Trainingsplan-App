package de.martin.trainingsplan.domain.stats

import de.martin.trainingsplan.domain.activity.ActivityLoad
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.BssSession
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.LoadArea
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.SetLog
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.plan.DayProgram
import de.martin.trainingsplan.domain.plan.ProgramBlock
import java.time.LocalDate
import java.time.YearMonth

/** Protokolle eines Zeitraums (für Erledigungsgrad, Auswertungen, Verlauf). */
data class TrainingLogs(
    val gtgSets: List<GtgSet> = emptyList(),
    val shock: List<ShockSession> = emptyList(),
    val ladder: List<LadderSession> = emptyList(),
    val density: List<DensityBlock> = emptyList(),
    val bss: List<BssSession> = emptyList(),
    val maxTests: List<MaxTest> = emptyList(),
    val activities: List<ActivityEntry> = emptyList(),
    val setLogs: List<SetLog> = emptyList(),
) {
    fun on(date: LocalDate) = TrainingLogs(
        gtgSets.filter { it.date == date }, shock.filter { it.date == date }, ladder.filter { it.date == date },
        density.filter { it.date == date }, bss.filter { it.date == date }, maxTests.filter { it.date == date },
        activities.filter { it.date == date }, setLogs.filter { it.date == date },
    )

    fun between(from: LocalDate, to: LocalDate): TrainingLogs {
        fun LocalDate.inRange() = !isBefore(from) && !isAfter(to)
        return TrainingLogs(
            gtgSets.filter { it.date.inRange() }, shock.filter { it.date.inRange() }, ladder.filter { it.date.inRange() },
            density.filter { it.date.inRange() }, bss.filter { it.date.inRange() }, maxTests.filter { it.date.inRange() },
            activities.filter { it.date.inRange() }, setLogs.filter { it.date.inRange() },
        )
    }

    val isEmpty: Boolean
        get() = gtgSets.isEmpty() && shock.isEmpty() && ladder.isEmpty() && density.isEmpty() && bss.isEmpty() &&
            maxTests.isEmpty() && activities.isEmpty() && setLogs.isEmpty()
}

/**
 * /PF5860/ Erledigungsgrad eines Tages: Elemente = Blöcke des effektiven Programms ohne entfallene Blöcke und ohne
 * TECH_CHECK/Ruhetag-Inhalte. GtG je Übung `min(1, done / m)`; Sitzungsblöcke 1 bei COMPLETED (bzw. Status DONE),
 * 0,5 bei ABORTED mit ≥ 1 Satz, sonst 0; SKIPPED_TODAY zählt 0. Ruhetag und Pausentag → kein Wert (null).
 * Erfüllt /LF470/, /LD060/, /LF100/.
 */
object CompletionCalculator {

    fun compute(program: DayProgram, logs: TrainingLogs): Double? {
        if (program.effective.paused || program.effective.type == null) return null
        val values = mutableListOf<Double>()
        program.blocks.forEach { b ->
            when (b) {
                is ProgramBlock.Gtg -> b.items.forEach { item ->
                    if (item.status == ItemStatus.SKIPPED_TODAY || item.status == ItemStatus.DROPPED) {
                        values += 0.0
                    } else {
                        val done = logs.gtgSets.count { it.exerciseId == item.exerciseId && it.date == program.date }
                        val m = item.target.fulfilledAt.coerceAtLeast(1)
                        values += minOf(1.0, done.toDouble() / m)
                    }
                }
                is ProgramBlock.Shock, is ProgramBlock.Ladder, is ProgramBlock.Bss, is ProgramBlock.Density, is ProgramBlock.SetBlock ->
                    values += sessionValue(b, logs.on(program.date))
                else -> Unit // TECH_CHECK und Ruhetag-Inhalte zählen nicht
            }
        }
        if (values.isEmpty()) return null
        return values.average()
    }

    private fun sessionValue(b: ProgramBlock, logs: TrainingLogs): Double {
        if (b.status == ItemStatus.DONE) return 1.0
        if (b.status == ItemStatus.SKIPPED_TODAY) return 0.0
        if (b is ProgramBlock.SetBlock) {
            val done = logs.setLogs.count { it.itemKey == b.itemKey }
            return if (done >= b.sets) 1.0 else if (done > 0) 0.5 else 0.0
        }
        val statuses: List<Pair<SessionStatus, Boolean>> = when (b.itemKey) {
            ItemKeys.SHOCK -> logs.shock.map { it.status to it.sets.isNotEmpty() }
            ItemKeys.LADDER -> logs.ladder.map { s -> s.status to s.movements.any { m -> m.ladders.any { it.rungs.isNotEmpty() } } }
            ItemKeys.BSS -> logs.bss.map { it.status to it.sets.isNotEmpty() }
            ItemKeys.DENSITY -> logs.density.map { it.status to it.sets.isNotEmpty() }
            else -> emptyList()
        }
        return when {
            statuses.any { it.first == SessionStatus.COMPLETED } -> 1.0
            statuses.any { it.first == SessionStatus.ABORTED && it.second } -> 0.5
            else -> 0.0
        }
    }
}

/** Summen der Fremdeinheiten eines Zeitraums (/LF536/, /LF538/). */
data class ActivityTotals(
    val count: Int,
    val durationMin: Int,
    val distanceM: Int,
    /** Bereich → höchste wirksame Belastung. */
    val areas: Map<LoadArea, LoadLevel>,
) {
    companion object {
        val EMPTY = ActivityTotals(0, 0, 0, emptyMap())

        fun of(entries: List<ActivityEntry>, templates: Map<String, ActivityTemplate>): ActivityTotals {
            val counted = entries.filter { it.counts }
            val areas = mutableMapOf<LoadArea, LoadLevel>()
            counted.forEach { e ->
                val t = templates[e.templateId] ?: return@forEach
                val eff = ActivityLoad.effective(t.profile, e.intensity)
                LoadArea.entries.forEach { a ->
                    val l = eff[a]
                    if (l != LoadLevel.NONE && (areas[a]?.level ?: -1) < l.level) areas[a] = l
                }
            }
            return ActivityTotals(
                count = counted.size,
                durationMin = counted.sumOf { it.durationMin ?: templates[it.templateId]?.typicalDurationMin ?: 0 },
                distanceM = counted.sumOf { it.distanceM ?: 0 },
                areas = areas,
            )
        }
    }
}

/** Zusammenfassung eines Zeitraums (Woche, Zwischenauswertung, Tageszusammenfassung; /PF5870/). */
data class PeriodSummary(
    val from: LocalDate,
    val to: LocalDate,
    /** GtG-Sätze je Übung. */
    val gtgSets: Map<String, Int>,
    /** Leiter-Wiederholungen je Bewegung (abgeschlossene und abgebrochene Sitzungen). */
    val ladderReps: Map<Movement, Int>,
    /** Gültige Dichteblock-Sätze je Übung. */
    val densitySets: Map<String, Int>,
    val shockSessions: Int,
    val shockSets: Int,
    val bssSets: Int,
    val maxTests: List<MaxTest>,
    val activities: ActivityTotals,
)

object Summaries {

    fun of(from: LocalDate, to: LocalDate, logs: TrainingLogs, templates: Map<String, ActivityTemplate>, countActivity: (ActivityEntry) -> Boolean = { true }): PeriodSummary {
        val l = logs.between(from, to)
        return PeriodSummary(
            from = from,
            to = to,
            gtgSets = l.gtgSets.groupingBy { it.exerciseId }.eachCount(),
            ladderReps = l.ladder.flatMap { it.movements }.groupBy { it.movement }
                .mapValues { (_, ms) -> ms.sumOf { m -> m.ladders.sumOf { it.repsDone } } },
            densitySets = l.density.groupBy { it.exerciseId }.mapValues { (_, bs) -> bs.sumOf { b -> b.sets.count { it.counts } } },
            shockSessions = l.shock.count { it.sets.isNotEmpty() },
            shockSets = l.shock.sumOf { it.sets.size },
            bssSets = l.bss.sumOf { it.sets.size },
            maxTests = l.maxTests.sortedBy { it.performedAt },
            activities = ActivityTotals.of(l.activities.filter(countActivity), templates),
        )
    }
}

/** Datenpunkt einer Verlaufsreihe (/PF5880/). */
data class SeriesPoint(val date: LocalDate, val value: Double, val marker: Boolean = false)

/** Zeitraum der Diagramme (/PF5880/). */
enum class ChartRange(val days: Long?) { WEEKS_4(28), MONTHS_3(91), YEAR_1(365), ALL(null) }

/**
 * /PF5880/ Verlaufsreihen je Übung: Max (Stufenwechsel als Markierung), Satzgröße, verteilte Sätze je Tag,
 * Leiter-Wdh. je Sitzung, Dichteblock-Sätze je Block, Schock-Sätze je Sitzung. Erfüllt /LF472/, /LF476/, /LZ070/.
 */
object ProgressSeries {

    fun maxSeries(exerciseId: String, tests: List<MaxTest>): List<SeriesPoint> {
        val own = tests.filter { it.exerciseId == exerciseId }.sortedBy { it.performedAt }
        return own.mapIndexed { i, t -> SeriesPoint(t.date, t.cleanReps.toDouble(), marker = i > 0 && own[i - 1].stageId != t.stageId) }
    }

    fun setSizeSeries(exerciseId: String, tests: List<MaxTest>): List<SeriesPoint> =
        tests.filter { it.exerciseId == exerciseId }.sortedBy { it.performedAt }.map { SeriesPoint(it.date, it.computedSetSize.toDouble()) }

    fun gtgPerDay(exerciseId: String, sets: List<GtgSet>): List<SeriesPoint> =
        sets.filter { it.exerciseId == exerciseId }.groupingBy { it.date }.eachCount().toSortedMap().map { (d, n) -> SeriesPoint(d, n.toDouble()) }

    fun ladderReps(movement: Movement, sessions: List<LadderSession>): List<SeriesPoint> = sessions
        .filter { it.status != SessionStatus.RUNNING }
        .sortedBy { it.startedAt }
        .mapNotNull { s ->
            val ms = s.movements.filter { it.movement == movement }
            if (ms.isEmpty()) null else SeriesPoint(s.date, ms.sumOf { m -> m.ladders.sumOf { it.repsDone } }.toDouble())
        }

    fun densitySets(exerciseId: String, blocks: List<DensityBlock>): List<SeriesPoint> = blocks
        .filter { it.exerciseId == exerciseId && it.status == SessionStatus.COMPLETED }
        .sortedBy { it.startedAt }
        .map { b -> SeriesPoint(b.date, b.sets.count { it.counts }.toDouble()) }

    fun shockSets(exerciseId: String, sessions: List<ShockSession>): List<SeriesPoint> = sessions
        .filter { it.exerciseId == exerciseId && it.sets.isNotEmpty() }
        .sortedBy { it.startedAt }
        .map { SeriesPoint(it.date, it.sets.size.toDouble()) }

    fun clip(points: List<SeriesPoint>, range: ChartRange, today: LocalDate): List<SeriesPoint> =
        range.days?.let { d -> points.filter { !it.date.isBefore(today.minusDays(d - 1)) } } ?: points
}

/** /PF5880/ /LF538/ Statistik je Aktivitätsart je Woche oder Monat. */
data class ActivityPeriodStat(val label: String, val templateId: String, val count: Int, val durationMin: Int, val distanceM: Int)

object ActivityStats {

    fun perMonth(entries: List<ActivityEntry>, templates: Map<String, ActivityTemplate>): List<ActivityPeriodStat> = entries
        .filter { it.counts }
        .groupBy { YearMonth.from(it.date) to it.templateId }
        .map { (k, es) ->
            ActivityPeriodStat(
                k.first.toString(), k.second, es.size,
                es.sumOf { it.durationMin ?: templates[it.templateId]?.typicalDurationMin ?: 0 }, es.sumOf { it.distanceM ?: 0 },
            )
        }
        .sortedWith(compareByDescending<ActivityPeriodStat> { it.label }.thenBy { it.templateId })

    fun perWeek(entries: List<ActivityEntry>, templates: Map<String, ActivityTemplate>, weekStart: (LocalDate) -> LocalDate): List<ActivityPeriodStat> = entries
        .filter { it.counts }
        .groupBy { weekStart(it.date) to it.templateId }
        .map { (k, es) ->
            ActivityPeriodStat(
                k.first.toString(), k.second, es.size,
                es.sumOf { it.durationMin ?: templates[it.templateId]?.typicalDurationMin ?: 0 }, es.sumOf { it.distanceM ?: 0 },
            )
        }
        .sortedWith(compareByDescending<ActivityPeriodStat> { it.label }.thenBy { it.templateId })
}
