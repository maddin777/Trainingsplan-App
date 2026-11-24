package de.martin.trainingsplan.platform.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.martin.trainingsplan.platform.alarm.runAsync
import java.time.Instant

/**
 * /PF5350/ Aktionen „Erledigt", „Später", „Heute auslassen" ohne App-Start (Quelle NOTIFICATION).
 * M7: Nachfrage „fand statt?" (Ja / Nicht stattgefunden, /PF5750/), „Technik ok" (/PF5360/), „Später" (Max-Test).
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action in HintNotifier.ACTIONS) {
            val ref = intent.getStringExtra(HintNotifier.EXTRA_REF)
            val id = intent.getIntExtra(HintNotifier.EXTRA_ID, 0)
            runAsync(context) {
                it.alarmCoordinator().onHintAction(action, ref, id)
                it.planCoordinator().run()
            }
            return
        }
        val exerciseId = intent.getStringExtra(ReminderNotifier.EXTRA_EXERCISE) ?: return
        val logId = intent.getStringExtra(ReminderNotifier.EXTRA_LOG_ID)
        val posted = intent.getLongExtra(ReminderNotifier.EXTRA_POSTED_AT, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)
        runAsync(context) {
            it.alarmCoordinator().onNotificationAction(action, exerciseId, logId, posted)
            it.planCoordinator().run()
        }
    }
}
