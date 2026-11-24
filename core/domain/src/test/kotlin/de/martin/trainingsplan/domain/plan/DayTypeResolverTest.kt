package de.martin.trainingsplan.domain.plan

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DayTypeSource
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import org.junit.jupiter.api.Test
import java.time.Instant

/** /PF5110/ Vorrangregel des effektiven Tagestyps. */
class DayTypeResolverTest {
    private val d = TestData.MONDAY

    private fun adj(
        newType: DayType,
        cause: AdjustmentCause,
        at: Long = 1,
        undone: Boolean = false,
        superseded: Boolean = false,
        mode: AdjustmentMode = AdjustmentMode.APPLIED,
        id: String = "a$at-$cause",
    ) = DayAdjustment(id, d, DayType.HEAVY, newType, cause, null, null, mode, undone, superseded, Instant.ofEpochSecond(at))

    @Test
    fun `plan applies without adjustments`() {
        val e = DayTypeResolver.resolve(d, DayType.HEAVY, emptyList(), emptyList())
        assertThat(e.type).isEqualTo(DayType.HEAVY)
        assertThat(e.source).isEqualTo(DayTypeSource.PLAN)
        assertThat(e.isAdjusted).isFalse()
    }

    @Test
    fun `active pause wins over everything`() {
        val pause = Pause("p", PauseKind.PAUSE, d, null, null, "PAUSE")
        val e = DayTypeResolver.resolve(d, DayType.HEAVY, listOf(adj(DayType.LIGHT, AdjustmentCause.MANUAL)), listOf(pause))
        assertThat(e.paused).isTrue()
        assertThat(e.type).isNull()
    }

    @Test
    fun `reduced mode is not a pause`() {
        val reduced = Pause("r", PauseKind.REDUCED, d, null, 75, "PAUSE")
        assertThat(DayTypeResolver.resolve(d, DayType.HEAVY, emptyList(), listOf(reduced)).type).isEqualTo(DayType.HEAVY)
    }

    @Test
    fun `latest manual or swap adjustment wins over automatic ones`() {
        val list = listOf(
            adj(DayType.LIGHT, AdjustmentCause.AUTO_ACTIVITY, at = 5),
            adj(DayType.REST, AdjustmentCause.MANUAL, at = 2),
            adj(DayType.MEDIUM, AdjustmentCause.SWAP, at = 3),
        )
        val e = DayTypeResolver.resolve(d, DayType.HEAVY, list, emptyList())
        assertThat(e.type).isEqualTo(DayType.MEDIUM)
        assertThat(e.source).isEqualTo(DayTypeSource.SWAP)
    }

    @Test
    fun `lowering takes the minimum and beats raising`() {
        val list = listOf(
            adj(DayType.MEDIUM, AdjustmentCause.AUTO_ACTIVITY, at = 1),
            adj(DayType.LIGHT, AdjustmentCause.AUTO_ACTIVITY, at = 2),
            adj(DayType.HEAVY, AdjustmentCause.AUTO_APPOINTMENT_CANCEL, at = 3),
        )
        val e = DayTypeResolver.resolve(d, DayType.HEAVY, list, emptyList())
        assertThat(e.type).isEqualTo(DayType.LIGHT)
        assertThat(e.source).isEqualTo(DayTypeSource.AUTO_ACTIVITY)
    }

    @Test
    fun `raising takes the maximum when there is no lowering`() {
        val list = listOf(
            adj(DayType.MEDIUM, AdjustmentCause.AUTO_APPOINTMENT_CANCEL, at = 1),
            adj(DayType.HEAVY, AdjustmentCause.AUTO_APPOINTMENT_CANCEL, at = 2),
        )
        assertThat(DayTypeResolver.resolve(d, DayType.LIGHT, list, emptyList()).type).isEqualTo(DayType.HEAVY)
    }

    @Test
    fun `undone, superseded and suggested rows are ignored`() {
        val list = listOf(
            adj(DayType.REST, AdjustmentCause.MANUAL, at = 1, undone = true),
            adj(DayType.LIGHT, AdjustmentCause.AUTO_ACTIVITY, at = 2, superseded = true),
            adj(DayType.MEDIUM, AdjustmentCause.AUTO_ACTIVITY, at = 3, mode = AdjustmentMode.SUGGESTED),
        )
        val e = DayTypeResolver.resolve(d, DayType.HEAVY, list, emptyList())
        assertThat(e.type).isEqualTo(DayType.HEAVY)
        assertThat(e.source).isEqualTo(DayTypeSource.PLAN)
    }

    @Test
    fun `adjustments of other dates are ignored`() {
        val other = adj(DayType.REST, AdjustmentCause.MANUAL).copy(date = d.plusDays(1))
        assertThat(DayTypeResolver.resolve(d, DayType.HEAVY, listOf(other), emptyList()).type).isEqualTo(DayType.HEAVY)
    }

    @Test
    fun `day type ordering matches the specification`() {
        assertThat(DayType.REST < DayType.LIGHT && DayType.LIGHT < DayType.MEDIUM && DayType.MEDIUM < DayType.HEAVY).isTrue()
        assertThat(DayType.HEAVY.lowered(2, DayType.LIGHT)).isEqualTo(DayType.LIGHT)
        assertThat(DayType.MEDIUM.lowered(2, DayType.LIGHT)).isEqualTo(DayType.LIGHT)
        assertThat(DayType.LIGHT.raised(1, DayType.MEDIUM)).isEqualTo(DayType.MEDIUM)
        assertThat(DayType.MEDIUM.raised(2, DayType.MEDIUM)).isEqualTo(DayType.MEDIUM)
    }
}
