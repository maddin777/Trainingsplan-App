package de.martin.trainingsplan.domain.widget

import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.usecase.GtgDayOverview
import java.time.Instant
import java.time.LocalDate

/** Zustand des Widgets (/PF2510/, /PF6490/). */
enum class WidgetStatus {
    /** Tag mit verteilten Sätzen. */
    SETS,
    /** Kein verteilter Satz heute (Ruhetag oder Tagestyp ohne GtG). */
    NO_SETS,
    /** Pausiert: nur Status. */
    PAUSED,
}

/** Eine Übungszeile: „5/8" + Taste „+1" (nur solange nicht ausgelassen). */
data class WidgetRow(
    val exerciseId: String,
    /** Rohname aus der DB (`res:`-Schlüssel oder Klartext), aufgelöst in der Plattform. */
    val name: String,
    val done: Int,
    val target: Int,
    val skipped: Boolean,
) {
    val canAdd: Boolean get() = !skipped
    val reached: Boolean get() = done >= target
}

data class WidgetSnapshot(
    val date: LocalDate,
    val dayType: DayType?,
    val isDeload: Boolean,
    val status: WidgetStatus,
    val rows: List<WidgetRow>,
    /** Nächste Satz-Erinnerung (nur angezeigt, wenn Erinnerungen an und Sätze offen sind). */
    val nextReminderAt: Instant?,
    /** Weitere GtG-Übungen, die wegen der festen Zeilenzahl nicht angezeigt werden. */
    val hiddenRows: Int,
) {
    val totalDone: Int get() = rows.sumOf { it.done }
    val totalTarget: Int get() = rows.sumOf { it.target }
    val allReached: Boolean get() = rows.isNotEmpty() && rows.all { it.reached || it.skipped }
}

/**
 * Reine Abbildung der GtG-Tagesübersicht auf das Widget. RemoteViews kennen keine Listen ohne RemoteViewsService,
 * daher höchstens [maxRows] feste Zeilen (Reihenfolge wie im Tagesprogramm).
 */
object WidgetSnapshotBuilder {
    const val MAX_ROWS = 3

    fun build(overview: GtgDayOverview, nextReminderAt: Instant?, remindersEnabled: Boolean, maxRows: Int = MAX_ROWS): WidgetSnapshot {
        val eff = overview.program.effective
        val paused = eff.paused
        val rows = if (paused) emptyList() else overview.exercises.map {
            WidgetRow(it.exercise.id, it.exercise.name, it.done, it.target.target, it.isSkipped)
        }
        val status = when {
            paused -> WidgetStatus.PAUSED
            rows.isEmpty() -> WidgetStatus.NO_SETS
            else -> WidgetStatus.SETS
        }
        val shown = rows.take(maxRows)
        val open = shown.any { !it.reached && !it.skipped }
        return WidgetSnapshot(
            date = overview.date,
            dayType = if (paused) null else eff.type,
            isDeload = overview.program.isDeload,
            status = status,
            rows = shown,
            nextReminderAt = nextReminderAt.takeIf { remindersEnabled && open && status == WidgetStatus.SETS },
            hiddenRows = (rows.size - shown.size).coerceAtLeast(0),
        )
    }
}
