package de.martin.trainingsplan.platform.shortcut

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.activity.RecentActivityTypesUseCase
import de.martin.trainingsplan.platform.R
import de.martin.trainingsplan.platform.notify.AppIntents
import de.martin.trainingsplan.platform.notify.PlatformText
import javax.inject.Inject
import javax.inject.Singleton

/**
 * M8 /PF6470/ Dynamische App-Verknüpfungen „Heute: Radfahren" für die zwei zuletzt genutzten Aktivitätsarten.
 * Ein Tipp öffnet die App mit dem Ziel `quickactivity:<templateId>` → Schnellaktion wie in **Heute** (Banner mit
 * Rückgängig). Veröffentlicht aus der Pipeline; nur bei Änderung neu gesetzt (Rate-Limit im Hintergrund).
 * Die statische Verknüpfung „Satz abhaken" (/PF2520/) bleibt unberührt. Angeheftete Verknüpfungen auf gelöschte
 * Arten werden beim Öffnen ignoriert (die App prüft die ID).
 */
@Singleton
class ActivityShortcuts @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recent: RecentActivityTypesUseCase,
) {
    @Volatile private var published: List<Pair<String, String>>? = null

    /** Zuletzt veröffentlichte Verknüpfungen (ID, Kurzbezeichnung) – Diagnose/Tests. */
    val lastPublished: List<Pair<String, String>>? get() = published

    suspend fun publish() {
        val templates = recent()
        val infos = templates.mapIndexed { rank, t ->
            val label = PlatformText.resolve(context, t.name)
            ShortcutInfoCompat.Builder(context, idFor(t.id))
                .setShortLabel(shortLabel(label))
                .setLongLabel(context.getString(R.string.shortcut_activity_long, label))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_stat_training))
                .setIntent(AppIntents.launch(context, AppIntents.target(AppIntents.OPEN_QUICK_ACTIVITY, t.id)).setAction(Intent.ACTION_VIEW))
                .setRank(rank)
                .build()
        }
        val wanted = infos.map { it.id to it.shortLabel.toString() }
        if (wanted == published) return
        val current = runCatching { ShortcutManagerCompat.getDynamicShortcuts(context) }.getOrDefault(emptyList())
            .map { it.id to it.shortLabel.toString() }
        if (current != wanted) {
            runCatching {
                if (infos.isEmpty()) ShortcutManagerCompat.removeAllDynamicShortcuts(context)
                else ShortcutManagerCompat.setDynamicShortcuts(context, infos)
                Unit
            }.onFailure { return }
        }
        published = wanted
    }

    private fun shortLabel(label: String): String {
        val s = context.getString(R.string.shortcut_activity_short, label)
        return if (s.length <= SHORT_MAX) s else label.take(SHORT_MAX)
    }

    companion object {
        const val PREFIX = "activity-"
        private const val SHORT_MAX = 25
        fun idFor(templateId: String) = PREFIX + templateId
    }
}
