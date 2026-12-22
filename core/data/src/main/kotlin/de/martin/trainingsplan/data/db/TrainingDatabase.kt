package de.martin.trainingsplan.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import de.martin.trainingsplan.data.db.dao.AppointmentDao
import de.martin.trainingsplan.data.db.dao.ExerciseDao
import de.martin.trainingsplan.data.db.dao.GtgDao
import de.martin.trainingsplan.data.db.dao.MaxTestDao
import de.martin.trainingsplan.data.db.dao.PlanDao
import de.martin.trainingsplan.data.db.dao.ProfileDao
import de.martin.trainingsplan.data.db.dao.SettingDao
import de.martin.trainingsplan.data.db.entity.ActivityEntryEntity
import de.martin.trainingsplan.data.db.entity.ActivityTemplateEntity
import de.martin.trainingsplan.data.db.entity.AppSettingEntity
import de.martin.trainingsplan.data.db.entity.AppointmentExceptionEntity
import de.martin.trainingsplan.data.db.entity.BssSessionEntity
import de.martin.trainingsplan.data.db.entity.BssSetEntity
import de.martin.trainingsplan.data.db.entity.SetLogEntity
import de.martin.trainingsplan.data.db.entity.DayAdjustmentEntity
import de.martin.trainingsplan.data.db.entity.DayItemStatusEntity
import de.martin.trainingsplan.data.db.entity.DensityBlockEntity
import de.martin.trainingsplan.data.db.entity.DensitySetEntity
import de.martin.trainingsplan.data.db.entity.ExerciseEntity
import de.martin.trainingsplan.data.db.entity.ExerciseStageEntity
import de.martin.trainingsplan.data.db.entity.FixedAppointmentEntity
import de.martin.trainingsplan.data.db.entity.GtgSetEntity
import de.martin.trainingsplan.data.db.entity.LadderEntity
import de.martin.trainingsplan.data.db.entity.LadderMovementEntity
import de.martin.trainingsplan.data.db.entity.LadderReductionEntity
import de.martin.trainingsplan.data.db.entity.LadderRungEntity
import de.martin.trainingsplan.data.db.entity.LadderSessionEntity
import de.martin.trainingsplan.data.db.entity.MaxTestEntity
import de.martin.trainingsplan.data.db.entity.MaxTestRequestEntity
import de.martin.trainingsplan.data.db.entity.PauseEntity
import de.martin.trainingsplan.data.db.entity.ProgressionChangeEntity
import de.martin.trainingsplan.data.db.entity.QuietPeriodEntity
import de.martin.trainingsplan.data.db.entity.ReminderLogEntity
import de.martin.trainingsplan.data.db.entity.ReminderWindowEntity
import de.martin.trainingsplan.data.db.entity.SelfAssessmentEntity
import de.martin.trainingsplan.data.db.entity.ShockSessionEntity
import de.martin.trainingsplan.data.db.entity.ShockSetEntity
import de.martin.trainingsplan.data.db.entity.TimerStateEntity
import de.martin.trainingsplan.data.db.entity.TrainingDayEntity
import de.martin.trainingsplan.data.db.entity.UserProfileEntity
import de.martin.trainingsplan.data.db.entity.WarningEventEntity
import de.martin.trainingsplan.data.db.entity.WeekOverrideEntity
import de.martin.trainingsplan.data.db.entity.WeekReviewEntity
import de.martin.trainingsplan.data.db.entity.WeekTemplateDayEntity
import de.martin.trainingsplan.data.db.entity.WeekTemplateEntity

/**
 * /PF2060/ Room-Datenbank `trainingsplan.db`, WAL-Modus. /PF4410/ Version 1 mit ALLEN Tabellen aus Kap. 4.2.
 * /PF2070/ Schema-Export nach core/data/schemas; jede Änderung: Version +1 und explizite Migration in
 * db/migration/Migration_n_m.kt (fallbackToDestructiveMigration ist verboten).
 * Erfüllt /LD010/–/LD200/, /LF480/, /LQ080/.
 */
@Database(
    version = TrainingDatabase.VERSION,
    exportSchema = true,
    entities = [
        UserProfileEntity::class,
        WeekTemplateEntity::class,
        WeekTemplateDayEntity::class,
        FixedAppointmentEntity::class,
        AppointmentExceptionEntity::class,
        ExerciseEntity::class,
        ExerciseStageEntity::class,
        MaxTestEntity::class,
        MaxTestRequestEntity::class,
        TrainingDayEntity::class,
        DayItemStatusEntity::class,
        GtgSetEntity::class,
        LadderSessionEntity::class,
        LadderMovementEntity::class,
        LadderEntity::class,
        LadderRungEntity::class,
        LadderReductionEntity::class,
        DensityBlockEntity::class,
        DensitySetEntity::class,
        ShockSessionEntity::class,
        ShockSetEntity::class,
        BssSessionEntity::class,
        BssSetEntity::class,
        SetLogEntity::class,
        SelfAssessmentEntity::class,
        WeekReviewEntity::class,
        WarningEventEntity::class,
        ProgressionChangeEntity::class,
        AppSettingEntity::class,
        ReminderWindowEntity::class,
        QuietPeriodEntity::class,
        ActivityTemplateEntity::class,
        ActivityEntryEntity::class,
        PauseEntity::class,
        DayAdjustmentEntity::class,
        WeekOverrideEntity::class,
        TimerStateEntity::class,
        ReminderLogEntity::class,
    ],
)
abstract class TrainingDatabase : RoomDatabase() {
    abstract fun settingDao(): SettingDao
    abstract fun profileDao(): ProfileDao
    abstract fun planDao(): PlanDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun maxTestDao(): MaxTestDao
    abstract fun gtgDao(): GtgDao
    abstract fun appointmentDao(): AppointmentDao
    abstract fun reminderConfigDao(): de.martin.trainingsplan.data.db.dao.ReminderConfigDao
    abstract fun reminderLogDao(): de.martin.trainingsplan.data.db.dao.ReminderLogDao
    abstract fun activityBlockDao(): de.martin.trainingsplan.data.db.dao.ActivityBlockDao
    abstract fun sessionDao(): de.martin.trainingsplan.data.db.dao.SessionDao
    abstract fun timerStateDao(): de.martin.trainingsplan.data.db.dao.TimerStateDao
    abstract fun activityDao(): de.martin.trainingsplan.data.db.dao.ActivityDao
    abstract fun warningDao(): de.martin.trainingsplan.data.db.dao.WarningDao
    abstract fun assessmentDao(): de.martin.trainingsplan.data.db.dao.AssessmentDao
    // Export/Import und „Alle Daten löschen" arbeiten generisch über SupportSQLiteDatabase (DataTransferRepositoryImpl).

    companion object {
        const val VERSION = 2
        const val NAME = "trainingsplan.db"
        /** Anzahl Tabellen aus Kap. 4.2 (Schema-Test). */
        const val TABLE_COUNT = 38
    }
}
