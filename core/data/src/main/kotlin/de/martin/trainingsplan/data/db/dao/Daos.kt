package de.martin.trainingsplan.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import de.martin.trainingsplan.data.db.entity.AppSettingEntity
import de.martin.trainingsplan.data.db.entity.AppointmentExceptionEntity
import de.martin.trainingsplan.data.db.entity.QuietPeriodEntity
import de.martin.trainingsplan.data.db.entity.ReminderLogEntity
import de.martin.trainingsplan.data.db.entity.ReminderWindowEntity
import de.martin.trainingsplan.data.db.entity.DayAdjustmentEntity
import de.martin.trainingsplan.data.db.entity.DayItemStatusEntity
import de.martin.trainingsplan.data.db.entity.ExerciseEntity
import de.martin.trainingsplan.data.db.entity.ExerciseStageEntity
import de.martin.trainingsplan.data.db.entity.FixedAppointmentEntity
import de.martin.trainingsplan.data.db.entity.GtgSetEntity
import de.martin.trainingsplan.data.db.entity.MaxTestEntity
import de.martin.trainingsplan.data.db.entity.MaxTestRequestEntity
import de.martin.trainingsplan.data.db.entity.PauseEntity
import de.martin.trainingsplan.data.db.entity.ProgressionChangeEntity
import de.martin.trainingsplan.data.db.entity.TrainingDayEntity
import de.martin.trainingsplan.data.db.entity.UserProfileEntity
import de.martin.trainingsplan.data.db.entity.WeekOverrideEntity
import de.martin.trainingsplan.data.db.entity.WeekTemplateDayEntity
import de.martin.trainingsplan.data.db.entity.WeekTemplateEntity
import kotlinx.coroutines.flow.Flow

/** /PF4250/ */
@Dao
interface SettingDao {
    @Query("SELECT * FROM app_setting")
    fun observeAll(): Flow<List<AppSettingEntity>>

    @Query("SELECT * FROM app_setting")
    suspend fun getAll(): List<AppSettingEntity>

    @Upsert
    suspend fun upsert(setting: AppSettingEntity)

    @Upsert
    suspend fun upsertAll(settings: List<AppSettingEntity>)

    @Query("DELETE FROM app_setting WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM app_setting WHERE `key` IN (:keys)")
    suspend fun deleteAll(keys: List<String>)
}

/** /PF4110/ */
@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 'profile'")
    fun observe(): Flow<UserProfileEntity?>

    @Query("UPDATE user_profile SET program_start_date = :date, updated_at = :now WHERE id = 'profile'")
    suspend fun setProgramStart(date: String, now: Long)

    @Query("UPDATE user_profile SET onboarding_completed_at = :at, disclaimer_accepted_at = COALESCE(:disclaimer, disclaimer_accepted_at), updated_at = :at WHERE id = 'profile'")
    suspend fun completeOnboarding(at: Long, disclaimer: Long?)
}

/** /PF4120/ /PF4160/ /PF4340/ /PF4350/ /PF4330/ */
@Dao
interface PlanDao {
    @Query("SELECT * FROM week_template ORDER BY valid_from")
    fun observeTemplates(): Flow<List<WeekTemplateEntity>>

    @Query("SELECT * FROM week_template_day")
    fun observeTemplateDays(): Flow<List<WeekTemplateDayEntity>>

    @Query("SELECT * FROM week_template WHERE valid_from = :validFrom")
    suspend fun templateByValidFrom(validFrom: String): WeekTemplateEntity?

    @Insert
    suspend fun insertTemplate(t: WeekTemplateEntity)

    @Query("UPDATE week_template SET updated_at = :now WHERE id = :id")
    suspend fun touchTemplate(id: String, now: Long)

    @Query("DELETE FROM week_template_day WHERE template_id = :templateId")
    suspend fun deleteTemplateDays(templateId: String)

    @Insert
    suspend fun insertTemplateDays(days: List<WeekTemplateDayEntity>)

    @Query("SELECT * FROM training_day WHERE date BETWEEN :from AND :to ORDER BY date")
    fun observeTrainingDays(from: String, to: String): Flow<List<TrainingDayEntity>>

    @Query("SELECT * FROM training_day WHERE date = :date")
    suspend fun getTrainingDay(date: String): TrainingDayEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrainingDayIfAbsent(day: TrainingDayEntity)

