package de.martin.trainingsplan.domain.usecase

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** /PF3040/ Domänenereignisse nach jedem Schreibvorgang. */
sealed class DomainEvent {
    data class GtgSetLogged(val exerciseId: String, val date: LocalDate) : DomainEvent()
    data class GtgSetDeleted(val exerciseId: String, val date: LocalDate) : DomainEvent()
    data class PlanChanged(val from: LocalDate?) : DomainEvent()
    data class DayAdjusted(val date: LocalDate) : DomainEvent()
    data class MaxTestRecorded(val exerciseId: String) : DomainEvent()
    data class StageChanged(val exerciseId: String) : DomainEvent()
    data object SettingsChanged : DomainEvent()
    data object ExercisesChanged : DomainEvent()
    /** /PF5760/ Fremdtermin ausgesetzt/wieder eingesetzt oder Termin geändert. */
    data class AppointmentsChanged(val date: LocalDate?) : DomainEvent()
    /** Zeitfenster/Ruhezeiten geändert (/LE942/–/LE946/). */
    data object ReminderConfigChanged : DomainEvent()
    /** /PF5350/ „Später" bzw. „Heute auslassen" aus der Erinnerung. */
    data class GtgSnoozed(val exerciseId: String) : DomainEvent()
    /** /PF5910/ Tageswechsel verarbeitet. */
    data class DayRolledOver(val today: LocalDate) : DomainEvent()
    /** /PF3060/ Geführte Einheit (Schock, Leiter, BSS, Dichteblock) geändert. */
    data class SessionChanged(val date: LocalDate) : DomainEvent()
    /** M5: Fremdeinheit bzw. Aktivitätsart angelegt/geändert/gelöscht (/PF5730/). */
    data class ActivityChanged(val date: LocalDate?) : DomainEvent()
    /** M5: Pause/reduzierter Modus geändert (/PF5810/–/PF5830/). */
    data object PauseChanged : DomainEvent()
    /** M6: Import bzw. „Alle Daten löschen" – Bestand ersetzt. */
    data object DataReplaced : DomainEvent()

    /** /PF3050/ Benachrichtigungsaktionen umgehen das Debounce (sofortige Neuplanung). */
    open val immediate: Boolean get() = this is GtgSnoozed || this is DayRolledOver || this is DataReplaced
}

/**
 * /PF3040/ App-weiter Ereignisbus (MutableSharedFlow, App-Scope). Abonnent: `PlanCoordinator`
 * (:core:platform) mit der Reconcile-Pipeline (/PF3050/): AdjustmentReconciler → TrainingDay-Cache (inkl.
 * Erledigungsgrad) → WarningEngine → AlarmCoordinator.rescheduleAll → (M8 Widget).
 */
@Singleton
class DomainEventBus @Inject constructor() {
    private val _events = MutableSharedFlow<DomainEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<DomainEvent> = _events.asSharedFlow()

    fun emit(event: DomainEvent) {
        _events.tryEmit(event)
    }
}
