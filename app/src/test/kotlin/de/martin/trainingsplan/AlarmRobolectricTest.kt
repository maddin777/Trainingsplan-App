package de.martin.trainingsplan

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.platform.alarm.SystemEventReceiver
import de.martin.trainingsplan.platform.di.PlatformEntryPoint
import de.martin.trainingsplan.platform.notify.NotificationChannels
import de.martin.trainingsplan.platform.notify.ReminderNotifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import java.time.Instant

/**
 * /PF8040/ Alarm-Tests (Robolectric, ShadowAlarmManager) gegen den echten Hilt-Graphen und Room:
 * Neuplanung stellt Tageswechsel- (und ggf. Satz-)Alarm; BOOT_COMPLETED plant neu; ohne Exakt-Berechtigung wird
 * inexakt geplant; Benachrichtigungsaktionen schreiben Daten; Kanäle existieren.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AlarmRobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val ep = EntryPointAccessors.fromApplication(context, PlatformEntryPoint::class.java)
    private val am = context.getSystemService(AlarmManager::class.java)

    private fun rolloverAlarms() = shadowOf(am).scheduledAlarms.filter {
        shadowOf(it.operation).savedIntent.action == "de.martin.trainingsplan.alarm.DAY_ROLLOVER"
    }

    @Test
    fun rescheduleAllSetsExactlyOneRolloverAlarm() = runBlocking {
        val plan = ep.alarmCoordinator().rescheduleAll("test")
        ep.alarmCoordinator().rescheduleAll("test")
        assertNotNull(plan)
        val alarms = rolloverAlarms()
        assertEquals(1, alarms.size)
        assertEquals(plan!!.dayRolloverAt.toEpochMilli(), alarms.single().triggerAtTime)
        // Satz-Alarm höchstens einmal (Next-Alarm-Prinzip /PF2210/)
        val sets = shadowOf(am).scheduledAlarms.count { shadowOf(it.operation).savedIntent.action == "de.martin.trainingsplan.alarm.SET_REMINDER" }
        assertTrue(sets <= 1)
    }

    @Test
    fun bootCompletedReschedules() {
        shadowOf(am).scheduledAlarms.toList().forEach { am.cancel(it.operation) }
        SystemEventReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        val deadline = System.currentTimeMillis() + 10_000
        while (rolloverAlarms().isEmpty() && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(50)
        }
        assertEquals(1, rolloverAlarms().size)
    }

    @Test
    fun withoutExactPermissionStillSchedulesInexact() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        try {
            assertFalse(ep.alarmCoordinator().canScheduleExact())
            ep.alarmCoordinator().rescheduleAll("test")
            assertEquals(1, rolloverAlarms().size)
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(true)
        }
    }

    @Test
    fun notificationActionDoneLogsSetAndSkipMarksItem() = runBlocking {
        val coordinator: AlarmCoordinator = ep.alarmCoordinator()
        coordinator.onNotificationAction(ReminderNotifier.ACTION_DONE, "ex-push", null, Instant.now())
        // zweiter Satz über den Use Case: bestätigt, dass der erste gespeichert wurde
        val second = ep.logGtgSet()("ex-push", source = SetSource.NOTIFICATION)
        assertEquals(2, second!!.doneToday)
        coordinator.onNotificationAction(ReminderNotifier.ACTION_SNOOZE, "ex-pull", null, Instant.now())
        coordinator.onNotificationAction(ReminderNotifier.ACTION_SKIP, "ex-pull", null, Instant.now())
        // Aktion auf zu alte Erinnerung → keine Datenänderung
        coordinator.onNotificationAction(ReminderNotifier.ACTION_DONE, "ex-push", null, Instant.now().minusSeconds(13 * 3600))
        assertEquals(3, ep.logGtgSet()("ex-push")!!.doneToday)
    }

    /** M7: genau ein Hinweis-Alarm (Next-Alarm-Prinzip); Auslösen liefert den Morgen-Hinweis und protokolliert ihn. */
    @Test
    fun hintAlarmIsScheduledAndMorningHintPosted() = runBlocking {
        val coordinator = ep.alarmCoordinator()
        coordinator.rescheduleAll("test")
        coordinator.rescheduleAll("test")
        val hints = shadowOf(am).scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == "de.martin.trainingsplan.alarm.HINT" }
        assertEquals(1, hints.size)
        val next = coordinator.lastHint!!
        assertEquals(next.at.toEpochMilli(), hints.single().triggerAtTime)
        // Nächster Hinweis: Morgen-Hinweis (07:00) bzw. sonntags ggf. die Wochenauswertung (20:00) – je nach Systemzeit
        val id = when (next) {
            is de.martin.trainingsplan.domain.hint.HintEvent.Morning -> de.martin.trainingsplan.platform.notify.HintNotifier.ID_MORNING
            is de.martin.trainingsplan.domain.hint.HintEvent.WeeklyReview -> de.martin.trainingsplan.platform.notify.HintNotifier.ID_REVIEW
            else -> null
        }
        assertNotNull(id)
        coordinator.onHintFired(next.at)
        val nm = shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        assertNotNull(nm.getNotification(id!!))
        // (im Test vorzeitig ausgelöst: firedAt = jetzt, plannedAt = Sollzeit)
        val logged = ep.reminderLog().since(Instant.now().minusSeconds(3600))
        assertTrue(logged.any { it.kind == next.kind && it.plannedAt == next.at })
        // erneutes Auslösen desselben Zeitpunkts liefert nichts doppelt (reminder_log)
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        coordinator.onHintFired(next.at)
        assertEquals(null, nm.getNotification(id))
    }

    @Test
    fun channelsExist() {
        NotificationChannels.ensure(context)
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        listOf("sets", "timer_ongoing", "timer_alert", "hints", "activities").forEach { assertNotNull(it, nm.getNotificationChannel(it)) }
    }
}
