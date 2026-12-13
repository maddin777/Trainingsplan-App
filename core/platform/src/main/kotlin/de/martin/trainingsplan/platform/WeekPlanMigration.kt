package de.martin.trainingsplan.platform

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Einmalige Datenkorrektur 13.12.2026: Der Dienstag-Dichteblock wechselt von Bulgarian Split Squats auf Ziehen/Drücken,
 * damit die Beine nicht an zwei aufeinanderfolgenden Tagen belastet werden. Greift nur, wenn der Dienstag der aktuell
 * gültigen Vorlage noch genau dem alten Standard entspricht (mittel, fest, Bulgarian Split Squats); eine vom Nutzer
 * geänderte Vorlage bleibt unberührt. Läuft höchstens einmal (Flag), danach kann der Nutzer den Plan frei ändern.
 */
@Singleton
class WeekPlanMigration @Inject constructor(
    @ApplicationContext context: Context,
    private val plans: PlanRepository,
    private val clock: AppClock,
) {
    private val prefs = context.getSharedPreferences("migrations", Context.MODE_PRIVATE)

    suspend fun run() {
        if (prefs.getBoolean(FLAG_TUESDAY_UPPER, false)) return
        val today = clock.today()
        val current = plans.observeTemplates().first()
            .filter { !it.validFrom.isAfter(today) }
            .maxByOrNull { it.validFrom }
        if (current != null) {
            val tue = current.day(DayOfWeek.TUESDAY)
            if (tue.dayType == DayType.MEDIUM && tue.densityMode == DensityMode.FIXED && tue.densityExerciseId == "ex-bss") {
                val days = current.days.toMutableMap()
                days[DayOfWeek.TUESDAY] = tue.copy(
                    densityMode = DensityMode.ALTERNATE,
                    densityExerciseId = "ex-pull",
                    densityAltExerciseId = "ex-push",
                )
                plans.saveTemplate(current.validFrom, days.values.toList())
            }
        }
        prefs.edit().putBoolean(FLAG_TUESDAY_UPPER, true).apply()
    }

    private companion object {
        const val FLAG_TUESDAY_UPPER = "tuesday_upper_2026_12_13"
    }
}
