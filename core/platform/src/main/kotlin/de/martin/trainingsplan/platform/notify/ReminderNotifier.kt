package de.martin.trainingsplan.platform.notify

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.GtgExerciseState
import de.martin.trainingsplan.domain.usecase.LogGtgResult
import de.martin.trainingsplan.platform.R
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF6420/ Satz-Erinnerung: Titel „Liegestütze – 7 Wdh.", Text „Satz 4 von 8 · Stufe Boden", Aktionen
 * „Erledigt", „Später (30 Min)", „Heute auslassen" (BroadcastReceiver, kein App-Start). Tipp öffnet
 * **Verteilte Sätze**. Feste ID je Übung, mehrere Übungen → Gruppe. Erfüllt /LB300/, /LF280/, /LQ040/.
 */
@Singleton
class ReminderNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
) {
    private val nm get() = NotificationManagerCompat.from(context)

    fun canPost(): Boolean = nm.areNotificationsEnabled()

    @SuppressLint("MissingPermission")
    fun postSetReminders(
        states: List<GtgExerciseState>,
        logId: String,
        minGapMin: Int,
        snoozeMin: Int,
        nextAt: Instant?,
    ) {
        if (!canPost() || states.isEmpty()) return
        val now = clock.now()
        states.forEach { st ->
            val name = PlatformText.resolve(context, st.exercise.name)
            val stage = PlatformText.resolve(context, st.stage?.name)
            val text = if (st.done == 0) {
                context.getString(R.string.notif_set_text_first, minGapMin)
            } else {
                context.getString(R.string.notif_set_text, st.done + 1, st.target.target, stage)
            }
            val b = NotificationCompat.Builder(context, NotificationChannels.SETS)
                .setSmallIcon(R.drawable.ic_stat_training)
                .setContentTitle(context.getString(R.string.notif_set_title, name, st.setSize.value))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setWhen(now.toEpochMilli())
                .setContentIntent(AppIntents.pending(context, AppIntents.OPEN_GTG, REQ_OPEN))
                .addAction(0, context.getString(R.string.notif_action_done), action(ACTION_DONE, st.exercise.id, logId, now))
                .addAction(0, context.getString(R.string.notif_action_snooze, snoozeMin), action(ACTION_SNOOZE, st.exercise.id, logId, now))
                .addAction(0, context.getString(R.string.notif_action_skip), action(ACTION_SKIP, st.exercise.id, logId, now))
            if (states.size > 1) b.setGroup(GROUP)
            if (nextAt != null && nextAt.isAfter(now)) b.setTimeoutAfter(Duration.between(now, nextAt).toMillis())
            runCatching { nm.notify(idFor(st.exercise.id), b.build()) }
        }
        if (states.size > 1) {
            val summary = NotificationCompat.Builder(context, NotificationChannels.SETS)
                .setSmallIcon(R.drawable.ic_stat_training)
                .setContentTitle(context.getString(R.string.notif_set_group, states.size))
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(AppIntents.pending(context, AppIntents.OPEN_GTG, REQ_OPEN))
                .build()
            runCatching { nm.notify(SUMMARY_ID, summary) }
        }
    }

    /** /PF5350/ Bestätigung nach „Erledigt" (bei < Mindestabstand mit Hinweis). */
    @SuppressLint("MissingPermission")
    fun postConfirmation(exerciseId: String, name: String, result: LogGtgResult, target: Int, minGapMin: Int) {
        val title = context.getString(R.string.notif_done_title, PlatformText.resolve(context, name), result.doneToday, target)
        val b = NotificationCompat.Builder(context, NotificationChannels.SETS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(title)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(CONFIRM_TIMEOUT_MS)
            .setContentIntent(AppIntents.pending(context, AppIntents.OPEN_GTG, REQ_OPEN))
        if (result.belowMinGap) b.setContentText(context.getString(R.string.notif_done_early, minGapMin))
        runCatching { nm.notify(idFor(exerciseId), b.build()) }
    }

    /** Kurzer Hinweis (Später/Heute auslassen/abgelaufen), ersetzt die Erinnerung der Übung. */
    @SuppressLint("MissingPermission")
    fun postInfo(exerciseId: String, text: String) {
        val b = NotificationCompat.Builder(context, NotificationChannels.SETS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(text)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(CONFIRM_TIMEOUT_MS)
            .setContentIntent(AppIntents.pending(context, AppIntents.OPEN_GTG, REQ_OPEN))
        runCatching { nm.notify(idFor(exerciseId), b.build()) }
    }

    fun cancel(exerciseId: String) = nm.cancel(idFor(exerciseId))

    fun formatTime(i: Instant): String = TIME.format(i.atZone(clock.zone()))

    private fun action(action: String, exerciseId: String, logId: String, postedAt: Instant): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_EXERCISE, exerciseId)
            .putExtra(EXTRA_LOG_ID, logId)
            .putExtra(EXTRA_POSTED_AT, postedAt.toEpochMilli())
        return PendingIntent.getBroadcast(
            context, (action + exerciseId).hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_DONE = "de.martin.trainingsplan.action.SET_DONE"
        const val ACTION_SNOOZE = "de.martin.trainingsplan.action.SET_SNOOZE"
        const val ACTION_SKIP = "de.martin.trainingsplan.action.SET_SKIP"
        const val EXTRA_EXERCISE = "exerciseId"
        const val EXTRA_LOG_ID = "logId"
        const val EXTRA_POSTED_AT = "postedAt"
        const val GROUP = "gtg_sets"
        const val SUMMARY_ID = 1999
        const val REQ_OPEN = 3001
        const val CONFIRM_TIMEOUT_MS = 60_000L
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        fun idFor(exerciseId: String): Int = 2000 + (exerciseId.hashCode() and 0x0FFF)
    }
}
