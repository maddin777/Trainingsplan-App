package de.martin.trainingsplan.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * /PF4110/–/PF4170/, /PF4240/ Stammdaten, Plan und Protokolle für M1/M2.
 * Konventionen /PF4020/: Datum TEXT yyyy-MM-dd, Zeitpunkt INTEGER Epoch-ms UTC, Uhrzeit INTEGER Minuten,
 * Wochentagsmenge INTEGER Bitmaske (Bit 0 = Mo), Aufzählungen TEXT, Wahrheitswerte INTEGER 0/1.
 * /PF4040/ Kind-Tabellen CASCADE, Stammdaten mit Protokollbezug RESTRICT; FK-Spalten indiziert.
 */

/** /PF4110/ genau eine Zeile, id = 'profile'. */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: String = PROFILE_ID,
    @ColumnInfo(name = "display_name") val displayName: String?,
    @ColumnInfo(name = "program_start_date") val programStartDate: String,
    @ColumnInfo(name = "onboarding_completed_at") val onboardingCompletedAt: Long?,
    @ColumnInfo(name = "disclaimer_accepted_at") val disclaimerAcceptedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    companion object {
        const val PROFILE_ID = "profile"
    }
}

/** /PF4120/ */
@Entity(tableName = "week_template", indices = [Index(value = ["valid_from"], unique = true)])
data class WeekTemplateEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "valid_from") val validFrom: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4120/ */
@Entity(
    tableName = "week_template_day",
    primaryKeys = ["template_id", "day_of_week"],
    foreignKeys = [
        ForeignKey(entity = WeekTemplateEntity::class, parentColumns = ["id"], childColumns = ["template_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["shock_exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["density_exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["density_alt_exercise_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("template_id"), Index("shock_exercise_id"), Index("density_exercise_id"), Index("density_alt_exercise_id")],
)
data class WeekTemplateDayEntity(
    @ColumnInfo(name = "template_id") val templateId: String,
    @ColumnInfo(name = "day_of_week") val dayOfWeek: Int,
    @ColumnInfo(name = "day_type") val dayType: String,
    @ColumnInfo(name = "shock_exercise_id") val shockExerciseId: String?,
    @ColumnInfo(name = "density_mode") val densityMode: String,
    @ColumnInfo(name = "density_exercise_id") val densityExerciseId: String?,
    @ColumnInfo(name = "density_alt_exercise_id") val densityAltExerciseId: String?,
)

/** /PF4130/ */
@Entity(tableName = "fixed_appointment")
data class FixedAppointmentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val active: Boolean,
    @ColumnInfo(name = "days_mask") val daysMask: Int,
    @ColumnInfo(name = "start_min") val startMin: Int,
    @ColumnInfo(name = "end_min") val endMin: Int,
    @ColumnInfo(name = "buffer_before_min") val bufferBeforeMin: Int,
    @ColumnInfo(name = "buffer_after_min") val bufferAfterMin: Int,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4130/ */
@Entity(
    tableName = "appointment_exception",
    foreignKeys = [ForeignKey(entity = FixedAppointmentEntity::class, parentColumns = ["id"], childColumns = ["appointment_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["appointment_id", "date"], unique = true)],
)
data class AppointmentExceptionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "appointment_id") val appointmentId: String,
    val date: String,
    val kind: String,
    @ColumnInfo(name = "new_date") val newDate: String?,
    @ColumnInfo(name = "new_start_min") val newStartMin: Int?,
    @ColumnInfo(name = "new_end_min") val newEndMin: Int?,
    val reason: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4140/ `current_stage_id` verweist zurück auf exercise_stage → Fremdschlüssel aufgeschoben (deferred). */
@Entity(
    tableName = "exercise",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["current_stage_id"],
            onDelete = ForeignKey.SET_NULL, deferred = true,
        ),
    ],
    indices = [Index(value = ["builtin_key"], unique = true), Index("current_stage_id")],
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "builtin_key") val builtinKey: String?,
    val name: String,
    val movement: String,
    @ColumnInfo(name = "current_stage_id") val currentStageId: String?,
    val active: Boolean,
    @ColumnInfo(name = "gtg_capable") val gtgCapable: Boolean,
    @ColumnInfo(name = "gtg_enabled") val gtgEnabled: Boolean,
    @ColumnInfo(name = "density_capable") val densityCapable: Boolean,
    @ColumnInfo(name = "set_size_override") val setSizeOverride: Int?,
    @ColumnInfo(name = "set_size_override_at") val setSizeOverrideAt: Long?,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "is_builtin") val isBuiltin: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4140/ */
@Entity(
    tableName = "exercise_stage",
    foreignKeys = [ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["exercise_id", "order_index"], unique = true), Index(value = ["builtin_key"], unique = true)],
)
data class ExerciseStageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "order_index") val orderIndex: Int,
    val name: String,
    @ColumnInfo(name = "short_description") val shortDescription: String,
    @ColumnInfo(name = "technique_notes") val techniqueNotes: String,
    val unilateral: Boolean,
    @ColumnInfo(name = "builtin_key") val builtinKey: String?,
    val active: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4150/ */
@Entity(
    tableName = "max_test",
    foreignKeys = [
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["stage_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = MaxTestRequestEntity::class, parentColumns = ["id"], childColumns = ["request_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["exercise_id", "performed_at"]), Index("stage_id"), Index("request_id")],
)
data class MaxTestEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "stage_id") val stageId: String,
    val date: String,
    @ColumnInfo(name = "performed_at") val performedAt: Long,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "clean_reps") val cleanReps: Int,
    @ColumnInfo(name = "percent_used") val percentUsed: Int,
    @ColumnInfo(name = "rounding_used") val roundingUsed: String,
    @ColumnInfo(name = "computed_set_size") val computedSetSize: Int,
    val reason: String,
    @ColumnInfo(name = "input_mode") val inputMode: String,
    @ColumnInfo(name = "request_id") val requestId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4150/ offen = weder erfüllt noch verworfen. */
