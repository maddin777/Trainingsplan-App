package de.martin.trainingsplan.domain.ladder

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.model.Ladder
import de.martin.trainingsplan.domain.model.LadderMovement
import de.martin.trainingsplan.domain.model.LadderRung
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.LadderStatus
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.Settings
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

/** /PF8020/ LadderEngine: Pausenformel, Reihenfolgen, Reduktion inkl. „Sprosse > newTop", Abbruch. */
class LadderEngineTest {
    private val s = Settings.DEFAULTS
    private val t = Instant.parse("2026-11-16T10:00:00Z")

    private fun session(order: LadderOrder, l: Int = 2, pushRungs: Map<Int, Int> = emptyMap(), status: SessionStatus = SessionStatus.RUNNING): LadderSession {
        fun mv(m: Movement, top: Int) = LadderMovement(
            "m-$m", "s", m, "ex", "st", null, top, l,
            (1..l).map { i ->
                val done = if (m == Movement.PUSH) pushRungs[i] ?: 0 else 0
                Ladder("$m-$i", "m-$m", i, top, if (done >= top) LadderStatus.DONE else LadderStatus.OPEN,
                    (1..done).map { r -> LadderRung("r$i$r", "$m-$i", r, r, r, t) })
            },
        )
        return LadderSession("s", LocalDate.of(2026, 11, 16), t, null, "Europe/Berlin", order, status, null,
            listOf(mv(Movement.PUSH, 5), mv(Movement.PULL, 3)))
    }

    @Test
    fun `rest formula 6 9 12 15 35`() {
        assertThat((1..5).map { LadderRestPolicy.pause(it, 5, s) }).isEqualTo(listOf(6, 9, 12, 15, 35))
        assertThat(LadderRestPolicy.pause(3, 3, s)).isEqualTo(35)
        assertThat(LadderRestPolicy.pause(20, 30, 3, 3, 35)).isEqualTo(35)
    }

    @Test
    fun `one ladder 1 to 5 has 15 reps`() {
        assertThat((1..5).sum()).isEqualTo(15)
        val sess = session(LadderOrder.PUSH_THEN_PULL, pushRungs = mapOf(1 to 5))
        assertThat(sess.movements.first().ladders.first().repsDone).isEqualTo(15)
        assertThat(LadderEngine.totalRungs(session(LadderOrder.ALTERNATE))).isEqualTo(2 * 5 + 2 * 3)
    }

    @Test
    fun `alternate and push-then-pull orders`() {
        assertThat(LadderEngine.ordered(session(LadderOrder.ALTERNATE)).map { it.second.id }).isEqualTo(listOf("PUSH-1", "PULL-1", "PUSH-2", "PULL-2"))
        assertThat(LadderEngine.ordered(session(LadderOrder.PUSH_THEN_PULL)).map { it.second.id }).isEqualTo(listOf("PUSH-1", "PUSH-2", "PULL-1", "PULL-2"))
    }

    @Test
    fun `current position follows rungs and order`() {
        assertThat(LadderEngine.phase(session(LadderOrder.ALTERNATE))).isEqualTo(LadderEngine.Phase.READY)
        val p = LadderEngine.current(session(LadderOrder.ALTERNATE, pushRungs = mapOf(1 to 2)))!!
        assertThat(p.ladder.id).isEqualTo("PUSH-1")
        assertThat(p.rung).isEqualTo(3)
        val next = LadderEngine.current(session(LadderOrder.ALTERNATE, pushRungs = mapOf(1 to 5)))!!
        assertThat(next.ladder.id).isEqualTo("PULL-1")
        assertThat(next.rung).isEqualTo(1)
    }

    @Test
    fun `reduction during top rung ends ladder at four`() {
        val r = LadderEngine.reduce(currentTop = 5, currentRung = 5)
        assertThat(r.newTop).isEqualTo(4)
        assertThat(r.endsLadder).isTrue()
        assertThat(r.prefillReps).isEqualTo(4)
        val r2 = LadderEngine.reduce(currentTop = 5, currentRung = 3)
        assertThat(r2.endsLadder).isFalse()
        assertThat(LadderEngine.reduce(1, 1).newTop).isEqualTo(1)
    }

    @Test
    fun `rest after rung, top and last rung`() {
        assertThat(LadderEngine.restAfter(2, 5, false, true, s)).isEqualTo(9)
        assertThat(LadderEngine.restAfter(5, 5, true, true, s)).isEqualTo(35)
        assertThat(LadderEngine.restAfter(3, 4, true, true, s)).isEqualTo(35)
        assertThat(LadderEngine.restAfter(3, 3, true, false, s)).isNull()
    }

    @Test
    fun `aborted session has no position`() {
        assertThat(LadderEngine.current(session(LadderOrder.ALTERNATE, status = SessionStatus.ABORTED))).isNull()
        assertThat(LadderEngine.phase(session(LadderOrder.ALTERNATE, status = SessionStatus.ABORTED))).isEqualTo(LadderEngine.Phase.ABORTED)
    }
}
