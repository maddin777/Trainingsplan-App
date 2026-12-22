package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.SetLog
import de.martin.trainingsplan.domain.plan.ProgramBlock
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject

/** Freie Satzblöcke: jeder Satz wird sofort gespeichert (/PF3060/). */
class SetBlockUseCases @Inject constructor(
    private val sessionRepo: SessionRepository,
    private val planRepo: PlanRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    fun observe(date: LocalDate, itemKey: String): Flow<List<SetLog>> =
        sessionRepo.observeSetLogs(date, date).map { l -> l.filter { it.itemKey == itemKey }.sortedBy { it.idx } }

    /** Nächsten Satz speichern; liefert die neue Anzahl (null = schon alle). Mit dem letzten gilt der Block als erledigt. */
    suspend fun logSet(date: LocalDate, block: ProgramBlock.SetBlock): Int? {
        val done = observe(date, block.itemKey).first()
        if (done.size >= block.sets) return null
        val idx = (done.maxOfOrNull { it.idx } ?: 0) + 1
        sessionRepo.addSetLog(SetLog(Ids.newId(), date, block.itemKey, block.exerciseId, idx, block.reps, clock.now()))
        // Die Statuszeile hält den Block auch dann am Tag, wenn die Übung später deaktiviert wird.
        setStatus(date, block.itemKey, if (done.size + 1 >= block.sets) ItemStatus.DONE else ItemStatus.OPEN)
        bus.emit(DomainEvent.SessionChanged(date))
        return done.size + 1
    }

    suspend fun undoLast(date: LocalDate, itemKey: String) {
        val last = observe(date, itemKey).first().lastOrNull() ?: return
        sessionRepo.deleteSetLog(last.id)
        setStatus(date, itemKey, ItemStatus.OPEN)
        bus.emit(DomainEvent.SessionChanged(date))
    }

    /** Status setzen, ohne eine Volumenanpassung der Zeile zu verlieren. */
    private suspend fun setStatus(date: LocalDate, itemKey: String, status: ItemStatus) {
        val existing = planRepo.getItemStatus(date, itemKey) ?: DayItemStatus(date, itemKey, status)
        planRepo.setItemStatus(existing.copy(status = status))
    }
}
