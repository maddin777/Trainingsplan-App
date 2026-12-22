package de.martin.trainingsplan.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * /PF4180/–/PF4230/, /PF4310/, /PF4320/, /PF4360/, /PF4370/ Tabellen späterer Meilensteine.
 * Schema ist ab DB v1 vollständig angelegt; DAOs folgen mit den Meilensteinen.
 * TODO(M4): DAOs für Leiter, Dichteblock, Schock, BSS, timer_state.
 * M5/M6: DAOs in dao/M5M6Daos.kt (Aktivitäten, Warnungen, Selbsteinschätzung/Wochenauswertung).
 *
 */

// ---------------------------------------------------------------- Leitern /PF4180/
@Entity(tableName = "ladder_session", indices = [Index("date")])
data class LadderSessionEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "order_mode") val orderMode: String,
    val status: String,
    val rir: Int?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "ladder_movement",
    foreignKeys = [
        ForeignKey(entity = LadderSessionEntity::class, parentColumns = ["id"], childColumns = ["session_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["stage_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("session_id"), Index("exercise_id"), Index("stage_id")],
)
data class LadderMovementEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val movement: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "stage_id") val stageId: String,
    @ColumnInfo(name = "pull_variant") val pullVariant: String?,
    @ColumnInfo(name = "top_rung_planned") val topRungPlanned: Int,
    @ColumnInfo(name = "ladders_planned") val laddersPlanned: Int,
)