    @Query(
        "UPDATE training_day SET effective_type = :effectiveType, is_deload = :isDeload, paused = :paused, " +
            "volume_factor_pct = :factor, updated_at = :now WHERE date = :date",
    )
    suspend fun updateCache(date: String, effectiveType: String?, isDeload: Boolean, paused: Boolean, factor: Int, now: Long)

    @Query("UPDATE training_day SET planned_type = :type, updated_at = :now WHERE date = :date")
    suspend fun updatePlannedType(date: String, type: String, now: Long)

    @Query("UPDATE training_day SET note = :note, updated_at = :now WHERE date = :date")
    suspend fun updateNote(date: String, note: String?, now: Long)

    @Query("SELECT * FROM day_adjustment WHERE date BETWEEN :from AND :to")
    fun observeAdjustments(from: String, to: String): Flow<List<DayAdjustmentEntity>>

    @Insert
    suspend fun insertAdjustment(a: DayAdjustmentEntity)

    @Query("UPDATE day_adjustment SET undone = 1, undone_at = :at, updated_at = :at WHERE id IN (:ids)")
    suspend fun markUndone(ids: List<String>, at: Long)

    @Query("SELECT * FROM day_item_status WHERE date BETWEEN :from AND :to")
    fun observeItemStatuses(from: String, to: String): Flow<List<DayItemStatusEntity>>

    @Upsert
    suspend fun upsertItemStatus(s: DayItemStatusEntity)

    @Query("SELECT * FROM day_item_status WHERE date = :date AND item_key = :key")
    suspend fun getItemStatus(date: String, key: String): DayItemStatusEntity?

    @Query("SELECT MAX(date) FROM training_day")
    suspend fun latestTrainingDayDate(): String?

    @Query("SELECT * FROM week_override")
    fun observeWeekOverrides(): Flow<List<WeekOverrideEntity>>

    /** M7 /PF5620/ Deload vorziehen/verschieben. */
    @Upsert
    suspend fun upsertWeekOverride(o: WeekOverrideEntity)

    @Query("DELETE FROM week_override WHERE week_start = :weekStart")
    suspend fun deleteWeekOverride(weekStart: String)

    @Query("SELECT * FROM pause")
    fun observePauses(): Flow<List<PauseEntity>>

    // ---- M5/M6
    @Query("SELECT * FROM day_adjustment WHERE date >= :from AND cause IN ('AUTO_ACTIVITY', 'AUTO_APPOINTMENT_CANCEL')")
    suspend fun autoAdjustmentsFrom(from: String): List<DayAdjustmentEntity>

    @Query(
        "UPDATE day_adjustment SET original_type = :originalType, new_type = :newType, mode = :mode, superseded = :superseded, " +
            "updated_at = :now WHERE id = :id",
    )
    suspend fun updateAdjustment(id: String, originalType: String, newType: String, mode: String, superseded: Boolean, now: Long)

    @Query("UPDATE day_adjustment SET superseded = 1, updated_at = :now WHERE id = :id")
    suspend fun supersede(id: String, now: Long)

    @Query("UPDATE training_day SET completion = :completion, updated_at = :now WHERE date = :date")
    suspend fun updateCompletion(date: String, completion: Double?, now: Long)

    @Upsert
    suspend fun upsertPause(p: PauseEntity)

    @Query("DELETE FROM pause WHERE id = :id")
    suspend fun deletePause(id: String)
}

