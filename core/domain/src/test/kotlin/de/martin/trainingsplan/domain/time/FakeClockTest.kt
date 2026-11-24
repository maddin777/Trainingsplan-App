package de.martin.trainingsplan.domain.time

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

class FakeClockTest {
    @Test
    fun `advance and today`() {
        val clock = FakeClock()
        clock.setLocal(LocalDate.of(2026, 11, 16), LocalTime.of(23, 50))
        clock.advanceBy(Duration.ofMinutes(15))
        assertThat(clock.today()).isEqualTo(LocalDate.of(2026, 11, 17))
        assertThat(clock.elapsedRealtime()).isEqualTo(15 * 60_000L)
        clock.reboot()
        assertThat(clock.elapsedRealtime()).isEqualTo(0L)
        assertThat(clock.bootCount).isEqualTo(2)
    }
}
