package de.martin.trainingsplan.platform.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.model.ReminderAction
import de.martin.trainingsplan.domain.model.ReminderKind
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.DayRolloverUseCase
import de.martin.trainingsplan.domain.usecase.Ids
import de.martin.trainingsplan.domain.usecase.LogGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.ObserveGtgDayUseCase
import de.martin.trainingsplan.domain.usecase.ObserveReminderPlanUseCase
import de.martin.trainingsplan.domain.usecase.ReminderDayPlan
import de.martin.trainingsplan.domain.usecase.ReminderPlanning
import de.martin.trainingsplan.domain.usecase.SkipGtgTodayUseCase
import de.martin.trainingsplan.domain.usecase.SnoozeGtgUseCase
import de.martin.trainingsplan.platform.R
import de.martin.trainingsplan.domain.gtg.MinGapPolicy
import de.martin.trainingsplan.platform.timer.SignalPlayer
import de.martin.trainingsplan.domain.hint.HintEvent
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.usecase.ActivityFollowupUseCase
import de.martin.trainingsplan.domain.usecase.HintPlanningUseCase
import de.martin.trainingsplan.domain.usecase.MorningHintUseCase
import de.martin.trainingsplan.domain.usecase.TechCheckUseCase
import de.martin.trainingsplan.domain.usecase.WeeklyReviewSummaryUseCase
import de.martin.trainingsplan.platform.notify.HintNotifier
import de.martin.trainingsplan.platform.notify.PlatformText
import de.martin.trainingsplan.platform.notify.ReminderNotifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF2210/ Next-Alarm-Prinzip: je Ereignistyp genau ein Alarm (eigener requestCode), der auf das nächste Ereignis
 * zeigt; nach jedem Auslösen und jeder Änderung neu berechnet. /PF2220/ exakt (`setExactAndAllowWhileIdle`) bzw.
 * inexakt (`setAndAllowWhileIdle`), wenn `canScheduleExactAlarms()` false ist. Ereignistypen in M3:
 * Satz-Erinnerung und Tageswechsel (/PF5910/); Timer-Absicherung über [scheduleTimerEnd] (/PF2240/).
 * Erfüllt /LQ010/, /LZ030/, /LZ340/.
 */
