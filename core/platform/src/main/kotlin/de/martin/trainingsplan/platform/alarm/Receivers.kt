package de.martin.trainingsplan.platform.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.EntryPointAccessors
import de.martin.trainingsplan.platform.di.PlatformEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/** goAsync() + EntryPoint (/PF3050/): Arbeit auf IO, `finish()` immer im finally. */
internal fun BroadcastReceiver.runAsync(context: Context, block: suspend (PlatformEntryPoint) -> Unit) {
    val pending = goAsync()
    val ep = EntryPointAccessors.fromApplication(context.applicationContext, PlatformEntryPoint::class.java)
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            runCatching { block(ep) }.onFailure {
                // /PF3070/ nicht tödliche Fehler im Hintergrund protokollieren
                de.martin.trainingsplan.platform.diag.CrashReporter.report(context, it, "Receiver ${this@runAsync.javaClass.simpleName}")
            }
        } finally {
            pending?.finish()
        }
    }
}

/** /PF2210/ Empfänger der App-Alarme: Satz-Erinnerung, Tageswechsel, Timer-Ende (Absicherung /PF2240/). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SET -> {
                val planned = Instant.ofEpochMilli(intent.getLongExtra(EXTRA_PLANNED_AT, 0L))
                val ids = intent.getStringArrayExtra(EXTRA_EXERCISES)?.toList().orEmpty()
                runAsync(context) { it.alarmCoordinator().onSetReminderFired(planned, ids) }
            }
            ACTION_ROLLOVER -> runAsync(context) {
                it.alarmCoordinator().onRollover()
                it.planCoordinator().run()
            }
            ACTION_GAP -> runAsync(context) { it.alarmCoordinator().onGapFired() }
            ACTION_TIMER -> runAsync(context) { it.timerController().onFallbackAlarm(intent.getStringExtra(EXTRA_KIND)) }
            ACTION_HINT -> {
                val planned = Instant.ofEpochMilli(intent.getLongExtra(EXTRA_PLANNED_AT, 0L))
                runAsync(context) {
                    it.alarmCoordinator().onHintFired(planned)
                    it.planCoordinator().run()
                }
            }
        }
    }

    companion object {
        /** M7: Morgen-Hinweis, Wochenauswertung, Max-Test-Erinnerung, Nachfrage „fand statt?". */
        const val ACTION_HINT = "de.martin.trainingsplan.alarm.HINT"
        /** Mindestabstand zwischen zwei Sätzen abgelaufen → Signalton. */
        const val ACTION_GAP = "de.martin.trainingsplan.alarm.GAP_READY"
        const val ACTION_SET ="de.martin.trainingsplan.alarm.SET_REMINDER"
        const val ACTION_ROLLOVER = "de.martin.trainingsplan.alarm.DAY_ROLLOVER"
        const val ACTION_TIMER = "de.martin.trainingsplan.alarm.TIMER_END"
        const val EXTRA_PLANNED_AT = "plannedAt"
        const val EXTRA_EXERCISES = "exerciseIds"
        const val EXTRA_KIND = "kind"
    }
}

/**
 * /PF2270/ Wiederherstellung: BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED, DATE_CHANGED
 * (Zusatzsignal) und SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED → Tageswechsel nachholen + PlanCoordinator.run().
 * Beim Booten wird kein Vordergrunddienst gestartet; Timer werden nach /PF2250/ bewertet.
 */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED) return
        runAsync(context) { ep ->
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) ep.timerController().recoverAfterBoot()
            runCatching { ep.dayRollover().invoke(emitEvent = false) }
            // /PF3050/ Reconciler → Cache → Warnungen → rescheduleAll
            ep.planCoordinator().run()
        }
    }

    companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