/** /PF4140/ /PF4240/ */
@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercise ORDER BY sort_order")
    fun observeExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercise_stage ORDER BY exercise_id, order_index")
    fun observeStages(): Flow<List<ExerciseStageEntity>>

    @Query("SELECT * FROM exercise WHERE id = :id")
    suspend fun getExercise(id: String): ExerciseEntity?

    @Query("SELECT * FROM exercise_stage WHERE exercise_id = :exerciseId ORDER BY order_index")
    suspend fun getStages(exerciseId: String): List<ExerciseStageEntity>

    @Query("UPDATE exercise SET current_stage_id = :stageId, updated_at = :now WHERE id = :exerciseId")
    suspend fun setCurrentStage(exerciseId: String, stageId: String, now: Long)

    @Insert
    suspend fun insertProgressionChange(c: ProgressionChangeEntity)

    @Transaction
    suspend fun changeStage(c: ProgressionChangeEntity) {
        setCurrentStage(c.exerciseId, c.newStageId, c.changedAt)
        insertProgressionChange(c)
    }

    @Query("UPDATE exercise SET gtg_enabled = :enabled, updated_at = :now WHERE id = :id")
    suspend fun setGtgEnabled(id: String, enabled: Boolean, now: Long)

    @Query("UPDATE exercise SET set_size_override = :value, set_size_override_at = :at, updated_at = :at WHERE id = :id")
    suspend fun setSetSizeOverride(id: String, value: Int?, at: Long)

    @Query("SELECT * FROM progression_change WHERE exercise_id = :exerciseId ORDER BY changed_at DESC")
    fun observeProgressionChanges(exerciseId: String): Flow<List<ProgressionChangeEntity>>

    // ---------------- M8 /PF5580/ eigene Übungen/Stufen ----------------

    @Insert
    suspend fun insertExerciseRow(e: ExerciseEntity)

    @Insert
    suspend fun insertStageRow(s: ExerciseStageEntity)

    @Update
    suspend fun updateExerciseRow(e: ExerciseEntity)

    @Update
    suspend fun updateStageRow(s: ExerciseStageEntity)

    @Query("SELECT * FROM exercise_stage WHERE id = :id")
    suspend fun getStage(id: String): ExerciseStageEntity?

    @Query("UPDATE exercise_stage SET order_index = :idx, updated_at = :now WHERE id = :id")
    suspend fun setStageOrder(id: String, idx: Int, now: Long)

    @Query("DELETE FROM exercise_stage WHERE id = :id")
    suspend fun deleteStageRow(id: String)

    @Query("DELETE FROM exercise_stage WHERE exercise_id = :exerciseId")
    suspend fun deleteStagesOf(exerciseId: String)

    @Query("DELETE FROM exercise WHERE id = :id")
    suspend fun deleteExerciseRow(id: String)

    @Query("UPDATE exercise SET current_stage_id = NULL WHERE id = :id")
    suspend fun clearCurrentStage(id: String)

    /** Übung und erste Stufe in einer Transaktion (zyklischer, aufgeschobener Fremdschlüssel current_stage_id). */
    @Transaction
    suspend fun insertExerciseWithStage(e: ExerciseEntity, s: ExerciseStageEntity) {
        insertExerciseRow(e)
        insertStageRow(s)
    }

    /** Neue Reihenfolge; zuerst negative Zwischenwerte wegen des eindeutigen Index (exercise_id, order_index). */
    @Transaction
    suspend fun reorderStages(orderedIds: List<String>, now: Long) {
        orderedIds.forEachIndexed { i, id -> setStageOrder(id, -1 - i, now) }
        orderedIds.forEachIndexed { i, id -> setStageOrder(id, i, now) }
    }

    @Transaction
    suspend fun deleteExerciseWithStages(id: String) {
        clearCurrentStage(id)
        deleteStagesOf(id)
        deleteExerciseRow(id)
    }
}

/** /PF4150/ */
@Dao
interface MaxTestDao {
    @Query("SELECT * FROM max_test ORDER BY performed_at")
    fun observeAll(): Flow<List<MaxTestEntity>>

    @Query("SELECT * FROM max_test_request WHERE fulfilled_by_test_id IS NULL AND dismissed_at IS NULL")
    fun observeOpenRequests(): Flow<List<MaxTestRequestEntity>>

    @Query("SELECT * FROM max_test_request WHERE exercise_id = :exerciseId AND fulfilled_by_test_id IS NULL AND dismissed_at IS NULL")
    suspend fun openRequests(exerciseId: String): List<MaxTestRequestEntity>

    @Insert
    suspend fun insertTest(t: MaxTestEntity)

    @Insert
    suspend fun insertRequest(r: MaxTestRequestEntity)

    @Query(
        "UPDATE max_test_request SET fulfilled_by_test_id = :testId, updated_at = :now " +
            "WHERE exercise_id = :exerciseId AND fulfilled_by_test_id IS NULL AND dismissed_at IS NULL",
    )
    suspend fun fulfillOpen(exerciseId: String, testId: String, now: Long)

    @Transaction
    suspend fun recordTest(t: MaxTestEntity) {
        insertTest(t)
        fulfillOpen(t.exerciseId, t.id, t.performedAt)
    }

    @Query("UPDATE max_test_request SET dismissed_at = :at, updated_at = :at WHERE id = :id")
    suspend fun dismiss(id: String, at: Long)
}

/** /PF4170/ */
@Dao
interface GtgDao {
    @Query("SELECT * FROM gtg_set WHERE date BETWEEN :from AND :to ORDER BY performed_at")
    fun observe(from: String, to: String): Flow<List<GtgSetEntity>>

