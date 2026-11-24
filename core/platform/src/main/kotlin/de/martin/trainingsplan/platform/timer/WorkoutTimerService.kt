package de.martin.trainingsplan.platform.timer

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.EntryPointAccessors
import de.martin.trainingsplan.domain.density.DensityEngine
import de.martin.trainingsplan.domain.density.TempoCycle
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import kotlinx.coroutines.flow.first
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.platform.R
import de.martin.trainingsplan.platform.di.PlatformEntryPoint
import de.martin.trainingsplan.platform.notify.AppIntents
import de.martin.trainingsplan.platform.notify.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * /PF2230/ Vordergrunddienst vom Typ `specialUse` (Unterart `workout_interval_timer`) mit dauerhafter
 * Benachrichtigung (Countdown-Chronometer, Pause/Weiter, Stopp → App). Hält ein PARTIAL_WAKE_LOCK mit Timeout
 * (Restdauer + 10 s), erzeugt Vorwarnung und Ende-Signal selbst und beendet sich bei Timerende. /PF6430/, /PF6440/.
 * Wird nur aus der sichtbaren App gestartet (FGS-Startbeschränkungen ab API 31).
 */
class WorkoutTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastShown: Pair<String, TimerRunState>? = null
    private val preWarned = mutableSetOf<String>()
    private var cachedSettings: Pair<String, de.martin.trainingsplan.domain.settings.Settings>? = null

    private val ep by lazy { EntryPointAccessors.fromApplication(applicationContext, PlatformEntryPoint::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        NotificationChannelsHolder.ensure(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = ep.timerController()
        val active = controller.states.value.firstOrNull { it.isActive }
        goForeground(active?.let { build(it) } ?: placeholder())
        when (intent?.action) {
            ACTION_PAUSE -> scope.launch { active?.let { controller.pause(it.kind) } }
            ACTION_RESUME -> scope.launch { active?.let { controller.resume(it.kind) } }
        }
        if (loop?.isActive != true) loop = scope.launch { tick() }
        return START_NOT_STICKY
    }

    private suspend fun tick() {
        val controller = ep.timerController()
        while (scope.isActive) {
            val s = controller.states.value.firstOrNull { it.isActive }
            if (s == null) {
                stopForegroundCompat()
                stopSelf()
                return
            }
            val e = controller.nowElapsed()
            val remaining = s.remainingMs(e)
            val key = s.id to s.state
            if (key != lastShown) {
                lastShown = key
                runCatching { NotificationManagerCompat.from(this).notify(ONGOING_ID, build(s)) }
                // Stoppuhr (M7) braucht kein Ende-Signal → kein Wake-Lock.
                if (s.kind != TimerKind.STOPWATCH) holdWakeLock(remaining) else releaseWakeLock()
            }
            if (s.state == TimerRunState.RUNNING && remaining != null) {
                // Einstellungen nur einmal je Timer lesen (/PF2440/ Akku).
                val settings = cachedSettings?.takeIf { it.first == s.id }?.second
                    ?: ep.settings().current().also { cachedSettings = s.id to it }
                if (s.kind == TimerKind.DENSITY && s.id !in preWarned) {
                    val pre = DensityEngine.preEndSeconds(settings)
                    if (pre != null && (s.durationMs ?: 0) > pre * 1000L && remaining <= pre * 1000L) {
                        preWarned += s.id
                        SignalPlayerHolder.pre(this, settings)
                    }
                }
                if (s.kind == TimerKind.DENSITY && remaining > 0) runCatching { tempo(s, e, settings) }
                if (remaining <= 0) {
                    SignalPlayerHolder.end(this, settings)
                    controller.postEndNotification(s.kind)
                    controller.markFinished(s.kind)
                }
            }
            delay(TICK_MS)
        }
    }

    // ------------------------------------------------------------ M8 Tempo-Variante (/PF5490/, /LE540/)
    private var tempoFor: String? = null
    private var tempoParams: TempoCycle.Params? = null
    private var tempoLast: Long = -1L
    private val tempoSignal by lazy { TempoSignal() }

    /**
     * Signale aus der laufenden Zeit (ohne Pausen) – nach „Weiter" setzt der Zyklus fort. Maßgeblich ist die beim
     * Start im Block gespeicherte Tempo-Einstellung (`density_block.tempo_enabled`), Sekundenwerte aus den Einstellungen.
     */
    private suspend fun tempo(s: TimerState, nowElapsed: Long, settings: de.martin.trainingsplan.domain.settings.Settings) {
        if (tempoFor != s.id) {
            tempoFor = s.id
            tempoLast = -1L
            val date = java.time.LocalDate.ofInstant(s.startedAt, ep.clock().zone())
            val block = runCatching { ep.sessions().observeDensity(date).first().firstOrNull { it.id == s.refId } }.getOrNull()
            val enabled = block?.tempoEnabled ?: settings[SettingsCatalog.densityTempoEnabled]
            tempoParams = if (enabled) {
                TempoCycle.Params(settings[SettingsCatalog.densityTempoDownSec], settings[SettingsCatalog.densityTempoPauseSec])
            } else null
        }
        val p = tempoParams ?: return
        val el = s.elapsedMs(nowElapsed)
        // Wiederaufnahme mitten im Block (z. B. nach Prozessneustart): keine nachgeholten Signale.
        if (tempoLast < 0 && el > TICK_MS * 5) tempoLast = el
        val cues = TempoCycle.cuesBetween(tempoLast, el, p)
        tempoLast = maxOf(tempoLast, el)
        cues.lastOrNull()?.let { tempoSignal.play(it, settings) }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    private fun holdWakeLock(remaining: Long?) {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "trainingsplan:timer").apply {
            setReferenceCounted(false)
            acquire((remaining ?: MAX_WAKE_MS).coerceAtMost(MAX_WAKE_MS) + WAKE_EXTRA_MS)
        }
    }

    private fun goForeground(n: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        runCatching { ServiceCompat.startForeground(this, ONGOING_ID, n, type) }
    }

    private fun stopForegroundCompat() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
    }

    private fun placeholder(): Notification = NotificationCompat.Builder(this, NotificationChannels.TIMER_ONGOING)
        .setSmallIcon(R.drawable.ic_stat_training)
        .setContentTitle(getString(R.string.timer_running))
        .setOngoing(true)
        .setSilent(true)
        .build()

    private fun build(s: TimerState): Notification {
        val controller = ep.timerController()
        val b = NotificationCompat.Builder(this, NotificationChannels.TIMER_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(controller.titleFor(s.kind))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(AppIntents.pending(this, AppIntents.OPEN_TIMER, REQ_CONTENT))
        if (s.state == TimerRunState.RUNNING && s.durationMs == null) {
            // M7 Stoppuhr (/PF5730/): Chronometer aufwärts, „Stopp" öffnet die App zur Bestätigung.
            b.setUsesChronometer(true)
                .setChronometerCountDown(false)
                .setWhen(System.currentTimeMillis() - s.elapsedMs(controller.nowElapsed()))
                .setShowWhen(true)
                .setContentText(getString(R.string.timer_stopwatch_running))
                .addAction(0, getString(R.string.timer_action_pause), serviceIntent(ACTION_PAUSE))
        } else if (s.state == TimerRunState.RUNNING) {
            val remaining = s.remainingMs(controller.nowElapsed()) ?: 0
            b.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(System.currentTimeMillis() + remaining)
                .setShowWhen(true)
                .setContentText(getString(R.string.timer_running))
                .addAction(0, getString(R.string.timer_action_pause), serviceIntent(ACTION_PAUSE))
        } else {
            b.setContentText(getString(R.string.timer_paused))
                .addAction(0, getString(R.string.timer_action_resume), serviceIntent(ACTION_RESUME))
        }
        // /PF6430/ Stopp mit Bestätigung in der App.
        b.addAction(0, getString(R.string.timer_action_stop), AppIntents.pending(this, AppIntents.OPEN_TIMER, REQ_STOP))
        return b.build()
    }

    private fun serviceIntent(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, WorkoutTimerService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    override fun onDestroy() {
        isRunning = false
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        if (tempoFor != null) runCatching { tempoSignal.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        const val ACTION_PAUSE = "de.martin.trainingsplan.timer.PAUSE"
        const val ACTION_RESUME = "de.martin.trainingsplan.timer.RESUME"
        const val ONGOING_ID = 4001
        const val REQ_CONTENT = 3004
        const val REQ_STOP = 3005
        const val TICK_MS = 200L
        const val MAX_WAKE_MS = 60 * 60_000L
        const val WAKE_EXTRA_MS = 10_000L
    }
}

private object NotificationChannelsHolder {
    fun ensure(service: Service) = NotificationChannels.ensure(service)
}

private object SignalPlayerHolder {
    fun end(service: Service, s: de.martin.trainingsplan.domain.settings.Settings) = SignalPlayer(service.applicationContext).end(s)
    fun pre(service: Service, s: de.martin.trainingsplan.domain.settings.Settings) = SignalPlayer(service.applicationContext).preWarning(s)
}
