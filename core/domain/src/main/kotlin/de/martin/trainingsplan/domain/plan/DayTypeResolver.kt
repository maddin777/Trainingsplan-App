package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import java.time.LocalDate

/** Ergebnis von /PF5110/: geplanter Typ, effektiver Typ (null bei Pause), Quelle. */
data class EffectiveDay(
    val planned: DayType,
    val type: DayType?,
    val paused: Boolean = false,
    val source: DayTypeSource = DayTypeSource.PLAN,
    /** Die bestimmende Anpassung (für „Rückgängig"), sofern vorhanden. */
    val adjustmentId: String? = null,
) {
    val isAdjusted: Boolean get() = !paused && type != planned
}

/**
 * /PF5110/ Effektiver Tagestyp nach Vorrangregel (höchste zuerst):
 * (1) aktive Pause, (2) jüngste aktive manuelle Anpassung (MANUAL/SWAP), (3) automatische Absenkung
 * (Minimum), (4) automatische Anhebung (Maximum, nur ohne Absenkung), (5) geplanter Typ.
 * „Aktiv" = undone = 0 ∧ superseded = 0 ∧ mode = APPLIED. Exakte Umsetzung des Pseudocodes.
 * Erfüllt /LF526/, /LF162/, /LF550/, /LF552/, /LD200/.
 */
object DayTypeResolver {

    fun resolve(
        date: LocalDate,
        planned: DayType,
        adjustments: List<DayAdjustment>,
        pauses: List<Pause>,
    ): EffectiveDay {
        if (pauses.any { it.kind == PauseKind.PAUSE && it.activeOn(date) }) {
            return EffectiveDay(planned, type = null, paused = true, source = DayTypeSource.PAUSE)
        }
        val active = adjustments.filter { it.date == date && it.isActive }
        active.filter { it.cause == AdjustmentCause.MANUAL || it.cause == AdjustmentCause.SWAP }
            .maxByOrNull { it.createdAt }
            ?.let {
                val src = if (it.cause == AdjustmentCause.SWAP) DayTypeSource.SWAP else DayTypeSource.MANUAL
                return EffectiveDay(planned, it.newType, source = src, adjustmentId = it.id)
            }
        val lowering = active.filter { it.cause == AdjustmentCause.AUTO_ACTIVITY }
        if (lowering.isNotEmpty()) {
            val min = lowering.minBy { it.newType }
            return EffectiveDay(planned, min.newType, source = DayTypeSource.AUTO_ACTIVITY, adjustmentId = min.id)
        }
        val raising = active.filter { it.cause == AdjustmentCause.AUTO_APPOINTMENT_CANCEL }
        if (raising.isNotEmpty()) {
            val max = raising.maxBy { it.newType }
            return EffectiveDay(planned, max.newType, source = DayTypeSource.AUTO_APPOINTMENT_CANCEL, adjustmentId = max.id)
        }
        return EffectiveDay(planned, planned, source = DayTypeSource.PLAN)
    }
}
