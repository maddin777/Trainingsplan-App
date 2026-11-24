package de.martin.trainingsplan

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import de.martin.trainingsplan.domain.usecase.DayRolloverUseCase
import de.martin.trainingsplan.platform.PlanCoordinator
import de.martin.trainingsplan.platform.di.ApplicationScope
import de.martin.trainingsplan.platform.notify.NotificationChannels
import de.martin.trainingsplan.platform.timer.TimerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * /PF6060/ Keine blockierenden Initialisierungen in onCreate (Seed im Room-Callback, Alarmplanung asynchron).
 * /PF6410/ Kanäle idempotent anlegen; /PF3050/ PlanCoordinator starten (vor dem ersten Ereignis);
 * /PF2270/ /PF5910/ Prozessstart: Tageswechsel nachholen, Timer nach Neustart bewerten, Pipeline (inkl. Alarme).
 * M6: DailyMaintenanceWorker (WorkManager) einplanen.
 */
@HiltAndroidApp
class TrainingsplanApp : Application() {
    @Inject lateinit var planCoordinator: PlanCoordinator
    @Inject lateinit var rollover: DayRolloverUseCase
    @Inject lateinit var timers: TimerController
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onCreate() {
        // /PF3070/ Absturz-Handler zuerst (ohne DI), damit auch Fehler bei der Initialisierung protokolliert werden.
        runCatching { de.martin.trainingsplan.platform.diag.CrashReporter.install(this) }
        super.onCreate()
        runCatching { NotificationChannels.ensure(this) }
        planCoordinator.start()
        appScope.launch(Dispatchers.IO) {
            runCatching { timers.recoverAfterBoot() }
            runCatching { rollover.invoke(emitEvent = false) }
            // /PF3050/ Reconciler → Cache → Warnungen → Alarme
            runCatching { planCoordinator.run() }
        }
        // M6: tägliche Wartung (Log-Bereinigung, Sicherheitsnetz-Neuplanung, Backup-Erinnerung)
        runCatching { de.martin.trainingsplan.platform.work.DailyMaintenanceWorker.schedule(this) }
    }
}