@Entity(
    tableName = "max_test_request",
    foreignKeys = [ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("exercise_id")],
)
data class MaxTestRequestEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    val reason: String,
    @ColumnInfo(name = "created_date") val createdDate: String,
    @ColumnInfo(name = "fulfilled_by_test_id") val fulfilledByTestId: String?,
    @ColumnInfo(name = "dismissed_at") val dismissedAt: Long?,
    @ColumnInfo(name = "last_reminded_at") val lastRemindedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4160/ Cache-Spalten werden von der Pipeline gepflegt. `effective_type` NULL = pausiert. */
@Entity(tableName = "training_day", indices = [Index("week_start")])
data class TrainingDayEntity(
    @PrimaryKey val date: String,
    @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "planned_type") val plannedType: String,
    @ColumnInfo(name = "effective_type") val effectiveType: String?,
    @ColumnInfo(name = "is_deload") val isDeload: Boolean,
    val paused: Boolean,
    @ColumnInfo(name = "volume_factor_pct") val volumeFactorPct: Int,
    val note: String?,
    val completion: Double?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4160/ Kein FK auf training_day (Status darf vor der Tageszeile existieren). */
@Entity(tableName = "day_item_status", primaryKeys = ["date", "item_key"])
data class DayItemStatusEntity(
    val date: String,
    @ColumnInfo(name = "item_key") val itemKey: String,
    val status: String,
    @ColumnInfo(name = "snoozed_until") val snoozedUntil: Long?,
    @ColumnInfo(name = "override_exercise_id") val overrideExerciseId: String?,
    @ColumnInfo(name = "volume_pct") val volumePct: Int?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4170/ Rückgängig = Zeile löschen (innerhalb des Tages). */
@Entity(
    tableName = "gtg_set",
    foreignKeys = [
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["stage_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index(value = ["date", "exercise_id"]), Index(value = ["exercise_id", "performed_at"]), Index("stage_id")],
)
data class GtgSetEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "performed_at") val performedAt: Long,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "stage_id") val stageId: String,
    @ColumnInfo(name = "planned_reps") val plannedReps: Int,
    @ColumnInfo(name = "actual_reps") val actualReps: Int,
    @ColumnInfo(name = "below_min_gap") val belowMinGap: Boolean,
    @ColumnInfo(name = "tc_slow") val tcSlow: Boolean?,
    @ColumnInfo(name = "tc_hip_sag") val tcHipSag: Boolean?,
    @ColumnInfo(name = "tc_breath_hold") val tcBreathHold: Boolean?,
    val rir: Int?,
    val source: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4240/ */
@Entity(
    tableName = "progression_change",
    foreignKeys = [
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["new_stage_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("exercise_id"), Index("new_stage_id")],
)
data class ProgressionChangeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "old_stage_id") val oldStageId: String?,
    @ColumnInfo(name = "new_stage_id") val newStageId: String,
    val date: String,
    @ColumnInfo(name = "changed_at") val changedAt: Long,
    val reason: String,
    val note: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4250/ Wert JSON-kodiert; fehlender Schlüssel = Default aus SettingsCatalog. */
@Entity(tableName = "app_setting")
data class AppSettingEntity(
    @PrimaryKey val key: String,
    val value: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4250/ Zeitfenster für Erinnerungen (/LE942/). */
@Entity(tableName = "reminder_window")
data class ReminderWindowEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "day_scope") val dayScope: String,
    @ColumnInfo(name = "start_min") val startMin: Int,
    @ColumnInfo(name = "end_min") val endMin: Int,
    val label: String?,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4250/ Ruhezeiten (/LE944/, /LE946/), dürfen über Mitternacht gehen. */
@Entity(tableName = "quiet_period")
data class QuietPeriodEntity(
    @PrimaryKey val id: String,
    val kind: String,
    @ColumnInfo(name = "days_mask") val daysMask: Int,
    @ColumnInfo(name = "start_min") val startMin: Int,
    @ColumnInfo(name = "end_min") val endMin: Int,
    val label: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4340/ UQ(date, cause, trigger_ref) für automatische Anpassungen. */
@Entity(
    tableName = "day_adjustment",
    indices = [Index("date"), Index(value = ["date", "cause", "trigger_ref"], unique = true)],
)
data class DayAdjustmentEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "original_type") val originalType: String,
    @ColumnInfo(name = "new_type") val newType: String,
    val cause: String,
    @ColumnInfo(name = "trigger_ref") val triggerRef: String?,
    @ColumnInfo(name = "swap_group_id") val swapGroupId: String?,
    val mode: String,
    val undone: Boolean,
    @ColumnInfo(name = "undone_at") val undoneAt: Long?,
    val superseded: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** /PF4350/ */
@Entity(tableName = "week_override")
data class WeekOverrideEntity(
    @PrimaryKey @ColumnInfo(name = "week_start") val weekStart: String,
    val deload: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** /PF4330/ */
@Entity(tableName = "pause")
data class PauseEntity(
    @PrimaryKey val id: String,
    val kind: String,
    @ColumnInfo(name = "start_date") val startDate: String,
    @ColumnInfo(name = "end_date") val endDate: String?,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "reason_category") val reasonCategory: String,
    val reason: String?,
    @ColumnInfo(name = "volume_factor_pct") val volumeFactorPct: Int?,
    @ColumnInfo(name = "counters_mode") val countersMode: String,
    val origin: String,
    @ColumnInfo(name = "reentry_decision") val reentryDecision: String?,
    @ColumnInfo(name = "reentry_of") val reentryOf: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
