package de.martin.trainingsplan.domain

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.activity.RecentActivityTypes
import de.martin.trainingsplan.domain.density.TempoCue
import de.martin.trainingsplan.domain.density.TempoCycle
import de.martin.trainingsplan.domain.hint.WaveDayFacts
import de.martin.trainingsplan.domain.hint.WaveHintPolicy
import de.martin.trainingsplan.domain.hint.WaveHintUseCase
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.PauseReason
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.FakeClock
import de.martin.trainingsplan.domain.usecase.CatalogError
import de.martin.trainingsplan.domain.usecase.TestEnv
import de.martin.trainingsplan.domain.widget.WidgetSnapshotBuilder
import de.martin.trainingsplan.domain.widget.WidgetStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** M8: Widget-Zustand, Tempo-Variante, eigene Übungen/Stufen, Wellen-Hinweis, zuletzt genutzte Aktivitätsarten. */
class M8Test {
    private val clock = FakeClock().apply { setLocal(TestData.MONDAY, LocalTime.of(9, 0)) }
    private val env = TestEnv(clock)
    private val names = mapOf("res:exercise_push" to "Liegestütze", "res:exercise_pull" to "Rudern/Klimmzüge", "res:st-push-floor" to "Boden")
    private val resolve: (String) -> String = { names[it] ?: it }

    // ------------------------------------------------------------ Widget (/PF2510/, /PF6490/)

    @Test
    fun `widget shows day type, done of target per exercise and next reminder`() = runTest {
        repeat(3) { env.logSet("ex-push"); clock.advanceBy(Duration.ofMinutes(20)) }
        val o = env.observeGtg(TestData.MONDAY).first()
        val next = clock.now().plusSeconds(600)
        val w = WidgetSnapshotBuilder.build(o, next, remindersEnabled = true)
        assertThat(w.status).isEqualTo(WidgetStatus.SETS)
        assertThat(w.dayType).isEqualTo(DayType.HEAVY)
        assertThat(w.rows.map { it.exerciseId }).containsExactly("ex-push", "ex-pull")
        val push = w.rows.first()
        assertThat(push.done).isEqualTo(3)
        assertThat(push.target).isEqualTo(o.exercises.first().target.target)
        assertThat(push.canAdd).isTrue()
        assertThat(w.nextReminderAt).isEqualTo(next)
        // Erinnerungen aus → keine Uhrzeit
        assertThat(WidgetSnapshotBuilder.build(o, next, remindersEnabled = false).nextReminderAt).isNull()
    }

    @Test
    fun `widget limits rows, marks skipped exercises and hides reminder when all reached`() = runTest {
        env.skipGtg("ex-pull", true)
        val o = env.observeGtg(TestData.MONDAY).first()
        val w = WidgetSnapshotBuilder.build(o, clock.now(), remindersEnabled = true, maxRows = 1)
        assertThat(w.rows).hasSize(1)
        assertThat(w.hiddenRows).isEqualTo(1)
        val all = WidgetSnapshotBuilder.build(o, clock.now(), remindersEnabled = true)
        assertThat(all.rows.first { it.exerciseId == "ex-pull" }.canAdd).isFalse()
        repeat(o.exercises.first().target.target) { env.logSet("ex-push") }
        val done = WidgetSnapshotBuilder.build(env.observeGtg(TestData.MONDAY).first(), clock.now(), remindersEnabled = true)
        assertThat(done.allReached).isTrue()
        assertThat(done.nextReminderAt).isNull()
    }

    @Test
    fun `widget shows rest day and pause as status only`() = runTest {
        val rest = WidgetSnapshotBuilder.build(env.observeGtg(TestData.MONDAY.plusDays(3)).first(), null, true)
        assertThat(rest.status).isEqualTo(WidgetStatus.NO_SETS)
        assertThat(rest.dayType).isEqualTo(DayType.REST)
        env.startPause.pause(TestData.MONDAY, null, PauseReason.OTHER, null)
        val paused = WidgetSnapshotBuilder.build(env.observeGtg(TestData.MONDAY).first(), clock.now(), true)
        assertThat(paused.status).isEqualTo(WidgetStatus.PAUSED)
        assertThat(paused.rows).isEmpty()
        assertThat(paused.dayType).isNull()
    }

    // ------------------------------------------------------------ Tempo-Variante (/PF5490/)

    private val p32 = TempoCycle.Params(3, 2)

