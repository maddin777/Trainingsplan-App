package de.martin.trainingsplan

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.TextView
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import de.martin.trainingsplan.domain.diag.ErrorLog
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.platform.di.PlatformEntryPoint
import de.martin.trainingsplan.platform.diag.CrashReporter
import de.martin.trainingsplan.platform.widget.TodayWidgetProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * M8 gegen den echten Hilt-Graphen: Widget (RemoteViews, „+1" mit Quelle WIDGET, eindeutige PendingIntents),
 * dynamische App-Verknüpfungen (/PF6470/), Fehlerprotokoll (/PF3070/). Datumsunabhängig (Systemdatum).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class M8RobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val ep = EntryPointAccessors.fromApplication(context, PlatformEntryPoint::class.java)

    @Test
    fun widgetRendersAfterPlacementAndPlusOneLogsWidgetSet() = runBlocking {
        val updater = ep.widgetUpdater()
        // ohne platziertes Widget keine Arbeit
        updater.updateAll()
        val manager = shadowOf(AppWidgetManager.getInstance(context))
        val id = manager.createWidget(TodayWidgetProvider::class.java, de.martin.trainingsplan.platform.R.layout.widget_today)
        assertTrue(updater.widgetIds().contains(id))
        updater.updateAll()
        val snapshot = updater.last
        assertNotNull(snapshot)
        // Darstellung: Tagestyp-Band mit Text (nie nur Farbe)
        val view = manager.getViewFor(id)
        val band = view.findViewById<TextView>(de.martin.trainingsplan.platform.R.id.widget_type)
        assertTrue(band.text.isNotBlank() || snapshot!!.dayType == null)
        // „+1" – Satz mit Quelle WIDGET
        val r = TodayWidgetProvider().addSet(ep, "ex-push")
        assertNotNull(r)
        assertEquals(SetSource.WIDGET, r!!.set.source)
        assertEquals(1, r.doneToday)
    }

    @Test
    fun plusOnePendingIntentsAreDistinctPerExercise() {
        val updater = ep.widgetUpdater()
        val push = updater.addIntent("ex-push")
        val pull = updater.addIntent("ex-pull")
        assertNotEquals(push, pull)
        assertEquals("ex-push", shadowOf(push).savedIntent.getStringExtra(TodayWidgetProvider.EXTRA_EXERCISE))
        assertEquals("ex-pull", shadowOf(pull).savedIntent.getStringExtra(TodayWidgetProvider.EXTRA_EXERCISE))
        assertEquals(TodayWidgetProvider.ACTION_ADD_SET, shadowOf(pull).savedIntent.action)
    }

    @Test
    fun dynamicShortcutsFollowTheTwoMostRecentActivityTypes() = runBlocking {
        val shortcuts = ep.activityShortcuts()
        ep.quickActivity()("act-swimming")
        Thread.sleep(5)
        ep.quickActivity()("act-cycling")
        shortcuts.publish()
        val ids = ShortcutManagerCompat.getDynamicShortcuts(context).sortedBy { it.rank }.map { it.id }
        assertEquals(listOf("activity-act-cycling", "activity-act-swimming"), ids)
        val label = ShortcutManagerCompat.getDynamicShortcuts(context).first { it.id == "activity-act-cycling" }.shortLabel.toString()
        assertEquals("Heute: Radfahren", label)
        val intent = ShortcutManagerCompat.getDynamicShortcuts(context).first().intent
        assertTrue(intent.getStringExtra(de.martin.trainingsplan.platform.notify.AppIntents.EXTRA_OPEN)!!.startsWith("quickactivity:"))
        // ungültige Art → kein Eintrag
        assertEquals(null, ep.quickActivity()("act-unknown"))
    }

    @Test
    fun errorLogWritesLocalFileAndCrashHandlerIsInstalled() {
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        assertNotNull(handler)
        assertTrue(handler!!.javaClass.name.contains("CrashReporter"))
        CrashReporter.report(context, IllegalStateException("Testfehler"), "M8RobolectricTest")
        val log = ep.errorLog()
        assertTrue(log.read().contains("Testfehler"))
        assertTrue(File(File(context.filesDir, ErrorLog.DIR_NAME), ErrorLog.FILE_NAME).exists() || log.file.exists())
        log.clear()
        assertEquals(0, log.entryCount())
    }
}