@Entity(
    tableName = "ladder",
    foreignKeys = [ForeignKey(entity = LadderMovementEntity::class, parentColumns = ["id"], childColumns = ["movement_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("movement_id")],
)
data class LadderEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "movement_id") val movementId: String,
    @ColumnInfo(name = "ladder_index") val ladderIndex: Int,
    @ColumnInfo(name = "top_rung_target") val topRungTarget: Int,
    val status: String,
)

@Entity(
    tableName = "ladder_rung",
    foreignKeys = [ForeignKey(entity = LadderEntity::class, parentColumns = ["id"], childColumns = ["ladder_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("ladder_id")],
)
data class LadderRungEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "ladder_id") val ladderId: String,
    val rung: Int,
    @ColumnInfo(name = "reps_target") val repsTarget: Int,
    @ColumnInfo(name = "reps_done") val repsDone: Int,
    @ColumnInfo(name = "completed_at") val completedAt: Long,
)

@Entity(
    tableName = "ladder_reduction",
    foreignKeys = [ForeignKey(entity = LadderMovementEntity::class, parentColumns = ["id"], childColumns = ["movement_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("movement_id")],
)
data class LadderReductionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "movement_id") val movementId: String,
    @ColumnInfo(name = "ladder_index") val ladderIndex: Int,
    @ColumnInfo(name = "at_rung") val atRung: Int,
    @ColumnInfo(name = "old_top") val oldTop: Int,
    @ColumnInfo(name = "new_top") val newTop: Int,
    @ColumnInfo(name = "applied_to_rest") val appliedToRest: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

// ---------------------------------------------------------------- Dichteblock /PF4190/
@Entity(
    tableName = "density_block",
    foreignKeys = [
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["stage_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("date"), Index("exercise_id"), Index("stage_id")],
)
data class DensityBlockEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "stage_id") val stageId: String,
    @ColumnInfo(name = "set_size") val setSize: Int,
    @ColumnInfo(name = "per_side") val perSide: Boolean,
    @ColumnInfo(name = "duration_planned_s") val durationPlannedS: Int,
    @ColumnInfo(name = "duration_actual_s") val durationActualS: Int?,
    @ColumnInfo(name = "started_at") val startedAt: Long?,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    val status: String,
    @ColumnInfo(name = "tempo_enabled") val tempoEnabled: Boolean,
    @ColumnInfo(name = "valid_sets") val validSets: Int,
    @ColumnInfo(name = "prev_block_id") val prevBlockId: String?,
    @ColumnInfo(name = "prev_valid_sets") val prevValidSets: Int?,
    val rir: Int?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "density_set",
    foreignKeys = [ForeignKey(entity = DensityBlockEntity::class, parentColumns = ["id"], childColumns = ["block_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("block_id")],
)
data class DensitySetEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "block_id") val blockId: String,
    val idx: Int,
    @ColumnInfo(name = "elapsed_ms") val elapsedMs: Long,
    val at: Long,
    val counts: Boolean,
    @ColumnInfo(name = "after_end") val afterEnd: Boolean,
)

// ---------------------------------------------------------------- Schock /PF4200/
@Entity(
    tableName = "shock_session",
    foreignKeys = [
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exercise_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["stage_id"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("date"), Index("exercise_id"), Index("stage_id")],
)
data class ShockSessionEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "stage_id") val stageId: String,
    val easing: String?,
    @ColumnInfo(name = "sets_planned") val setsPlanned: Int,
    @ColumnInfo(name = "reps_target") val repsTarget: Int,
    @ColumnInfo(name = "rest_s") val restS: Int,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    val status: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "shock_set",
    foreignKeys = [ForeignKey(entity = ShockSessionEntity::class, parentColumns = ["id"], childColumns = ["session_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("session_id")],
)
data class ShockSetEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val idx: Int,
    val reps: Int,
    @ColumnInfo(name = "ended_by") val endedBy: String,
    @ColumnInfo(name = "rest_actual_s") val restActualS: Int?,
    @ColumnInfo(name = "completed_at") val completedAt: Long,
)

// ---------------------------------------------------------------- BSS /PF4210/
@Entity(
    tableName = "bss_session",
    foreignKeys = [ForeignKey(entity = ExerciseStageEntity::class, parentColumns = ["id"], childColumns = ["stage_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("date"), Index("stage_id")],
)
data class BssSessionEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "stage_id") val stageId: String,
    @ColumnInfo(name = "sets_planned") val setsPlanned: Int,
    @ColumnInfo(name = "reps_target") val repsTarget: Int?,
    val rir: Int?,
    val status: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "bss_set",
    foreignKeys = [ForeignKey(entity = BssSessionEntity::class, parentColumns = ["id"], childColumns = ["session_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["session_id", "side", "idx"], unique = true)],
)
data class BssSetEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val side: String,
    val idx: Int,
    val reps: Int,
    @ColumnInfo(name = "completed_at") val completedAt: Long,
)

// ---------------------------------------------------------------- Freie Satzblöcke (DB v2)
@Entity(tableName = "set_log", indices = [Index(value = ["date", "item_key", "idx"], unique = true)])
data class SetLogEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "item_key") val itemKey: String,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    val idx: Int,
    val reps: Int,
    @ColumnInfo(name = "completed_at") val completedAt: Long,
)

// ---------------------------------------------------------------- Selbsteinschätzung /PF4220/
@Entity(tableName = "self_assessment", indices = [Index("date")])
data class SelfAssessmentEntity(
    @PrimaryKey val id: String,
    val date: String,
    @ColumnInfo(name = "recorded_at") val recordedAt: Long,
    val context: String,
    val elbows: Int?,
    val chest: Int?,
    val shoulders: Int?,
    val rir: Int?,
    @ColumnInfo(name = "ref_type") val refType: String?,
    @ColumnInfo(name = "ref_id") val refId: String?,
    val note: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "week_review")
data class WeekReviewEntity(
    @PrimaryKey @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "completed_at") val completedAt: Long?,
    val note: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

// ---------------------------------------------------------------- Warnungen /PF4230/
@Entity(tableName = "warning_event", indices = [Index(value = ["dedupe_key"], unique = true), Index("week_start")])
data class WarningEventEntity(
    @PrimaryKey val id: String,
    val type: String,
    val date: String,
    @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "dedupe_key") val dedupeKey: String,
    @ColumnInfo(name = "context_json") val contextJson: String,
    val status: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "resolved_at") val resolvedAt: Long?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

// ---------------------------------------------------------------- Fremdeinheiten /PF4310/, /PF4320/
@Entity(tableName = "activity_template", indices = [Index(value = ["builtin_key"], unique = true)])
data class ActivityTemplateEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "builtin_key") val builtinKey: String?,
    val name: String,
    @ColumnInfo(name = "icon_key") val iconKey: String,
    @ColumnInfo(name = "color_argb") val colorArgb: Int,
    @ColumnInfo(name = "load_legs") val loadLegs: String,
    @ColumnInfo(name = "load_push") val loadPush: String,
    @ColumnInfo(name = "load_pull_shoulders") val loadPullShoulders: String,
    @ColumnInfo(name = "load_core") val loadCore: String,
    @ColumnInfo(name = "load_endurance") val loadEndurance: String,
    @ColumnInfo(name = "typical_duration_min") val typicalDurationMin: Int,
    @ColumnInfo(name = "default_intensity") val defaultIntensity: String,
    @ColumnInfo(name = "buffer_before_min") val bufferBeforeMin: Int,
    @ColumnInfo(name = "buffer_after_min") val bufferAfterMin: Int,
    @ColumnInfo(name = "lowering_steps") val loweringSteps: Int,
    val active: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "activity_entry",
    foreignKeys = [ForeignKey(entity = ActivityTemplateEntity::class, parentColumns = ["id"], childColumns = ["template_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("template_id"), Index("date"), Index(value = ["status", "start_at"])],
)
data class ActivityEntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "template_id") val templateId: String,
    val date: String,
    @ColumnInfo(name = "start_at") val startAt: Long?,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "duration_min") val durationMin: Int?,
    val intensity: String,
    val effort: Int?,
    @ColumnInfo(name = "distance_m") val distanceM: Int?,
    val note: String?,
    val status: String,
    val source: String,
    @ColumnInfo(name = "followup_state") val followupState: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

// ---------------------------------------------------------------- Timer /PF4360/, Erinnerungsprotokoll /PF4370/
@Entity(tableName = "timer_state", indices = [Index(value = ["kind"], unique = true)])
data class TimerStateEntity(
    @PrimaryKey val id: String,
    val kind: String,
    @ColumnInfo(name = "ref_id") val refId: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "started_elapsed") val startedElapsed: Long,
    @ColumnInfo(name = "boot_count") val bootCount: Int,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "ends_at") val endsAt: Long?,
    @ColumnInfo(name = "paused_elapsed") val pausedElapsed: Long?,
    @ColumnInfo(name = "paused_total_ms") val pausedTotalMs: Long,
    val state: String,
)

@Entity(tableName = "reminder_log", indices = [Index("planned_at")])
data class ReminderLogEntity(
    @PrimaryKey val id: String,
    val kind: String,
    @ColumnInfo(name = "planned_at") val plannedAt: Long,
    @ColumnInfo(name = "fired_at") val firedAt: Long,
    @ColumnInfo(name = "exercise_ids") val exerciseIds: String?,
    val action: String?,
    @ColumnInfo(name = "action_at") val actionAt: Long?,
)