    @Test
    fun `tempo cycle signals down, bottom, up every down plus pause plus one seconds`() {
        assertThat(p32.cycleMs).isEqualTo(6_000L)
        assertThat(TempoCycle.cuesBetween(-1, 0, p32)).containsExactly(TempoCue.DOWN)
        assertThat(TempoCycle.cuesBetween(0, 2_999, p32)).isEmpty()
        assertThat(TempoCycle.cuesBetween(2_999, 3_000, p32)).containsExactly(TempoCue.BOTTOM)
        assertThat(TempoCycle.cuesBetween(3_000, 5_000, p32)).containsExactly(TempoCue.UP)
        assertThat(TempoCycle.cuesBetween(5_000, 6_000, p32)).containsExactly(TempoCue.DOWN)
        // über mehrere Zyklen (z. B. verspäteter Tick) – alle Signale in Reihenfolge
        assertThat(TempoCycle.cuesBetween(-1, 12_000, p32)).containsExactly(
            TempoCue.DOWN, TempoCue.BOTTOM, TempoCue.UP, TempoCue.DOWN, TempoCue.BOTTOM, TempoCue.UP, TempoCue.DOWN,
        )
        assertThat(TempoCycle.phaseAt(4_000, p32)).isEqualTo(TempoCue.BOTTOM)
        assertThat(TempoCycle.phaseAt(5_500, p32)).isEqualTo(TempoCue.UP)
        assertThat(TempoCycle.phaseAt(6_100, p32)).isEqualTo(TempoCue.DOWN)
    }

    @Test
    fun `tempo with zero pause merges bottom into up, paused timer emits nothing`() {
        val p = TempoCycle.Params(2, 0)
        assertThat(p.cycleMs).isEqualTo(3_000L)
        assertThat(TempoCycle.cuesBetween(-1, 2_999, p)).containsExactly(TempoCue.DOWN, TempoCue.UP)
        // laufende Zeit steht (pausiert) → keine Signale
        assertThat(TempoCycle.cuesBetween(1_500, 1_500, p)).isEmpty()
        assertThat(TempoCycle.cuesBetween(1_500, 1_000, p)).isEmpty()
    }

    @Test
    fun `tempo params follow the settings`() {
        assertThat(TempoCycle.params(Settings.DEFAULTS)).isNull()
        val s = Settings.DEFAULTS.with(SettingsCatalog.densityTempoEnabled, true).with(SettingsCatalog.densityTempoPauseSec, 0)
        assertThat(TempoCycle.params(s)).isEqualTo(TempoCycle.Params(3, 0))
    }

    // ------------------------------------------------------------ Eigene Übungen/Stufen (/PF5580/)

    @Test
    fun `create exercise with first stage validates name and uniqueness per movement`() = runTest {
        assertThat(env.catalog.createExercise("", Movement.PUSH, "Stufe 1", true).error).isEqualTo(CatalogError.NAME_EMPTY)
        assertThat(env.catalog.createExercise("x".repeat(41), Movement.PUSH, "Stufe 1", true).error).isEqualTo(CatalogError.NAME_TOO_LONG)
        // eingebauter Name nur über den aufgelösten Text vergleichbar
        assertThat(env.catalog.createExercise("liegestütze", Movement.PUSH, "Stufe 1", true, resolve).error).isEqualTo(CatalogError.NAME_DUPLICATE)
        // gleicher Name in anderer Bewegung erlaubt
        val r = env.catalog.createExercise(" Dips ", Movement.PUSH, "Bank", gtgCapable = true, resolve = resolve)
        assertThat(r.ok).isTrue()
        val ex = env.exercises.getExercise(r.id!!)!!
        assertThat(ex.name).isEqualTo("Dips")
        assertThat(ex.isBuiltin).isFalse()
        assertThat(ex.currentStageId).isNotNull()
        assertThat(env.exercises.getStages(ex.id).single().name).isEqualTo("Bank")
        assertThat(env.catalog.createExercise("Dips", Movement.PULL, "Stufe 1", false).ok).isTrue()
        // neue GtG-Übung kann sofort abgehakt werden
        assertThat(env.logSet(ex.id)).isNotNull()
    }

