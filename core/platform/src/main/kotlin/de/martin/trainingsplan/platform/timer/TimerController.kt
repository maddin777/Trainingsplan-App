package de.martin.trainingsplan.platform.timer

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.repo.TimerStateRepository
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.Ids
import de.martin.trainingsplan.platform.R
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.platform.di.ApplicationScope
import de.martin.trainingsplan.platform.notify.AppIntents
import de.martin.trainingsplan.platform.notify.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF2230/–/PF2250/ Steuerung der Timer: Zustand sofort in `timer_state` (Start/Pause/Fortsetzen), Laufzeit über
 * `elapsedRealtime`, Wanduhr-Ende und Boot-Zähler; Vordergrunddienst [WorkoutTimerService]; Absicherung per
 * `setAlarmClock` für Enden ≥ 20 s. Erfüllt /LQ020/, /LB220/, /LB310/, /LB320/.
 */
@Singleton
class TimerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
    private val repo: TimerStateRepository,
    private val settingsRepo: SettingsRepository,
    private val alarms: AlarmCoordinator,
    private val signals: SignalPlayer,
    @ApplicationScope scope: CoroutineScope,
) {
    private val mutex = Mutex()

    /** Alle Timer-Zeilen (aktiv und zuletzt beendet). */
    val states: StateFlow<List<TimerState>> = repo.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun nowElapsed(): Long = clock.elapsedRealtime()

    private fun bootCount(): Int = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) }.getOrDefault(0)

    suspend fun start(kind: TimerKind, refId: String, durationMs: Long?) = mutex.withLock {
        val now = clock.now()
        val state = TimerState(
            Ids.newId(), kind, refId, now, nowElapsed(), bootCount(), durationMs,
            durationMs?.let { now.plusMillis(it) }, null, 0, TimerRunState.RUNNING,
        )
        repo.save(state)
        armFallback(state)
        startService()
        state
    }

    suspend fun pause(kind: TimerKind) = mutex.withLock {
        val s = current(kind) ?: return@withLock
        if (s.state != TimerRunState.RUNNING) return@withLock
        repo.save(s.copy(pausedElapsed = nowElapsed(), state = TimerRunState.PAUSED))
        alarms.cancelTimerEnd()
    }

    suspend fun resume(kind: TimerKind) = mutex.withLock {
        val s = current(kind) ?: return@withLock
        if (s.state != TimerRunState.PAUSED) return@withLock
        val e = nowElapsed()
        val pausedTotal = s.pausedTotalMs + (e - (s.pausedElapsed ?: e))
        val resumed = s.copy(pausedElapsed = null, pausedTotalMs = pausedTotal, state = TimerRunState.RUNNING)
        val updated = resumed.copy(endsAt = resumed.remainingMs(e)?.let { clock.now().plusMillis(it) })
        repo.save(updated)
        armFallback(updated)
        startService()
    }

    /** Stopp/Abbruch (Bestätigung in der App). */
    suspend fun cancel(kind: TimerKind) = mutex.withLock {
        val s = current(kind) ?: return@withLock
        repo.save(s.copy(state = TimerRunState.CANCELLED, pausedElapsed = s.pausedElapsed ?: nowElapsed()))
        alarms.cancelTimerEnd()
    }

    suspend fun markFinished(kind: TimerKind) = mutex.withLock {
        val s = current(kind) ?: return@withLock
        if (!s.isActive) return@withLock
        repo.save(s.copy(state = TimerRunState.FINISHED, pausedElapsed = s.startedElapsed + s.pausedTotalMs + (s.durationMs ?: 0)))
        alarms.cancelTimerEnd()
    }

    suspend fun current(kind: TimerKind): TimerState? = repo.all().firstOrNull { it.kind == kind }

    /** /PF2240/ Absicherung: Prozess getötet → Ende-Signal und Benachrichtigung aus dem Empfänger. */
    suspend fun onFallbackAlarm(kindName: String?) {
        if (WorkoutTimerService.isRunning) return
        val kind = TimerKind.entries.firstOrNull { it.name == kindName } ?: return
        val s = current(kind) ?: return
        if (s.state != TimerRunState.RUNNING) return
        signals.end(settingsRepo.current())
        postEndNotification(kind)
        markFinished(kind)
    }

    /** /PF2250/ Nach Neustart: Ende vorbei → beendet + Hinweis; sonst als pausiert mit Restzeit anbieten. */
    suspend fun recoverAfterBoot() = mutex.withLock {
        val boot = bootCount()
        val now = clock.now()
        val e = nowElapsed()
        repo.all().filter { it.isActive && it.bootCount != boot }.forEach { s ->
            if (s.durationMs == null) {
                // M7 Stoppuhr (aufwärts): läuft über die Wanduhr weiter, pausiert bleibt pausiert.
                val elapsed = if (s.state == TimerRunState.RUNNING) (Duration.between(s.startedAt, now).toMillis() - s.pausedTotalMs).coerceAtLeast(0)
                else s.elapsedMs(s.pausedElapsed ?: s.startedElapsed)
                val paused = s.state == TimerRunState.PAUSED
                repo.save(s.copy(bootCount = boot, startedElapsed = e - elapsed, pausedElapsed = if (paused) e else null, pausedTotalMs = 0))
                return@forEach
            }
            val ends = s.endsAt
            if (ends != null && !ends.isAfter(now) && s.state == TimerRunState.RUNNING) {
                repo.save(s.copy(state = TimerRunState.FINISHED, bootCount = boot, startedElapsed = e, pausedElapsed = e, pausedTotalMs = 0))
                postEndNotification(s.kind, rebooted = true)
            } else {
                val remaining = when {
                    s.state == TimerRunState.RUNNING && ends != null -> Duration.between(now, ends).toMillis()
                    else -> (s.durationMs ?: 0) - ((s.pausedElapsed ?: s.startedElapsed) - s.startedElapsed - s.pausedTotalMs)
                }.coerceAtLeast(0)
                val elapsed = (s.durationMs ?: 0) - remaining
                repo.save(s.copy(bootCount = boot, startedElapsed = e - elapsed, pausedElapsed = e, pausedTotalMs = 0, state = TimerRunState.PAUSED, endsAt = null))
            }
        }
    }

    /** Beim Öffnen der App: laufender Timer ohne Dienst (Prozess beendet) → Dienst wieder starten. */
    suspend fun ensureServiceForActive() {
        recoverAfterBoot()
        if (repo.all().any { it.state == TimerRunState.RUNNING } && !WorkoutTimerService.isRunning) startService()
    }

    private fun armFallback(s: TimerState) {
        val ends = s.endsAt ?: return
        if ((s.durationMs ?: 0) >= FALLBACK_MIN_MS) alarms.scheduleTimerEnd(s.kind.name, ends) else alarms.cancelTimerEnd()
    }

    private fun startService() {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, WorkoutTimerService::class.java)) }
    }

    @SuppressLint("MissingPermission")
    fun postEndNotification(kind: TimerKind, rebooted: Boolean = false) {
        val (title, text) = when {
            rebooted -> titleFor(kind) to context.getString(R.string.timer_ended_during_reboot)
            kind == TimerKind.DENSITY -> context.getString(R.string.timer_density_done) to context.getString(R.string.timer_density_done_text)
            else -> context.getString(R.string.timer_rest_over) to context.getString(R.string.timer_rest_over_text)
        }
        val n = NotificationCompat.Builder(context, NotificationChannels.TIMER_ALERT)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(AppIntents.pending(context, AppIntents.OPEN_TIMER, REQ_ALERT))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ALERT_ID, n) }
    }

    fun titleFor(kind: TimerKind): String = context.getString(
        when (kind) {
            TimerKind.DENSITY -> R.string.timer_density
            TimerKind.LADDER_REST -> R.string.timer_ladder_rest
            TimerKind.SHOCK_REST -> R.string.timer_shock_rest
            TimerKind.SET_REST -> R.string.timer_set_rest
            TimerKind.STOPWATCH -> R.string.timer_stopwatch
        },
    )

    companion object {
        const val FALLBACK_MIN_MS = 20_000L
        const val ALERT_ID = 4002
        const val REQ_ALERT = 3003
    }
}
