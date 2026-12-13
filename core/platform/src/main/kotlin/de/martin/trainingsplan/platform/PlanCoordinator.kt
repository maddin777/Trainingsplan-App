package de.martin.trainingsplan.platform

import de.martin.trainingsplan.domain.diag.ErrorLog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.DomainEventBus
import de.martin.trainingsplan.domain.usecase.EnsureTrainingDayUseCase
import de.martin.trainingsplan.domain.usecase.ReconcileAdjustmentsUseCase
import de.martin.trainingsplan.domain.usecase.ReconcileWarningsUseCase
import de.martin.trainingsplan.domain.usecase.UpdateCompletionUseCase
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.platform.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF3050/ Reconcile-Pipeline: reagiert auf DomainEvents in fester Reihenfolge –
 * (1) AdjustmentReconciler (/PF5770/), (2) TrainingDay-Cache inkl. Erledigungsgrad (/PF4160/, /PF5860/),
 * (3) WarningEngine (/PF5670/), (4) AlarmCoordinator.rescheduleAll, (5) Widget (M8).
 * Ereignisse innerhalb 300 ms werden zusammengefasst; `immediate`-Ereignisse (Benachrichtigungsaktionen,
 * Tageswechsel, Import) umgehen das Debounce. Receiver, Worker und App-Start rufen [run] direkt auf.
 */
@Singleton
class PlanCoordinator @Inject constructor(
    private val bus: DomainEventBus,
    private val clock: AppClock,
    private val reconcileAdjustments: ReconcileAdjustmentsUseCase,
    private val ensureTrainingDay: EnsureTrainingDayUseCase,
    private val updateCompletion: UpdateCompletionUseCase,
    private val reconcileWarnings: ReconcileWarningsUseCase,
    private val alarms: AlarmCoordinator,
    @ApplicationScope private val scope: CoroutineScope,
    private val errorLog: ErrorLog,
    private val widget: de.martin.trainingsplan.platform.widget.WidgetUpdater,
    private val shortcuts: de.martin.trainingsplan.platform.shortcut.ActivityShortcuts,
    private val weekPlanMigration: WeekPlanMigration,
) {
    private val started = AtomicBoolean(false)
    private val mutex = Mutex()

    /** Startet die Abonnements (vor dem ersten emit, der Bus hat kein Replay). Idempotent. */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) { bus.events.filter { !it.immediate }.debounce(DEBOUNCE_MS).collect { run() } }
        scope.launch(Dispatchers.IO) { bus.events.filter { it.immediate }.collect { run() } }
    }

    /** Ein Durchlauf der Pipeline; jeder Schritt einzeln abgesichert (ein Fehler blockiert die Alarme nicht). */
    suspend fun run() = mutex.withLock {
        val today = clock.today()
        step("weekPlanMigration") { weekPlanMigration.run() }
        step("reconcile") { reconcileAdjustments() }
        step("trainingDay") { ensureTrainingDay(today) }
        step("completion") { updateCompletion(today) }
        step("completionYesterday") { updateCompletion(today.minusDays(1)) }
        step("warnings") { reconcileWarnings() }
        step("alarms") { alarms.rescheduleAll("pipeline") }
        // M8: (5) Widget und dynamische App-Verknüpfungen
        step("widget") { widget.updateAll() }
        step("shortcuts") { shortcuts.publish() }
        Unit
    }

    /** /PF3070/ Fehler eines Schritts werden protokolliert, blockieren aber die folgenden Schritte nicht. */
    private suspend fun step(name: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            runCatching { errorLog.log(ErrorLog.KIND_ERROR, e, "Pipeline-Schritt $name", Thread.currentThread().name) }
        }
    }

    companion object {
        const val DEBOUNCE_MS = 300L
    }
}