    @Test
    fun `builtin entries can be renamed and deactivated but not deleted`() = runTest {
        assertThat(env.catalog.renameExercise("ex-push", "Push-ups", resolve).ok).isTrue()
        assertThat(env.exercises.getExercise("ex-push")!!.name).isEqualTo("Push-ups")
        assertThat(env.catalog.deleteExercise("ex-push").error).isEqualTo(CatalogError.BUILTIN_NOT_DELETABLE)
        assertThat(env.catalog.deleteStage("st-push-wall").error).isEqualTo(CatalogError.BUILTIN_NOT_DELETABLE)
        env.catalog.setExerciseActive("ex-push", false)
        // inaktive Übung erscheint nicht mehr bei den verteilten Sätzen
        assertThat(env.observeGtg(TestData.MONDAY).first().exercises.map { it.exercise.id }).containsExactly("ex-pull")
    }

    @Test
    fun `custom exercise is deleted without references, otherwise deactivated`() = runTest {
        val a = env.catalog.createExercise("Dips", Movement.PUSH, "Bank", true).id!!
        assertThat(env.catalog.deleteExercise(a).deactivatedInstead).isFalse()
        assertThat(env.exercises.getExercise(a)).isNull()
        assertThat(env.exercises.getStages(a)).isEmpty()
        val b = env.catalog.createExercise("Dips", Movement.PUSH, "Bank", true).id!!
        env.exercises.references[b] = 2
        val r = env.catalog.deleteExercise(b)
        assertThat(r.deactivatedInstead).isTrue()
        assertThat(env.exercises.getExercise(b)!!.active).isFalse()
    }

    @Test
    fun `stages are added at the end, reordered, renamed and current stage moves when deactivated`() = runTest {
        val ex = env.catalog.createExercise("Dips", Movement.PUSH, "Bank", true).id!!
        val s2 = env.catalog.addStage(ex, "Barren").id!!
        val s3 = env.catalog.addStage(ex, "Ringe").id!!
        assertThat(env.catalog.addStage(ex, "barren").error).isEqualTo(CatalogError.NAME_DUPLICATE)
        assertThat(env.exercises.getStages(ex).map { it.name }).containsExactly("Bank", "Barren", "Ringe")
        env.catalog.moveStage(s3, up = true)
        assertThat(env.exercises.getStages(ex).map { it.name }).containsExactly("Bank", "Ringe", "Barren")
        assertThat(env.exercises.getStages(ex).map { it.orderIndex }).containsExactly(0, 1, 2)
        env.catalog.renameStage(s2, "Parallelbarren")
        // aktuelle Stufe = Bank (erste); Deaktivieren → nächstschwerere aktive
        val first = env.exercises.getExercise(ex)!!.currentStageId!!
        assertThat(env.catalog.setStageActive(first, false).ok).isTrue()
        assertThat(env.exercises.getExercise(ex)!!.currentStageId).isEqualTo(s3)
        assertThat(env.exercises.changes.value.last().newStageId).isEqualTo(s3)
        // letzte aktive Stufe bleibt
        env.catalog.setStageActive(s2, false)
        assertThat(env.catalog.setStageActive(s3, false).error).isEqualTo(CatalogError.LAST_ACTIVE_STAGE)
    }

    @Test
    fun `deleting a referenced custom stage deactivates it, unreferenced is removed and indices closed`() = runTest {
        val ex = env.catalog.createExercise("Dips", Movement.PUSH, "Bank", true).id!!
        val s2 = env.catalog.addStage(ex, "Barren").id!!
        val s3 = env.catalog.addStage(ex, "Ringe").id!!
        env.exercises.references[s2] = 1
        assertThat(env.catalog.deleteStage(s2).deactivatedInstead).isTrue()
        assertThat(env.exercises.getStages(ex).first { it.id == s2 }.active).isFalse()
        env.catalog.deleteStage(s3)
        assertThat(env.exercises.getStages(ex).map { it.orderIndex }).containsExactly(0, 1)
    }

    @Test
    fun `exercises move within their movement`() = runTest {
        val ex = env.catalog.createExercise("Dips", Movement.PUSH, "Bank", true).id!!
        env.catalog.moveExercise(ex, up = true)
        val push = env.exercises.observeExercises().first().filter { it.movement == Movement.PUSH }.sortedBy { it.sortOrder }
        assertThat(push.map { it.id }).containsExactly(ex, "ex-push")
        // erste Position: nach oben ohne Wirkung
        assertThat(env.catalog.moveExercise(ex, up = true).ok).isTrue()
    }

    // ------------------------------------------------------------ Wellen-Hinweis (/PF5690/)