    @Query("SELECT * FROM gtg_set WHERE exercise_id = :exerciseId ORDER BY performed_at DESC LIMIT 1")
    suspend fun lastSet(exerciseId: String): GtgSetEntity?

    @Query("SELECT * FROM gtg_set WHERE id = :id")
    suspend fun get(id: String): GtgSetEntity?

    @Insert
    suspend fun insert(s: GtgSetEntity)

    @Query("DELETE FROM gtg_set WHERE id = :id")
    suspend fun delete(id: String)
}

/** /PF4130/ Feste Termine und Ausnahmen. */
@Dao
interface AppointmentDao {
    @Query("SELECT * FROM fixed_appointment ORDER BY sort_order")
    fun observeAll(): Flow<List<FixedAppointmentEntity>>

    @Query("SELECT * FROM fixed_appointment WHERE id = :id")
    suspend fun get(id: String): FixedAppointmentEntity?

    @Upsert
    suspend fun upsert(a: FixedAppointmentEntity)

    @Query("DELETE FROM fixed_appointment WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM appointment_exception WHERE date BETWEEN :from AND :to OR new_date BETWEEN :from AND :to")
    fun observeExceptions(from: String, to: String): Flow<List<AppointmentExceptionEntity>>

    @Query("DELETE FROM appointment_exception WHERE appointment_id = :appointmentId AND date = :date")
    suspend fun deleteException(appointmentId: String, date: String)

    @Insert
    suspend fun insertException(e: AppointmentExceptionEntity)

    @Transaction
    suspend fun replaceException(e: AppointmentExceptionEntity) {
        deleteException(e.appointmentId, e.date)
        insertException(e)
    }
}

/** /PF4250/ Zeitfenster und Ruhezeiten. */
@Dao
interface ReminderConfigDao {
    @Query("SELECT * FROM reminder_window ORDER BY sort_order, start_min")
    fun observeWindows(): Flow<List<ReminderWindowEntity>>

    @Upsert
    suspend fun upsertWindow(w: ReminderWindowEntity)

    @Query("DELETE FROM reminder_window WHERE id = :id")
    suspend fun deleteWindow(id: String)

    @Query("SELECT * FROM quiet_period ORDER BY kind DESC, start_min")
    fun observeQuiet(): Flow<List<QuietPeriodEntity>>

    @Upsert
    suspend fun upsertQuiet(q: QuietPeriodEntity)

    @Query("DELETE FROM quiet_period WHERE id = :id")
    suspend fun deleteQuiet(id: String)
}

/** /PF4370/ */
@Dao
interface ReminderLogDao {
    @Insert
    suspend fun insert(e: ReminderLogEntity)

    @Query("UPDATE reminder_log SET action = :action, action_at = :at WHERE id = :id")
    suspend fun setAction(id: String, action: String, at: Long)

    @Query("SELECT * FROM reminder_log WHERE fired_at >= :from ORDER BY fired_at")
    fun observeSince(from: Long): Flow<List<ReminderLogEntity>>

    @Query("SELECT * FROM reminder_log WHERE fired_at >= :from ORDER BY fired_at")
    suspend fun since(from: Long): List<ReminderLogEntity>

    /** /PF4370/ Aufbewahrung 90 Tage. */
    @Query("DELETE FROM reminder_log WHERE fired_at < :before")
    suspend fun deleteBefore(before: Long): Int
}

/** Sperr-relevante Sicht auf Fremdeinheiten (/PF5330/); Erfassung folgt M5. */
data class ActivityBlockRow(
    @androidx.room.ColumnInfo(name = "start_at") val startAt: Long?,
    @androidx.room.ColumnInfo(name = "duration_min") val durationMin: Int?,
    val status: String,
    @androidx.room.ColumnInfo(name = "buffer_before_min") val bufferBeforeMin: Int,
    @androidx.room.ColumnInfo(name = "buffer_after_min") val bufferAfterMin: Int,
    @androidx.room.ColumnInfo(name = "typical_duration_min") val typicalDurationMin: Int,
)

@Dao
interface ActivityBlockDao {
    @Query(
        "SELECT e.start_at, e.duration_min, e.status, t.buffer_before_min, t.buffer_after_min, t.typical_duration_min " +
            "FROM activity_entry e JOIN activity_template t ON t.id = e.template_id WHERE e.date BETWEEN :from AND :to",
    )
    fun observe(from: String, to: String): Flow<List<ActivityBlockRow>>
}
