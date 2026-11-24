package de.martin.trainingsplan.domain.progression

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import de.martin.trainingsplan.domain.TestData
import org.junit.jupiter.api.Test

/** /PF5560/ Stufenwechsel und Vorschläge (/LF408/, /LF410/). */
class ProgressionPolicyTest {
    private val push = TestData.pushStages
    private val pull = TestData.pullStages

    @Test
    fun `neighbors up and down`() {
        assertThat(ProgressionPolicy.neighbor(push, "st-push-floor", StageDirection.UP)?.id).isEqualTo("st-push-feet-elevated")
        assertThat(ProgressionPolicy.neighbor(push, "st-push-floor", StageDirection.DOWN)?.id).isEqualTo("st-push-table")
        assertThat(ProgressionPolicy.neighbor(push, "st-push-wall", StageDirection.DOWN)).isNull()
        assertThat(ProgressionPolicy.neighbor(push, "st-push-tempo", StageDirection.UP)).isNull()
        // inaktive Stufen werden übersprungen
        val withInactive = push.map { if (it.id == "st-push-feet-elevated") it.copy(active = false) else it }
        assertThat(ProgressionPolicy.neighbor(withInactive, "st-push-floor", StageDirection.UP)?.id).isEqualTo("st-push-pause")
    }

    @Test
    fun `max at or above up threshold suggests up`() {
        val s = ProgressionPolicy.suggest(pull, "st-pull-row", 15, 15, 5)
        assertThat(s).isEqualTo(StageSuggestion.Up(pull[1]))
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-row", 14, 15, 5)).isEqualTo(StageSuggestion.None)
    }

    @Test
    fun `no up suggestion on last stage, no down on first`() {
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-pullup", 30, 15, 5)).isEqualTo(StageSuggestion.None)
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-row", 2, 15, 5)).isEqualTo(StageSuggestion.None)
    }

    @Test
    fun `max below down threshold suggests down`() {
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-pullup", 4, 15, 5)).isEqualTo(StageSuggestion.Down(pull[0]))
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-pullup", 5, 15, 5)).isEqualTo(StageSuggestion.None)
    }

    @Test
    fun `push on floor with max below 5 suggests table or wall`() {
        val s = ProgressionPolicy.suggest(push, "st-push-floor", 4, 15, 5)
        assertThat(s).isInstanceOf(StageSuggestion.PushEasier::class)
        assertThat((s as StageSuggestion.PushEasier).options.map { it.id }).isEqualTo(listOf("st-push-table", "st-push-wall"))
    }

    @Test
    fun `thresholds switched off suppress suggestions`() {
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-row", 30, null, 5)).isEqualTo(StageSuggestion.None)
        assertThat(ProgressionPolicy.suggest(pull, "st-pull-pullup", 1, 15, null)).isEqualTo(StageSuggestion.None)
        assertThat(ProgressionPolicy.suggest(push, "st-push-floor", 2, 15, null)).isEqualTo(StageSuggestion.None)
    }
}