    private fun f(day: Long, type: DayType?, done: Int = 0, target: Int = 16, extra: Int = 0) =
        WaveDayFacts(TestData.MONDAY.plusDays(day), type, done, target, extra)

    @Test
    fun `wave hint needs three overloaded medium or light days in the 14 days before today`() {
        val today = TestData.MONDAY.plusDays(14)
        val facts = listOf(
            f(1, DayType.MEDIUM, done = 21), // 21 > 20 (125 % von 16)
            f(2, DayType.LIGHT, done = 20), // genau 125 % → nicht übererfüllt
            f(4, DayType.LIGHT, extra = 1), // Leiter an leichtem Tag
            f(5, DayType.HEAVY, done = 40, extra = 2), // schwerer Tag zählt nie
            f(3, DayType.REST, extra = 1), // Ruhetag zählt nie
            f(14, DayType.MEDIUM, done = 30), // heute zählt nicht
        )
        assertThat(WaveHintPolicy.overloadedDays(today, facts)).hasSize(2)
        assertThat(WaveHintPolicy.shouldShow(today, facts, null)).isFalse()
        val more = facts + f(6, DayType.MEDIUM, done = 17, target = 12)
        assertThat(WaveHintPolicy.shouldShow(today, more, null)).isTrue()
        // höchstens einmal je 14 Tage
        assertThat(WaveHintPolicy.shouldShow(today, more, today.minusDays(13))).isFalse()
        assertThat(WaveHintPolicy.shouldShow(today, more, today.minusDays(14))).isTrue()
        // Tag außerhalb des Fensters (heute-15)
        assertThat(WaveHintPolicy.overloadedDays(today.plusDays(1), more).contains(TestData.MONDAY.plusDays(0))).isFalse()
    }

    @Test
    fun `wave hint use case reads past days and is acknowledged for 14 days`() = runTest {
        val wave = WaveHintUseCase(env.observeContext, env.observeLogs, env.settings, clock)
        // Di (mittel), Mi (leicht), Fr (leicht) deutlich übererfüllt
        for (d in listOf(1L, 2L, 4L)) {
            clock.setLocal(TestData.MONDAY.plusDays(d), LocalTime.of(9, 0))
            repeat(30) { env.logSet("ex-push") }
        }
        clock.setLocal(TestData.MONDAY.plusDays(7), LocalTime.of(9, 0))
        val facts = wave.facts()
        assertThat(facts).hasSize(14)
        assertThat(facts.first { it.date == TestData.MONDAY.plusDays(1) }.type).isEqualTo(DayType.MEDIUM)
        assertThat(wave.shouldShow()).isTrue()
        wave.acknowledge()
        assertThat(wave.shouldShow()).isFalse()
        clock.setLocal(TestData.MONDAY.plusDays(20), LocalTime.of(9, 0))
        // 14 Tage nach der Bestätigung wieder möglich – dann liegen die übererfüllten Tage aber außerhalb des Fensters.
        clock.setLocal(TestData.MONDAY.plusDays(21), LocalTime.of(9, 0))
        assertThat(wave.shouldShow()).isFalse()
    }

    // ------------------------------------------------------------ Dynamische Verknüpfungen (/PF6470/)

    private fun entry(id: String, template: String, created: Instant) = ActivityEntry(
        id, template, TestData.MONDAY, null, "Europe/Berlin", 45, Intensity.MEDIUM, status = ActivityStatus.DONE, createdAt = created,
    )

    @Test
    fun `recent activity types are the two most recently used active templates`() {
        val t0 = Instant.parse("2026-11-10T10:00:00Z")
        val entries = listOf(
            entry("1", "act-swimming", t0),
            entry("2", "act-cycling", t0.plusSeconds(60)),
            entry("3", "act-swimming", t0.plusSeconds(120)),
            entry("4", "act-hiking", t0.plusSeconds(30)),
        )
        assertThat(RecentActivityTypes.pick(entries, TestData.activityTemplates).map { it.id }).containsExactly("act-swimming", "act-cycling")
        val inactive = TestData.activityTemplates.map { if (it.id == "act-swimming") it.copy(active = false) else it }
        assertThat(RecentActivityTypes.pick(entries, inactive).map { it.id }).containsExactly("act-cycling", "act-hiking")
        assertThat(RecentActivityTypes.pick(emptyList(), TestData.activityTemplates)).isEmpty()
    }
}
