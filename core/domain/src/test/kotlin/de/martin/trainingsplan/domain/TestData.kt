package de.martin.trainingsplan.domain

import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.DayScope
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.LoadProfile
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.QuietKind
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.model.WeekTemplate
import java.time.DayOfWeek
import java.time.LocalDate

/** Testdaten analog zum Seed (/PF5570/, /PF5020/). */
object TestData {
    // 2026-11-16 ist ein Montag.
    val MONDAY: LocalDate = LocalDate.of(2026, 11, 16)

    fun standardDays(): List<TemplateDay> = listOf(
        TemplateDay(DayOfWeek.MONDAY, DayType.HEAVY, shockExerciseId = "ex-jump-squat"),
        TemplateDay(DayOfWeek.TUESDAY, DayType.MEDIUM, densityMode = DensityMode.FIXED, densityExerciseId = "ex-bss"),
        TemplateDay(DayOfWeek.WEDNESDAY, DayType.LIGHT),
        TemplateDay(DayOfWeek.THURSDAY, DayType.REST),
        TemplateDay(DayOfWeek.FRIDAY, DayType.LIGHT),
        TemplateDay(DayOfWeek.SATURDAY, DayType.HEAVY, shockExerciseId = "ex-explosive-pushup"),
        TemplateDay(
            DayOfWeek.SUNDAY, DayType.MEDIUM, densityMode = DensityMode.ALTERNATE,
            densityExerciseId = "ex-push", densityAltExerciseId = "ex-pull",
        ),
    )

    fun template(validFrom: LocalDate = MONDAY, id: String = "wt-$validFrom", days: List<TemplateDay> = standardDays()) =
        WeekTemplate(id, validFrom, days.associateBy { it.dayOfWeek })

    fun exercise(
        id: String,
        builtinKey: String,
        movement: Movement,
        currentStageId: String?,
        gtgCapable: Boolean = true,
        gtgEnabled: Boolean = true,
        densityCapable: Boolean = true,
        override: Int? = null,
        sortOrder: Int = 10,
    ) = Exercise(id, builtinKey, "res:exercise_$builtinKey", movement, currentStageId, true, gtgCapable, gtgEnabled, densityCapable, override, sortOrder, true)

    val push = exercise("ex-push", "push", Movement.PUSH, "st-push-floor", sortOrder = 10)
    val pull = exercise("ex-pull", "pull", Movement.PULL, "st-pull-row", sortOrder = 20)
    val squat = exercise("ex-squat", "squat", Movement.LEGS, "st-squat-squat", gtgEnabled = false, densityCapable = false, sortOrder = 30)
    val exercises = listOf(push, pull, squat)

    private fun stage(id: String, exId: String, idx: Int, key: String) =
        ExerciseStage(id, exId, idx, "res:$id", "", "", false, key, true)

    val pushStages = listOf(
        stage("st-push-wall", "ex-push", 0, "push.wall"),
        stage("st-push-table", "ex-push", 1, "push.table"),
        stage("st-push-floor", "ex-push", 2, "push.floor"),
        stage("st-push-feet-elevated", "ex-push", 3, "push.feet_elevated"),
        stage("st-push-pause", "ex-push", 4, "push.pause"),
        stage("st-push-close", "ex-push", 5, "push.close"),
        stage("st-push-staggered", "ex-push", 6, "push.staggered"),
        stage("st-push-tempo", "ex-push", 7, "push.tempo"),
    )
    val pullStages = listOf(
        stage("st-pull-row", "ex-pull", 0, "pull.row"),
        stage("st-pull-pullup", "ex-pull", 1, "pull.pullup"),
    )
    val squatStages = listOf(
        stage("st-squat-squat", "ex-squat", 0, "squat.squat"),
        stage("st-squat-bss", "ex-squat", 1, "squat.bss"),
    )
    val stages = pushStages + pullStages + squatStages

    /** Seed /PF7942/: 07:00–08:00, 11:30–12:30, 15:00–16:30, 18:00–19:00. */
    val windows = listOf(420 to 480, 690 to 750, 900 to 990, 1080 to 1140).mapIndexed { i, (s, e) ->
        ReminderWindow("rw-${i + 1}", DayScope.ALL, s, e, sortOrder = i)
    }

    /** Seed /PF7944/: Nachtruhe 22:00–07:00 täglich. */
    val night = QuietPeriod("qp-night", QuietKind.NIGHT, 0x7F, 22 * 60, 7 * 60)

    private fun activity(id: String, key: String, profile: LoadProfile, lowering: Int, sort: Int) =
        ActivityTemplate(id, key, "res:activity_$key", key, 0, profile, 45, Intensity.MEDIUM, 60, 0, lowering, true, sort)

    private val L = LoadLevel.LIGHT
    private val M = LoadLevel.MEDIUM
    private val N = LoadLevel.NONE

    /** Seed /PF5710/. */
    val swimming = activity("act-swimming", "swimming", LoadProfile(L, L, M, L, M), 1, 10)
    val cycling = activity("act-cycling", "cycling", LoadProfile(M, N, N, N, M), 1, 20)
    val hiking = activity("act-hiking", "hiking", LoadProfile(L, N, N, N, L), 0, 40)
    val activityTemplates = listOf(swimming, cycling, hiking)

    /** Seed /PF4130/: Boxen Mi + Fr 19:00–20:30, Puffer 120/0. */
    val boxing = FixedAppointment("appt-boxing", "res:appointment_boxing", true, (1 shl 2) or (1 shl 4), 19 * 60, 20 * 60 + 30, 120, 0)
}
