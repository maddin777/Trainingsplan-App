package de.martin.trainingsplan.platform.notify

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.MorningHintContent
import de.martin.trainingsplan.domain.usecase.WeeklyReviewSummary
import de.martin.trainingsplan.platform.R
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * M7 Hinweis-Benachrichtigungen mit den Texten aus Anhang C: Morgen-Hinweis (/PF6450/), Max-Test offen und
 * Wochenauswertung (/PF6460/) im Kanal `hints`, Fremdeinheit-Nachfrage (/PF5750/) im Kanal `activities`,
 * Technik-Check-Folge (/PF5360/) im Kanal `sets`. Aktionen ohne App-Start laufen über
 * [NotificationActionReceiver]; Aktionen, die die App öffnen, sind direkte Activity-PendingIntents (kein Trampolin).
 */
@Singleton
class HintNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
) {
    private val nm get() = NotificationManagerCompat.from(context)

    private fun can(): Boolean = nm.areNotificationsEnabled()

    private fun text(raw: String?) = PlatformText.resolve(context, raw)

    fun dayCaps(type: DayType): String = context.getString(
        when (type) {
            DayType.HEAVY -> R.string.day_heavy_caps
            DayType.MEDIUM -> R.string.day_medium_caps
            DayType.LIGHT -> R.string.day_light_caps
            DayType.REST -> R.string.day_rest_caps
        },
    )

    /** /PF6450/ „Heute: SCHWER" · „Schock (Jumpsquats), Leitern, Split Squats · 8 Sätze je Übung über den Tag." */
    fun morningText(c: MorningHintContent, exerciseName: (String) -> String?): String {
        if (c.type == DayType.REST) return context.getString(R.string.notif_morning_rest)
        val parts = buildList {
            c.shockExerciseId?.let { add(context.getString(R.string.notif_morning_shock, text(exerciseName(it)))) }
            if (c.ladder) add(context.getString(R.string.notif_morning_ladder))
            if (c.bss) add(context.getString(R.string.notif_morning_bss))
            c.densityExerciseId?.let { add(context.getString(R.string.notif_morning_density, text(exerciseName(it)))) }
            if (c.techCheck) add(context.getString(R.string.notif_morning_tech))
            c.setExerciseIds.distinct().forEach { id -> exerciseName(id)?.let { add(it) } }
        }
        val gtg = c.gtgSets?.let { context.getString(R.string.notif_morning_gtg, it) }
        return listOfNotNull(parts.joinToString(", ").ifEmpty { null }, gtg).joinToString(" · ").ifEmpty { context.getString(R.string.notif_morning_free) } + "."
    }

    @SuppressLint("MissingPermission")
    fun postMorning(c: MorningHintContent, exerciseName: (String) -> String?) {
        if (!can()) return
        val body = morningText(c, exerciseName)
        val open = AppIntents.pending(context, AppIntents.OPEN_TODAY, REQ_MORNING)
        val b = NotificationCompat.Builder(context, NotificationChannels.HINTS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(R.string.notif_morning_title, dayCaps(c.type)))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        if (c.type != DayType.REST) b.addAction(0, context.getString(R.string.notif_action_open), open)
        runCatching { nm.notify(ID_MORNING, b.build()) }
    }

    /** /PF5240/ „Max-Test offen" · „Bitte neu testen: Liegestütze, Rudern." – Jetzt testen · Später. */
    @SuppressLint("MissingPermission")
    fun postMaxTest(exerciseNames: List<String>, afterDeload: Boolean = false) {
        if (!can() || exerciseNames.isEmpty()) return
        val names = exerciseNames.map { text(it) }
        val joined = if (names.size > 1) names.dropLast(1).joinToString(", ") + context.getString(R.string.notif_and) + names.last() else names.single()
        val body = context.getString(if (afterDeload) R.string.notif_maxtest_text_deload else R.string.notif_maxtest_text, joined)
        val open = AppIntents.pending(context, AppIntents.OPEN_MAXTEST, REQ_MAXTEST)
        val later = PendingIntent.getBroadcast(
            context, REQ_MAXTEST_LATER, Intent(context, NotificationActionReceiver::class.java).setAction(ACTION_DISMISS).putExtra(EXTRA_ID, ID_MAXTEST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, NotificationChannels.HINTS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(R.string.notif_maxtest_title))
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.notif_maxtest_now), open)
            .addAction(0, context.getString(R.string.notif_maxtest_later), later)
            .build()
        runCatching { nm.notify(ID_MAXTEST, n) }
    }

    /** /PF5870/ „Deine Woche" · „6 von 7 Tagen erledigt · Dichteblock +2 Sätze. Wie fühlen sich …?" */
    @SuppressLint("MissingPermission")
    fun postWeeklyReview(s: WeeklyReviewSummary) {
        if (!can()) return
        val density = s.densityDiff?.let { d -> context.getString(R.string.notif_review_density, if (d > 0) "+$d" else d.toString()) } ?: ""
        val body = context.getString(R.string.notif_review_text, s.doneDays, s.totalDays, density)
        val open = AppIntents.pending(context, AppIntents.target(AppIntents.OPEN_REVIEW, s.weekStart.toString()), REQ_REVIEW)
        val n = NotificationCompat.Builder(context, NotificationChannels.HINTS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(R.string.notif_review_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.notif_review_action), open)
            .build()
        runCatching { nm.notify(ID_REVIEW, n) }
    }

    /** /PF5750/ „Hat Schwimmen stattgefunden?" · „Geplant 18:00, 45 Min." – Ja · Nicht stattgefunden. */
    @SuppressLint("MissingPermission")
    fun postFollowup(e: ActivityEntry, templateName: String?, typicalMin: Int) {
        if (!can()) return
        val name = text(templateName)
        val time = e.startAt?.let { TIME.format(it.atZone(clock.zone())) } ?: ""
        val n = NotificationCompat.Builder(context, NotificationChannels.ACTIVITIES)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(R.string.notif_followup_title, name))
            .setContentText(context.getString(R.string.notif_followup_text, time, e.durationMin ?: typicalMin))
            // Tipp öffnet das Formular für Dauer/Intensität (/PF5750/).
            .setContentIntent(AppIntents.pending(context, AppIntents.target(AppIntents.OPEN_ACTIVITY, e.id), REQ_FOLLOWUP + (e.id.hashCode() and 0xFFF)))
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.notif_followup_yes), broadcast(ACTION_FOLLOWUP_YES, e.id))
            .addAction(0, context.getString(R.string.notif_followup_no), broadcast(ACTION_FOLLOWUP_NO, e.id))
            .build()
        runCatching { nm.notify(followupId(e.id), n) }
    }

    @SuppressLint("MissingPermission")
    fun postFollowupAnswered(entryId: String, templateName: String?, happened: Boolean) {
        if (!can()) return
        val n = NotificationCompat.Builder(context, NotificationChannels.ACTIVITIES)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(if (happened) R.string.notif_followup_done_yes else R.string.notif_followup_done_no, text(templateName)))
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(ReminderNotifier.CONFIRM_TIMEOUT_MS)
            .setContentIntent(AppIntents.pending(context, AppIntents.target(AppIntents.OPEN_ACTIVITY, entryId), REQ_FOLLOWUP + (entryId.hashCode() and 0xFFF)))
            .build()
        runCatching { nm.notify(followupId(entryId), n) }
    }

    /** /PF5360/ Folge-Benachrichtigung „Kurzer Technik-Check" mit „Technik ok" / „Auffällig" (öffnet den Dialog). */
    @SuppressLint("MissingPermission")
    fun postTechCheck(exerciseId: String, exerciseName: String?) {
        if (!can()) return
        val issue = AppIntents.pending(context, AppIntents.target(AppIntents.OPEN_TECHCHECK, exerciseId), REQ_TECH + (exerciseId.hashCode() and 0xFFF))
        val n = NotificationCompat.Builder(context, NotificationChannels.SETS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(R.string.notif_tech_title, text(exerciseName)))
            .setContentText(context.getString(R.string.notif_tech_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_tech_text)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(issue)
            .addAction(0, context.getString(R.string.notif_tech_ok), broadcast(ACTION_TECH_OK, exerciseId))
            .addAction(0, context.getString(R.string.notif_tech_issue), issue)
            .build()
        runCatching { nm.notify(techId(exerciseId), n) }
    }

    fun cancel(id: Int) = runCatching { nm.cancel(id) }

    private fun broadcast(action: String, ref: String): PendingIntent = PendingIntent.getBroadcast(
        context, (action + ref).hashCode(),
        Intent(context, NotificationActionReceiver::class.java).setAction(action).putExtra(EXTRA_REF, ref),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val ACTION_FOLLOWUP_YES = "de.martin.trainingsplan.action.FOLLOWUP_YES"
        const val ACTION_FOLLOWUP_NO = "de.martin.trainingsplan.action.FOLLOWUP_NO"
        const val ACTION_TECH_OK = "de.martin.trainingsplan.action.TECH_OK"
        const val ACTION_DISMISS = "de.martin.trainingsplan.action.DISMISS"
        const val EXTRA_REF = "ref"
        const val EXTRA_ID = "notificationId"

        // Eigener ID-Bereich (Satz-Erinnerungen belegen 2000–6095).
        const val ID_MORNING = 30001
        const val ID_MAXTEST = 30002
        const val ID_REVIEW = 30003
        const val REQ_MORNING = 3101
        const val REQ_MAXTEST = 3102
        const val REQ_MAXTEST_LATER = 3103
        const val REQ_REVIEW = 3104
        const val REQ_FOLLOWUP = 3200
        const val REQ_TECH = 7200
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        fun followupId(entryId: String): Int = 10000 + (entryId.hashCode() and 0x0FFF)
        fun techId(exerciseId: String): Int = 20000 + (exerciseId.hashCode() and 0x0FFF)

        val ACTIONS = setOf(ACTION_FOLLOWUP_YES, ACTION_FOLLOWUP_NO, ACTION_TECH_OK, ACTION_DISMISS)
    }
}