@Singleton
class AlarmCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
    private val reminders: ObserveReminderPlanUseCase,
    private val observeGtgDay: ObserveGtgDayUseCase,
    private val settingsRepo: SettingsRepository,
    private val logRepo: ReminderLogRepository,
    private val notifier: ReminderNotifier,
    private val rollover: DayRolloverUseCase,
    private val logGtgSet: LogGtgSetUseCase,
    private val snooze: SnoozeGtgUseCase,
    private val skip: SkipGtgTodayUseCase,
    // M7: Hinweise, Nachfrage, Technik-Check
    private val hints: HintPlanningUseCase,
    private val hintNotifier: HintNotifier,
    private val morningHint: MorningHintUseCase,
    private val weeklySummary: WeeklyReviewSummaryUseCase,
    private val followup: ActivityFollowupUseCase,
    private val techCheck: TechCheckUseCase,
    private val activityRepo: ActivityRepository,
    private val exerciseRepo: ExerciseRepository,
    private val signalPlayer: SignalPlayer,
) {
    private val mutex = Mutex()
    private val am: AlarmManager get() = context.getSystemService(AlarmManager::class.java)

    /** Zuletzt gestellter Plan (für Diagnose/Tests). */
    @Volatile var lastPlan: ReminderDayPlan? = null
        private set

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    /** /PF2270/ Alle Alarme neu stellen (App-Start, Vordergrund, Receiver, Pipeline). Idempotent. */
    suspend fun rescheduleAll(reason: String = "") = mutex.withLock {
        val plan = runCatching { reminders.snapshot() }.getOrNull()
        lastPlan = plan
        val next = plan?.takeIf { it.active }?.plan?.next
        if (next != null) {
            set(REQ_SET, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_SET)
                .putExtra(AlarmReceiver.EXTRA_PLANNED_AT, next.at.toEpochMilli())
                .putExtra(AlarmReceiver.EXTRA_EXERCISES, next.exerciseIds.toTypedArray()), next.at)
        } else {
            cancel(REQ_SET, AlarmReceiver.ACTION_SET)
        }
        val rolloverAt = plan?.dayRolloverAt ?: ReminderPlanning.dayRolloverAt(clock.today(), clock.zone())
        set(REQ_ROLLOVER, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_ROLLOVER), rolloverAt)
        // M7: ein Alarm für den nächsten Hinweis (Morgen-Hinweis, Wochenauswertung, Max-Test, Nachfrage) – Next-Alarm-Prinzip.
        val hint = runCatching { hints.next() }.getOrNull()
        lastHint = hint
        if (hint != null) {
            set(REQ_HINT, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_HINT)
                .putExtra(AlarmReceiver.EXTRA_PLANNED_AT, hint.at.toEpochMilli()), hint.at)
        } else {
            cancel(REQ_HINT, AlarmReceiver.ACTION_HINT)
        }
        // Signalton, sobald der Mindestabstand nach einem Satz abgelaufen ist (Nutzerwunsch 16.11.2026).
        val gapAt = runCatching { nextGapReadyAt() }.getOrNull()
        if (gapAt != null) {
            set(REQ_GAP, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_GAP), gapAt)
        } else {
            cancel(REQ_GAP, AlarmReceiver.ACTION_GAP)
        }
        plan
    }

    /** Frühester Zeitpunkt in der Zukunft, ab dem eine Übung mit offenem Tagesziel wieder „bereit" ist. */
    private suspend fun nextGapReadyAt(): Instant? {
        val overview = observeGtgDay(clock.today()).first()
        if (!overview.settings[SettingsCatalog.remindersEnabled]) return null
        val now = clock.now()
        return overview.exercises
            .filter { !it.isSkipped && !it.isTargetReached }
            .mapNotNull { MinGapPolicy.readyAt(it.lastSetAt, it.minGapMin) }
            .filter { it.isAfter(now) }
            .minOrNull()
    }

    /** Mindestabstand abgelaufen: Signalton/Vibration nach den Signal-Einstellungen (/LE950/–/LE962/). */
    suspend fun onGapFired() {
        val settings = settingsRepo.current()
        if (!settings[SettingsCatalog.remindersEnabled]) return
        signalPlayer.end(settings)
    }

    /** Zuletzt gestellter Hinweis-Alarm (für Diagnose/Tests). */
    @Volatile var lastHint: HintEvent? = null
        private set

    /**
     * M7 Hinweis-Alarm ausgelöst: alle zum Zeitpunkt gehörenden Ereignisse ausliefern und im `reminder_log` vermerken.
     * Neuplanung übernimmt der Aufrufer (`PlanCoordinator.run()`).
     */
    suspend fun onHintFired(plannedAt: Instant) {
        val now = clock.now()
        val logs = logRepo.since(plannedAt.minus(Duration.ofDays(1)))
        val due = runCatching { hints.dueAt(plannedAt) }.getOrDefault(emptyList())
            .filter { it is HintEvent.Followup || !de.martin.trainingsplan.domain.hint.HintScheduler.alreadyDelivered(it, logs) }
        val exercises = exerciseRepo.observeExercises().first().associateBy { it.id }
        due.forEach { e ->
            runCatching {
                when (e) {
                    is HintEvent.Morning -> morningHint(e.date)?.let { c -> hintNotifier.postMorning(c) { id -> exercises[id]?.name } }
                    is HintEvent.WeeklyReview -> hintNotifier.postWeeklyReview(weeklySummary(e.weekStart))
                    is HintEvent.MaxTestDue -> hintNotifier.postMaxTest(e.exerciseIds.mapNotNull { exercises[it]?.name }, e.afterDeload)
                    is HintEvent.Followup -> followup.markAsked(e.entryId)?.let { entry ->
                        val t = activityRepo.observeTemplates().first().firstOrNull { it.id == entry.templateId }
                        hintNotifier.postFollowup(entry, t?.name, t?.typicalDurationMin ?: 45)
                    }
                }
                val refs = when (e) {
                    is HintEvent.MaxTestDue -> e.exerciseIds
                    is HintEvent.Followup -> listOf(e.entryId)
                    else -> emptyList()
                }
                logRepo.insert(ReminderLogEntry(Ids.newId(), e.kind, e.at, now, refs))
            }
        }
    }

    /** M7 Aktionen der Hinweis-Benachrichtigungen (ohne App-Start). */
    suspend fun onHintAction(action: String, ref: String?, notificationId: Int) {
        when (action) {
            HintNotifier.ACTION_FOLLOWUP_YES, HintNotifier.ACTION_FOLLOWUP_NO -> {
                val id = ref ?: return
                val happened = action == HintNotifier.ACTION_FOLLOWUP_YES
                val e = followup.answer(id, happened) ?: return
                val name = activityRepo.observeTemplates().first().firstOrNull { it.id == e.templateId }?.name
                hintNotifier.postFollowupAnswered(id, name, happened)
            }
            HintNotifier.ACTION_TECH_OK -> {
                val id = ref ?: return
                techCheck.markOk(id)
                hintNotifier.cancel(HintNotifier.techId(id))
            }
            HintNotifier.ACTION_DISMISS -> if (notificationId != 0) hintNotifier.cancel(notificationId)
        }
    }

    /** Satz-Erinnerung ausgelöst: protokollieren (/PF2430/), Benachrichtigungen, Neuplanung. */
    suspend fun onSetReminderFired(plannedAt: Instant, exerciseIds: List<String>) {
        val now = clock.now()
        val settings = settingsRepo.current()
        val overview = observeGtgDay(clock.today()).first()
        val due = overview.exercises.filter { it.exercise.id in exerciseIds && !it.isSkipped && !it.isTargetReached }
        val logId = Ids.newId()
        logRepo.insert(ReminderLogEntry(logId, ReminderKind.SET, plannedAt, now, due.map { it.exercise.id }))
        val plan = rescheduleAll("set-fired")
        if (settings[SettingsCatalog.remindersEnabled] && due.isNotEmpty()) {
            notifier.postSetReminders(
                due, logId, settings[SettingsCatalog.gtgMinGapMin], settings[SettingsCatalog.remindersSnoozeMin], plan?.plan?.next?.at,
            )
        }
    }

    /**
     * /PF5910/ Tageswechsel-Alarm: protokollieren und Tageszeilen nachholen. Reconciler, Cache, Warnungen und
     * Neuplanung übernimmt der Aufrufer über `PlanCoordinator.run()` (Abweichung 26 behoben).
     */
    suspend fun onRollover() {
        logRepo.insert(ReminderLogEntry(Ids.newId(), ReminderKind.DAY_ROLLOVER, clock.now(), clock.now(), emptyList()))
        runCatching { rollover.invoke(emitEvent = false) }
    }

    /** /PF5350/ Aktionen der Satz-Erinnerung; Aktionen auf Erinnerungen älter als 12 h werden nicht ausgeführt. */
    suspend fun onNotificationAction(action: String, exerciseId: String, logId: String?, postedAt: Instant?) {
        val now = clock.now()
        if (postedAt != null && Duration.between(postedAt, now) > MAX_ACTION_AGE) {
            notifier.postInfo(exerciseId, context.getString(R.string.notif_expired))
            return
        }
        val settings = settingsRepo.current()
        when (action) {
            ReminderNotifier.ACTION_DONE -> {
                val r = logGtgSet(exerciseId, source = SetSource.NOTIFICATION)
                if (r != null) {
                    val st = observeGtgDay(clock.today()).first().exercises.firstOrNull { it.exercise.id == exerciseId }
                    notifier.postConfirmation(exerciseId, st?.exercise?.name ?: "", r, st?.target?.target ?: r.doneToday, settings[SettingsCatalog.gtgMinGapMin])
                    // /PF5360/ Technik-Check-Folge aus der Benachrichtigung heraus
                    if (runCatching { techCheck.isDue(exerciseId) }.getOrDefault(false)) hintNotifier.postTechCheck(exerciseId, st?.exercise?.name)
                }
                logId?.let { logRepo.setAction(it, ReminderAction.DONE, now) }
            }
            ReminderNotifier.ACTION_SNOOZE -> {
                val until = snooze(exerciseId)
                notifier.postInfo(exerciseId, context.getString(R.string.notif_snoozed, notifier.formatTime(until)))
                logId?.let { logRepo.setAction(it, ReminderAction.SNOOZE, now) }
            }
            ReminderNotifier.ACTION_SKIP -> {
                skip(exerciseId, true)
                val name = observeGtgDay(clock.today()).first().exercises.firstOrNull { it.exercise.id == exerciseId }?.exercise?.name
                notifier.postInfo(exerciseId, context.getString(R.string.notif_skipped, PlatformText.resolve(context, name)))
                logId?.let { logRepo.setAction(it, ReminderAction.SKIP_TODAY, now) }
            }
        }
        // /PF3050/ Benachrichtigungsaktionen umgehen das Debounce: der Receiver ruft danach PlanCoordinator.run().
    }

    // ---------------------------------------------------------------- Timer-Absicherung /PF2240/

    /** `setAlarmClock` für Timer-Enden ≥ 20 s (Doze-befreit). */
    fun scheduleTimerEnd(kind: String, at: Instant) {
        val pi = pending(REQ_TIMER, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_TIMER).putExtra(AlarmReceiver.EXTRA_KIND, kind))
        try {
            if (canScheduleExact()) {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at.toEpochMilli(), null), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pi)
        }
    }

    fun cancelTimerEnd() = cancel(REQ_TIMER, AlarmReceiver.ACTION_TIMER)

    // ---------------------------------------------------------------- intern

    private fun pending(req: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(context, req, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun set(req: Int, intent: Intent, at: Instant) {
        val pi = pending(req, intent)
        val t = at.toEpochMilli()
        try {
            if (canScheduleExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
        }
    }

    private fun cancel(req: Int, action: String) {
        am.cancel(pending(req, Intent(context, AlarmReceiver::class.java).setAction(action)))
    }

    companion object {
        const val REQ_SET = 1001
        const val REQ_ROLLOVER = 1002
        const val REQ_TIMER = 1003
        const val REQ_HINT = 1004
        const val REQ_GAP = 1005
        val MAX_ACTION_AGE: Duration = Duration.ofHours(12)
    }
}
