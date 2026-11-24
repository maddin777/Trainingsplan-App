package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.model.WeekTemplate
import de.martin.trainingsplan.domain.settings.ChangeAppliesFrom
import de.martin.trainingsplan.domain.time.WeekCalc
import java.time.LocalDate

/**
 * /PF5020/ Vorlagenauflösung: gültig ist für ein Datum die Vorlage mit größtem `valid_from ≤ Datum`.
 * Liegt das Datum vor der frühesten Vorlage (z. B. Programmstart nach vorn verlegt), gilt die früheste.
 * Für vergangene Tage mit `training_day`-Zeile gilt deren `planned_type` (Momentaufnahme).
 * Erfüllt /LF010/, /LF020/, /LF030/, /LZ010/.
 */
class WeekPlanResolver(templates: List<WeekTemplate>) {

    private val sorted = templates.sortedBy { it.validFrom }

    fun templateFor(date: LocalDate): WeekTemplate? =
        sorted.lastOrNull { !it.validFrom.isAfter(date) } ?: sorted.firstOrNull()

    fun templateDay(date: LocalDate): TemplateDay =
        templateFor(date)?.day(date.dayOfWeek) ?: TemplateDay(date.dayOfWeek, DayType.REST)

    /** Geplanter Tagestyp; `snapshot` = `training_day.planned_type`, falls vorhanden. */
    fun plannedType(date: LocalDate, snapshot: DayType? = null): DayType = snapshot ?: templateDay(date).dayType

    companion object {
        /**
         * /PF5020/ „gilt ab": sofort → heute; nächste Woche → weekStart(heute) + 7.
         */
        fun validFromForChange(today: LocalDate, appliesFrom: ChangeAppliesFrom, weekCalc: WeekCalc): LocalDate =
            when (appliesFrom) {
                ChangeAppliesFrom.IMMEDIATELY -> today
                ChangeAppliesFrom.NEXT_WEEK -> weekCalc.weekStart(today).plusDays(7)
            }
    }
}
