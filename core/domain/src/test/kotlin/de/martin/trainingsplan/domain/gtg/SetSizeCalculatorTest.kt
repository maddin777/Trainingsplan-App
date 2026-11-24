package de.martin.trainingsplan.domain.gtg

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.TestData
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.settings.Rounding
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant

/** /PF8020/ SetSizeCalculator: alle Rundungsarten, Max 0/1, Mindestsatzgröße, Überschreibung. */
class SetSizeCalculatorTest {

    @ParameterizedTest(name = "max {0} @ {1}% {2} → {3}")
    @CsvSource(
        "15, 50, FLOOR, 7",
        "9, 50, FLOOR, 4",
        "1, 50, FLOOR, 1", // 0 → Mindestsatzgröße 1
        "0, 50, FLOOR, 1",
        "15, 50, HALF_UP, 8",
        "9, 50, HALF_UP, 5",
        "15, 50, CEIL, 8",
        "10, 50, CEIL, 5",
        "11, 30, FLOOR, 3",
        "11, 30, HALF_UP, 3",
        "11, 30, CEIL, 4",
        "20, 80, FLOOR, 16",
        "7, 55, HALF_UP, 4", // 3,85 → 4
    )
    fun `formula and rounding`(max: Int, pct: Int, rounding: Rounding, expected: Int) {
        assertThat(SetSizeCalculator.compute(max, pct, rounding, 1)).isEqualTo(expected)
    }

    @Test
    fun `minimum set size is respected`() {
        assertThat(SetSizeCalculator.compute(4, 50, Rounding.FLOOR, 3)).isEqualTo(3)
        assertThat(SetSizeCalculator.compute(1, 50, Rounding.FLOOR, 1)).isEqualTo(1)
    }

    @Test
    fun `without max test the minimum set size applies`() {
        assertThat(SetSizeCalculator.compute(null, 50, Rounding.FLOOR, 2)).isEqualTo(2)
        val r = SetSizeCalculator.resolve(TestData.push, emptyList(), Settings.DEFAULTS)
        assertThat(r.value).isEqualTo(1)
        assertThat(r.hasMaxTest).isFalse()
    }

    private fun test(reps: Int, stage: String, at: Long) = MaxTest(
        "mt-$at", "ex-push", stage, TestData.MONDAY, Instant.ofEpochSecond(at), "Europe/Berlin",
        reps, 50, "FLOOR", 0, MaxTestReason.MANUAL, InputMode.COUNTER, null,
    )

    @Test
    fun `latest test of current stage wins, otherwise latest overall`() {
        val tests = listOf(test(20, "st-push-floor", 100), test(9, "st-push-table", 200))
        // aktuelle Stufe Boden → Test der Stufe Boden (20 → 10), obwohl der Tisch-Test jünger ist
        assertThat(SetSizeCalculator.resolve(TestData.push, tests, Settings.DEFAULTS).value).isEqualTo(10)
        val onWall = TestData.push.copy(currentStageId = "st-push-wall")
        // keine Tests der Stufe Wand → jüngster überhaupt (9 → 4)
        assertThat(SetSizeCalculator.resolve(onWall, tests, Settings.DEFAULTS).value).isEqualTo(4)
    }

    @Test
    fun `manual override has priority and shows computed value`() {
        val ex = TestData.push.copy(setSizeOverride = 6)
        val r = SetSizeCalculator.resolve(ex, listOf(test(15, "st-push-floor", 1)), Settings.DEFAULTS)
        assertThat(r.value).isEqualTo(6)
        assertThat(r.computed).isEqualTo(7)
        assertThat(r.isManual).isTrue()
    }

    @Test
    fun `settings drive percent and rounding`() {
        val s = Settings.DEFAULTS.with(SettingsCatalog.setSizePercent, 60).with(SettingsCatalog.setSizeRounding, Rounding.HALF_UP)
        assertThat(SetSizeCalculator.compute(9, s)).isEqualTo(5) // 5,4 → 5
    }
}
