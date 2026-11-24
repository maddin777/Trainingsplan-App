package de.martin.trainingsplan.domain.gtg

import de.martin.trainingsplan.domain.settings.ReminderStrategy
import de.martin.trainingsplan.domain.time.TimeInterval
import de.martin.trainingsplan.domain.time.ZonedIntervals
import java.time.Duration
import java.time.Instant

/** Planungsstand einer Übung (/PF5340/). */
data class ReminderExercise(
    val exerciseId: String,
    /** Offener Rest `r = n − done`. */
    val remaining: Int,
    val lastSetAt: Instant?,
    val lastReminderAt: Instant?,
    val snoozedUntil: Instant?,
    /** SKIPPED_TODAY / DROPPED → keine Erinnerungen. */
    val skipped: Boolean = false,
)

/** Ein Alarmzeitpunkt mit allen Übungen, die dann erinnert werden (zusammengelegt ≤ 10 Min). */
data class PlannedReminder(val at: Instant, val exerciseIds: List<String>)

data class ReminderPlan(
    val reminders: List<PlannedReminder>,
    /** Sätze ohne Erinnerung („noch 3 Sätze ohne Erinnerung – Zeitfenster zu knapp"). */
    val unscheduledSets: Int,
) {
    val next: PlannedReminder? get() = reminders.firstOrNull()

    companion object {
        val EMPTY = ReminderPlan(emptyList(), 0)
    }
}

/**
 * /PF5340/ Erinnerungsplanung nach /LE948/:
 * `earliest = max(now, letzterSatz + gap, letzteErinnerung + gap, snoozedUntil)`.
 * **gleichmäßig:** `T` = verfügbare Zeit ab `earliest`, `k = min(r, floor(T/gap) + 1)`, Punkte bei
 * `(i + 0,5) · T / k` auf der verketteten Zeitachse, auf 5 Min gerundet, Mindestabstand erzwungen
 * (zu späte Punkte entfallen). **feste Uhrzeiten:** je Fenster Beginn + j · gap, Fenster reihum, Punkte in
 * Ruhe-/Sperrzeit oder vor `earliest` entfallen. **nur morgens:** keine Satz-Erinnerungen.
 * Erinnerungen verschiedener Übungen ≤ 10 Min auseinander → auf den späteren Zeitpunkt zusammengelegt.
 * Erfüllt /LF270/, /LF290/, /LZ030/, /LE948/.
 */
object GtgReminderPlanner {

    val MERGE_WINDOW: Duration = Duration.ofMinutes(10)
    private const val ROUND_MIN = 5L

    /**
     * @param available verfügbare Zeit des Tages (bereits ab `now`, /PF5330/)
     * @param windows Zeitfenster des Tages als Intervalle (nur für FIXED_TIMES)
     */
    fun plan(
        now: Instant,
        exercises: List<ReminderExercise>,
        available: List<TimeInterval>,
        windows: List<TimeInterval>,
        strategy: ReminderStrategy,
        gapMin: Int,
    ): ReminderPlan {
        if (strategy == ReminderStrategy.MORNING_ONLY) return ReminderPlan.EMPTY
        val gap = Duration.ofMinutes(gapMin.toLong())
        var unscheduled = 0
        val points = mutableListOf<Pair<Instant, String>>()
        for (e in exercises) {
            if (e.skipped || e.remaining <= 0) continue
            val earliest = listOfNotNull(now, e.lastSetAt?.plus(gap), e.lastReminderAt?.plus(gap), e.snoozedUntil).max()
            val avail = ZonedIntervals.clipStart(available, earliest)
            val times = when (strategy) {
                ReminderStrategy.EVEN -> even(avail, e.remaining, gap)
                ReminderStrategy.FIXED_TIMES -> fixed(windows, avail, earliest, e.remaining, gap)
                ReminderStrategy.MORNING_ONLY -> emptyList()
            }
            unscheduled += e.remaining - times.size
            points += times.map { it to e.exerciseId }
        }
        return ReminderPlan(merge(points), unscheduled)
    }

    /** Gleichmäßige Verteilung von bis zu `r` Punkten über die verkettete Zeitachse. */
    fun even(avail: List<TimeInterval>, r: Int, gap: Duration): List<Instant> {
        val total = ZonedIntervals.total(avail)
        if (total.isZero || avail.isEmpty()) return emptyList()
        val k = minOf(r.toLong(), total.toMillis() / gap.toMillis() + 1).toInt()
        val result = mutableListOf<Instant>()
        for (i in 0 until k) {
            val offset = Duration.ofMillis(((2L * i + 1) * total.toMillis()) / (2L * k))
            val raw = ZonedIntervals.pointAt(avail, offset) ?: continue
            val rounded = roundTo5(raw)
            var p = if (ZonedIntervals.isAvailable(avail, rounded)) rounded else raw
            val prev = result.lastOrNull()
            if (prev != null && p.isBefore(prev.plus(gap))) {
                p = ZonedIntervals.firstAvailableAtOrAfter(avail, prev.plus(gap)) ?: break
            }
            if (!ZonedIntervals.isAvailable(avail, p)) continue
            result += p
        }
        return result
    }

    /** Feste Uhrzeiten: Fensterbeginn + j · gap, Fenster reihum, bis `r` Punkte verteilt sind. */
    fun fixed(windows: List<TimeInterval>, avail: List<TimeInterval>, earliest: Instant, r: Int, gap: Duration): List<Instant> {
        val perWindow = windows.sortedBy { it.start }.map { w ->
            generateSequence(w.start) { it.plus(gap) }.takeWhile { it.isBefore(w.end) }.toList()
        }
        val maxJ = perWindow.maxOfOrNull { it.size } ?: 0
        val candidates = (0 until maxJ).flatMap { j -> perWindow.mapNotNull { it.getOrNull(j) } }
        val chosen = mutableListOf<Instant>()
        for (c in candidates) {
            if (chosen.size >= r) break
            if (c.isBefore(earliest) || !ZonedIntervals.isAvailable(avail, c)) continue
            if (chosen.any { Duration.between(it, c).abs() < gap }) continue
            chosen += c
        }
        return chosen.sorted()
    }

    /** Erinnerungen verschiedener Übungen ≤ 10 Min auseinander → ein Alarm zum späteren Zeitpunkt. */
    fun merge(points: List<Pair<Instant, String>>): List<PlannedReminder> {
        val sorted = points.sortedBy { it.first }
        val groups = mutableListOf<MutableList<Pair<Instant, String>>>()
        for (p in sorted) {
            val g = groups.lastOrNull()
            if (g != null && Duration.between(g.first().first, p.first) <= MERGE_WINDOW && g.none { it.second == p.second }) {
                g += p
            } else {
                groups += mutableListOf(p)
            }
        }
        return groups.map { g -> PlannedReminder(g.maxOf { it.first }, g.map { it.second }.distinct()) }
    }

    fun roundTo5(t: Instant): Instant {
        val step = ROUND_MIN * 60_000
        val ms = t.toEpochMilli()
        return Instant.ofEpochMilli(((ms + step / 2) / step) * step)
    }
}
