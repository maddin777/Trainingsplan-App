package de.martin.trainingsplan.platform.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ObserveGtgDayUseCase
import de.martin.trainingsplan.domain.usecase.ObserveReminderPlanUseCase
import de.martin.trainingsplan.domain.widget.WidgetSnapshot
import de.martin.trainingsplan.domain.widget.WidgetSnapshotBuilder
import de.martin.trainingsplan.domain.widget.WidgetStatus
import de.martin.trainingsplan.platform.R
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.platform.alarm.runAsync
import de.martin.trainingsplan.platform.notify.AppIntents
import de.martin.trainingsplan.platform.notify.PlatformText
import kotlinx.coroutines.flow.first
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * M8 /PF2510/ /PF6490/ Widget „Heute" mit reinen Plattform-APIs (AppWidgetProvider + RemoteViews; Glance liegt nicht
 * im Gradle-Cache – Abweichung 57). Tagestyp-Band, je Übung „5/8" + „+1", nächste Erinnerung; Ruhetag/Pause nur Status.
 * Tipp auf das Widget öffnet **Heute**. Aktualisierung ausschließlich über die Pipeline ([WidgetUpdater.updateAll],
 * Schritt 5 in `PlanCoordinator.run()`) – `updatePeriodMillis = 0`.
 */
class TodayWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ADD_SET) {
            val exerciseId = intent.getStringExtra(EXTRA_EXERCISE) ?: return
            // /PF2510/ Abhaken direkt im Widget (Quelle WIDGET), danach Pipeline inkl. Widget-Aktualisierung.
            runAsync(context) { ep -> addSet(ep, exerciseId) }
            return
        }
        super.onReceive(context, intent)
    }

    /** „+1": Satz mit Quelle WIDGET, danach Pipeline (Alarme, Widget). */
    suspend fun addSet(ep: de.martin.trainingsplan.platform.di.PlatformEntryPoint, exerciseId: String): de.martin.trainingsplan.domain.usecase.LogGtgResult? {
        val r = ep.logGtgSet().invoke(exerciseId, source = SetSource.WIDGET)
        ep.planCoordinator().run()
        return r
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        runAsync(context) { ep -> ep.widgetUpdater().updateAll() }
    }

    companion object {
        const val ACTION_ADD_SET = "de.martin.trainingsplan.widget.ADD_SET"
        const val EXTRA_EXERCISE = "exerciseId"
        const val REQ_OPEN = 5000
    }
}

