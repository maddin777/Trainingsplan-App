package de.martin.trainingsplan.data.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.martin.trainingsplan.data.db.DatabaseFactory
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.repo.AppointmentRepositoryImpl
import de.martin.trainingsplan.data.repo.ExerciseRepositoryImpl
import de.martin.trainingsplan.data.repo.GtgRepositoryImpl
import de.martin.trainingsplan.data.repo.MaxTestRepositoryImpl
import de.martin.trainingsplan.data.repo.PlanRepositoryImpl
import de.martin.trainingsplan.data.repo.ProfileRepositoryImpl
import de.martin.trainingsplan.data.repo.SettingsRepositoryImpl
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.GtgRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.time.AppClock
import javax.inject.Singleton

/** /PF2090/ Hilt-Bindungen der Datenschicht. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context, clock: AppClock): TrainingDatabase = DatabaseFactory.create(context, clock)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun settings(impl: SettingsRepositoryImpl): SettingsRepository
    @Binds abstract fun profile(impl: ProfileRepositoryImpl): ProfileRepository
    @Binds abstract fun plan(impl: PlanRepositoryImpl): PlanRepository
    @Binds abstract fun exercise(impl: ExerciseRepositoryImpl): ExerciseRepository
    @Binds abstract fun maxTest(impl: MaxTestRepositoryImpl): MaxTestRepository
    @Binds abstract fun gtg(impl: GtgRepositoryImpl): GtgRepository
    @Binds abstract fun appointment(impl: AppointmentRepositoryImpl): AppointmentRepository
    @Binds abstract fun reminderConfig(impl: de.martin.trainingsplan.data.repo.ReminderConfigRepositoryImpl): de.martin.trainingsplan.domain.repo.ReminderConfigRepository
    @Binds abstract fun reminderLog(impl: de.martin.trainingsplan.data.repo.ReminderLogRepositoryImpl): de.martin.trainingsplan.domain.repo.ReminderLogRepository
    @Binds abstract fun activityBlocks(impl: de.martin.trainingsplan.data.repo.ActivityBlockRepositoryImpl): de.martin.trainingsplan.domain.repo.ActivityBlockRepository
    @Binds abstract fun sessions(impl: de.martin.trainingsplan.data.repo.SessionRepositoryImpl): de.martin.trainingsplan.domain.repo.SessionRepository
    @Binds abstract fun history(impl: de.martin.trainingsplan.data.repo.TrainingHistoryRepositoryImpl): de.martin.trainingsplan.domain.repo.TrainingHistoryRepository
    @Binds abstract fun activities(impl: de.martin.trainingsplan.data.repo.ActivityRepositoryImpl): de.martin.trainingsplan.domain.repo.ActivityRepository
    @Binds abstract fun warnings(impl: de.martin.trainingsplan.data.repo.WarningRepositoryImpl): de.martin.trainingsplan.domain.repo.WarningRepository
    @Binds abstract fun assessments(impl: de.martin.trainingsplan.data.repo.AssessmentRepositoryImpl): de.martin.trainingsplan.domain.repo.AssessmentRepository
    @Binds abstract fun transfer(impl: de.martin.trainingsplan.data.repo.DataTransferRepositoryImpl): de.martin.trainingsplan.domain.repo.DataTransferRepository
    @Binds abstract fun exerciseCatalog(impl: de.martin.trainingsplan.data.repo.ExerciseCatalogRepositoryImpl): de.martin.trainingsplan.domain.usecase.ExerciseCatalogRepository
    @Binds abstract fun timers(impl: de.martin.trainingsplan.data.repo.TimerStateRepositoryImpl): de.martin.trainingsplan.domain.repo.TimerStateRepository
}
