package de.martin.trainingsplan.platform.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.platform.SystemAppClock
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.platform.notify.ReminderNotifier
import de.martin.trainingsplan.platform.timer.TimerController
import de.martin.trainingsplan.domain.usecase.DayRolloverUseCase
import de.martin.trainingsplan.domain.usecase.LogGtgSetUseCase
import de.martin.trainingsplan.domain.usecase.SkipGtgTodayUseCase
import de.martin.trainingsplan.domain.usecase.SnoozeGtgUseCase
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** App-weiter Coroutine-Scope (/PF3050/ PlanCoordinator, Timer). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** /PF2080/ AppClock → SystemAppClock. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlatformModule {
    @Binds
    abstract fun clock(impl: SystemAppClock): AppClock

    companion object {
        @Provides
        @Singleton
        @ApplicationScope
        fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** /PF3070/ Lokales Fehlerprotokoll (dieselbe Instanz wie der Absturz-Handler). */
        @Provides
        @Singleton
        fun errorLog(@dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context): de.martin.trainingsplan.domain.diag.ErrorLog =
            de.martin.trainingsplan.platform.diag.CrashReporter.errorLog(context)
    }
}

/** /PF3050/ Zugriff aus Receivern und Dienst (goAsync() + EntryPoint, kein @AndroidEntryPoint). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface PlatformEntryPoint {
    fun alarmCoordinator(): AlarmCoordinator
    fun reminderNotifier(): ReminderNotifier
    fun timerController(): TimerController
    fun dayRollover(): DayRolloverUseCase
    fun logGtgSet(): LogGtgSetUseCase
    fun snoozeGtg(): SnoozeGtgUseCase
    fun skipGtg(): SkipGtgTodayUseCase
    fun reminderLog(): ReminderLogRepository
    fun settings(): SettingsRepository
    fun clock(): AppClock
    /** /PF3050/ Receiver und Worker laufen über die Pipeline (Abweichung 26 aus M4 behoben). */
    fun planCoordinator(): de.martin.trainingsplan.platform.PlanCoordinator
    fun dataTransfer(): de.martin.trainingsplan.domain.repo.DataTransferRepository
    fun backupNotifier(): de.martin.trainingsplan.platform.notify.BackupNotifier
    // M8
    fun widgetUpdater(): de.martin.trainingsplan.platform.widget.WidgetUpdater
    fun sessions(): de.martin.trainingsplan.domain.repo.SessionRepository
    fun activityShortcuts(): de.martin.trainingsplan.platform.shortcut.ActivityShortcuts
    fun quickActivity(): de.martin.trainingsplan.domain.usecase.QuickActivityUseCase
    fun errorLog(): de.martin.trainingsplan.domain.diag.ErrorLog
}