/** Baut die RemoteViews aus dem reinen [WidgetSnapshot] und aktualisiert alle Widgets. */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
    private val observeGtgDay: ObserveGtgDayUseCase,
    private val reminders: ObserveReminderPlanUseCase,
    private val alarms: AlarmCoordinator,
) {
    /** Zuletzt gezeichneter Zustand (Diagnose/Tests). */
    @Volatile var last: WidgetSnapshot? = null
        private set

    fun widgetIds(): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        return manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java)) ?: IntArray(0)
    }

    /** Ohne platzierte Widgets keine Arbeit (die Pipeline läuft häufig). */
    suspend fun updateAll() {
        val ids = widgetIds()
        if (ids.isEmpty()) return
        val snapshot = snapshot()
        last = snapshot
        val manager = AppWidgetManager.getInstance(context) ?: return
        manager.updateAppWidget(ids, render(snapshot))
    }

    suspend fun snapshot(): WidgetSnapshot {
        val overview = observeGtgDay(clock.today()).first()
        val plan = alarms.lastPlan ?: runCatching { reminders.snapshot() }.getOrNull()
        val next = plan?.takeIf { it.active }?.plan?.next?.at
        return WidgetSnapshotBuilder.build(overview, next, overview.settings[SettingsCatalog.remindersEnabled])
    }

    fun render(s: WidgetSnapshot): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_today)
        val typeText = when (s.status) {
            WidgetStatus.PAUSED -> context.getString(R.string.widget_paused_title)
            else -> s.dayType?.let { context.getString(caps(it)) } ?: ""
        }.let { if (s.isDeload && s.status != WidgetStatus.PAUSED) context.getString(R.string.widget_type_deload, it) else it }
        v.setTextViewText(R.id.widget_type, typeText)
        // Text immer zusätzlich zur Farbe (/PF6010/); Farben der kontrastreichen Palette mit weißer Schrift (≥ 4,5 : 1).
        v.setInt(R.id.widget_type, "setBackgroundColor", if (s.status == WidgetStatus.PAUSED) PAUSE_COLOR else color(s.dayType))
        v.setTextViewText(R.id.widget_status, statusText(s))
        for (i in 0 until WidgetSnapshotBuilder.MAX_ROWS) {
            val row = s.rows.getOrNull(i)
            v.setViewVisibility(ROWS[i], if (row == null) View.GONE else View.VISIBLE)
            if (row == null) continue
            val name = PlatformText.resolve(context, row.name)
            v.setTextViewText(NAMES[i], name)
            v.setTextViewText(
                COUNTS[i],
                if (row.skipped) context.getString(R.string.widget_skipped) else context.getString(R.string.widget_count, row.done, row.target),
            )
            v.setViewVisibility(ADDS[i], if (row.canAdd) View.VISIBLE else View.GONE)
            v.setContentDescription(ADDS[i], context.getString(R.string.widget_add_cd, name))
            v.setOnClickPendingIntent(ADDS[i], addIntent(row.exerciseId))
        }
        if (s.hiddenRows > 0) {
            v.setViewVisibility(R.id.widget_more, View.VISIBLE)
            v.setTextViewText(R.id.widget_more, context.getString(R.string.widget_more, s.hiddenRows))
        } else {
            v.setViewVisibility(R.id.widget_more, View.GONE)
        }
        v.setOnClickPendingIntent(R.id.widget_root, AppIntents.pending(context, AppIntents.OPEN_TODAY, TodayWidgetProvider.REQ_OPEN))
        return v
    }

    private fun statusText(s: WidgetSnapshot): String = when (s.status) {
        WidgetStatus.PAUSED -> context.getString(R.string.widget_paused)
        WidgetStatus.NO_SETS -> context.getString(R.string.widget_no_sets)
        WidgetStatus.SETS -> when {
            s.allReached -> context.getString(R.string.widget_all_done)
            s.nextReminderAt != null -> context.getString(R.string.widget_progress, s.totalDone, s.totalTarget) + " · " +
                context.getString(R.string.widget_next, TIME.format(s.nextReminderAt!!.atZone(clock.zone())))
            else -> context.getString(R.string.widget_progress, s.totalDone, s.totalTarget)
        }
    }

    /**
     * Eindeutiger PendingIntent je Übung: Die Übung steckt zusätzlich in der Daten-URI, sonst würden sich die
     * „+1"-Tasten mit FLAG_UPDATE_CURRENT gegenseitig überschreiben.
     */
    fun addIntent(exerciseId: String): PendingIntent {
        val intent = Intent(context, TodayWidgetProvider::class.java)
            .setAction(TodayWidgetProvider.ACTION_ADD_SET)
            .setData(Uri.parse("trainingsplan-widget://add/" + Uri.encode(exerciseId)))
            .putExtra(TodayWidgetProvider.EXTRA_EXERCISE, exerciseId)
        return PendingIntent.getBroadcast(context, REQ_ADD_BASE + (exerciseId.hashCode() and 0xFFF), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        private const val REQ_ADD_BASE = 5100
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private const val PAUSE_COLOR = 0xFF455A64.toInt()
        private val ROWS = intArrayOf(R.id.widget_row_0, R.id.widget_row_1, R.id.widget_row_2)
        private val NAMES = intArrayOf(R.id.widget_name_0, R.id.widget_name_1, R.id.widget_name_2)
        private val COUNTS = intArrayOf(R.id.widget_count_0, R.id.widget_count_1, R.id.widget_count_2)
        private val ADDS = intArrayOf(R.id.widget_add_0, R.id.widget_add_1, R.id.widget_add_2)

        fun caps(t: DayType): Int = when (t) {
            DayType.HEAVY -> R.string.day_heavy_caps
            DayType.MEDIUM -> R.string.day_medium_caps
            DayType.LIGHT -> R.string.day_light_caps
            DayType.REST -> R.string.day_rest_caps
        }

        /** Kontrastreiche Palette (hell) aus /PF6020/ – weiße Schrift erreicht überall ≥ 4,5 : 1. */
        fun color(t: DayType?): Int = when (t) {
            DayType.HEAVY -> 0xFFB71C1C.toInt()
            DayType.MEDIUM -> 0xFFBF360C.toInt()
            DayType.LIGHT -> 0xFF1B5E20.toInt()
            DayType.REST, null -> 0xFF37474F.toInt()
        }
    }
}
