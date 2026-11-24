package de.martin.trainingsplan.domain.gtg

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.SetSource
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** /PF5320/ Mindestabstand (14:59 vs. 15:00), Rückgängig nur am selben Tag, Sommerzeit (/PF5920/). */
class MinGapPolicyTest {
    private val t0 = Instant.parse("2026-11-16T09:00:00Z")

    @Test
    fun `below min gap at 14 59, not at 15 00`() {
        assertThat(MinGapPolicy.isBelowMinGap(t0, t0.plusSeconds(14 * 60 + 59), 15)).isTrue()
        assertThat(MinGapPolicy.isBelowMinGap(t0, t0.plusSeconds(15 * 60), 15)).isFalse()
        assertThat(MinGapPolicy.isBelowMinGap(null, t0, 15)).isFalse()
    }

    @Test
    fun `remaining time until ready`() {
        assertThat(MinGapPolicy.remaining(t0, t0.plusSeconds(60), 15)).isEqualTo(Duration.ofMinutes(14))
        assertThat(MinGapPolicy.remaining(t0, t0.plusSeconds(3600), 15)).isEqualTo(Duration.ZERO)
        assertThat(MinGapPolicy.readyAt(null, 15)).isNull()
    }

    @Test
    fun `gap is measured in real minutes across DST change`() {
        val zone = ZoneId.of("Europe/Berlin")
        // 29.03.2026: 01:55 MEZ → 15 echte Minuten später ist es 03:10 MESZ
        val before = ZonedDateTime.of(2026, 3, 29, 1, 55, 0, 0, zone).toInstant()
        val after = ZonedDateTime.of(2026, 3, 29, 3, 10, 0, 0, zone).toInstant()
        assertThat(MinGapPolicy.isBelowMinGap(before, after, 15)).isFalse()
        assertThat(MinGapPolicy.isBelowMinGap(before, after.minusSeconds(1), 15)).isTrue()
    }

    private fun set(id: String, ex: String, at: Instant) = GtgSet(
        id, TestData.MONDAY, at, "Europe/Berlin", ex, "st", 7, 7, false, SetSource.APP,
    )

    @Test
    fun `last set per exercise and undo only for today`() {
        val sets = listOf(set("1", "ex-push", t0), set("2", "ex-pull", t0.plusSeconds(600)), set("3", "ex-push", t0.plusSeconds(300)))
        assertThat(MinGapPolicy.lastSetAt(sets, "ex-push", t0.plusSeconds(1000))).isEqualTo(t0.plusSeconds(300))
        assertThat(MinGapPolicy.canUndo(sets[0], TestData.MONDAY)).isTrue()
        assertThat(MinGapPolicy.canUndo(sets[0], TestData.MONDAY.plusDays(1))).isFalse()
    }
}
