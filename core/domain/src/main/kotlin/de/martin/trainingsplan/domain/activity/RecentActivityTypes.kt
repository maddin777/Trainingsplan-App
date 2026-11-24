package de.martin.trainingsplan.domain.activity

import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * /PF6470/ Die zwei zuletzt genutzten Aktivitätsarten für dynamische App-Verknüpfungen („Heute: Radfahren").
 * „Zuletzt genutzt" = jüngster Anlagezeitpunkt (`createdAt`) eines Eintrags der Art; nur aktive Arten.
 * Betrachtet werden Einträge der letzten [LOOKBACK_DAYS] Tage (Annahme, BAU-STATUS 64).
 */
object RecentActivityTypes {
    const val COUNT = 2
    const val LOOKBACK_DAYS = 180L

    fun pick(entries: List<ActivityEntry>, templates: List<ActivityTemplate>, count: Int = COUNT): List<ActivityTemplate> {
        val active = templates.filter { it.active }.associateBy { it.id }
        return entries.sortedByDescending { it.createdAt }
            .map { it.templateId }
            .distinct()
            .mapNotNull { active[it] }
            .take(count)
    }
}

class RecentActivityTypesUseCase @Inject constructor(
    private val activities: ActivityRepository,
    private val settings: SettingsRepository,
    private val clock: AppClock,
) {
    /** Leer, wenn Fremdeinheiten ausgeschaltet sind (/LE970/). */
    suspend operator fun invoke(): List<ActivityTemplate> {
        if (!settings.current()[SettingsCatalog.activitiesEnabled]) return emptyList()
        val entries = activities.entriesFrom(clock.today().minusDays(RecentActivityTypes.LOOKBACK_DAYS))
        return RecentActivityTypes.pick(entries, activities.observeTemplates().first())
    }
}
