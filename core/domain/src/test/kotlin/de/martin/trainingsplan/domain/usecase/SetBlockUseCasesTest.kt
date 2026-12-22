package de.martin.trainingsplan.domain.usecase

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.plan.ProgramBlock
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/** Freier Satzblock: Speichern je Satz, erledigt mit dem letzten Satz, zurücknehmbar. */
class SetBlockUseCasesTest {
    private val date = TestData.MONDAY
    private val key = "SET:ex-squat#1"
    private val block = ProgramBlock.SetBlock(key, "ex-squat", sets = 2, reps = 10, restSec = 60, status = ItemStatus.OPEN)
    private val sessions = FakeSessionRepository()
    private val plans = FakePlanRepository(listOf(TestData.template()))
    private val useCases = SetBlockUseCases(sessions, plans, FakeClock(), DomainEventBus())

    private fun status() = plans.statuses.value.singleOrNull { it.itemKey == key }

    @Test
    fun `every set is stored and the last one completes the block`() = runTest {
        plans.setItemStatus(DayItemStatus(date, key, ItemStatus.OPEN, volumePct = 50))
        useCases.logSet(date, block)
        assertThat(sessions.setLogs.value.map { it.idx }).containsExactly(1)
        assertThat(status()!!.status).isEqualTo(ItemStatus.OPEN)
        assertThat(useCases.logSet(date, block)).isEqualTo(2)
        assertThat(useCases.logSet(date, block)).isNull()
        assertThat(sessions.setLogs.value.map { it.idx }).containsExactly(1, 2)
        assertThat(status()!!.status).isEqualTo(ItemStatus.DONE)
        assertThat(status()!!.volumePct).isEqualTo(50)
    }

    @Test
    fun `undo removes the last set and reopens the block`() = runTest {
        useCases.logSet(date, block)
        useCases.logSet(date, block)
        useCases.undoLast(date, key)
        assertThat(sessions.setLogs.value.map { it.idx }).containsExactly(1)
        assertThat(status()!!.status).isEqualTo(ItemStatus.OPEN)
        useCases.undoLast(date, key)
        assertThat(sessions.setLogs.value).isEmpty()
    }
}
