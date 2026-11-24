package de.martin.trainingsplan.data.repo

import androidx.room.withTransaction
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.db.entity.AppSettingEntity
import de.martin.trainingsplan.data.db.entity.TrainingDayEntity
import de.martin.trainingsplan.data.db.entity.WeekTemplateEntity
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DeloadOverride
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.model.TrainingDay
import de.martin.trainingsplan.domain.model.UserProfile
import de.martin.trainingsplan.domain.model.WeekTemplate
import de.martin.trainingsplan.domain.repo.AppointmentRepository
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.GtgRepository
import de.martin.trainingsplan.domain.repo.MaxTestRepository
import de.martin.trainingsplan.domain.repo.PlanRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingKey
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.Ids
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** /PF4250/ /PF7001/ /PF7002/ Einstellungen in `app_setting`. */
@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val db: TrainingDatabase,
    private val clock: AppClock,
) : SettingsRepository {
    private val dao = db.settingDao()

    override fun observe(): Flow<Settings> =
        dao.observeAll().map { rows -> Settings(rows.associate { it.key to it.value }) }.distinctUntilChanged { a, b ->
            a.rawValues() == b.rawValues()
        }

    override suspend fun current(): Settings = Settings(dao.getAll().associate { it.key to it.value })

    override suspend fun <T> set(key: SettingKey<T>, value: T): Boolean = setAny(key, value)

    override suspend fun setAny(key: SettingKey<*>, value: Any?): Boolean {
        if (!key.validateAny(value)) return false
        return db.withTransaction {
            val current = current()
            if (!SettingsCatalog.crossValidate(current, key, value)) return@withTransaction false
            val now = clock.now().toEpochMilli()
            val updates = mapOf<SettingKey<*>, Any?>(key to value) + SettingsCatalog.dependentUpdates(current, key, value)
            dao.upsertAll(updates.map { (k, v) -> AppSettingEntity(k.key, k.encodeAny(v), now) })
            true
        }
    }

    override suspend fun reset(key: SettingKey<*>) {
        if (!key.internal) dao.delete(key.key)
    }

    /**
     * /PF7002/ Skalare löschen und Tabellenwerte auf Seed (G02 Boxen, G13 Zeitfenster/Nachtruhe, G14 Aktivitätsarten).
     * G01 Wochenplan legt `ResetSettingsGroupUseCase` als neue Vorlage „gilt ab" an (/PF5020/).
     */
    override suspend fun resetGroup(group: SettingGroup, deactivateCustomRows: Boolean) {
        if (group == SettingGroup.INTERNAL) return
        db.withTransaction {
            dao.deleteAll(SettingsCatalog.inGroup(group).map { it.key })
            val s = db.openHelper.writableDatabase
            val now = clock.now().toEpochMilli()
            when (group) {
                SettingGroup.APPOINTMENTS -> de.martin.trainingsplan.data.seed.SeedData.resetAppointments(s, now, deactivateCustomRows)
                SettingGroup.REMINDERS -> de.martin.trainingsplan.data.seed.SeedData.resetReminderConfig(s, now, deactivateCustomRows)
                SettingGroup.ACTIVITIES -> de.martin.trainingsplan.data.seed.SeedData.resetActivities(s, now, deactivateCustomRows)
                else -> Unit
            }
        }
    }
}

/** /PF4110/ */
@Singleton
class ProfileRepositoryImpl @Inject constructor(
    db: TrainingDatabase,
    private val clock: AppClock,
) : ProfileRepository {
    private val dao = db.profileDao()
    override fun observe(): Flow<UserProfile?> = dao.observe().map { it?.toDomain() }
    override suspend fun setProgramStart(date: LocalDate) = dao.setProgramStart(date.toString(), clock.now().toEpochMilli())
    override suspend fun completeOnboarding(at: Instant, disclaimerAccepted: Boolean) =
        dao.completeOnboarding(at.toEpochMilli(), if (disclaimerAccepted) at.toEpochMilli() else null)
}

/** /PF4120/ /PF4160/ /PF4340/ /PF4350/ /PF4330/ */
@Singleton
class PlanRepositoryImpl @Inject constructor(
    private val db: TrainingDatabase,
    private val clock: AppClock,
) : PlanRepository {
    private val dao = db.planDao()
    private fun now() = clock.now().toEpochMilli()

    override fun observeTemplates(): Flow<List<WeekTemplate>> =
        combine(dao.observeTemplates(), dao.observeTemplateDays()) { templates, days ->
            val byTemplate = days.groupBy { it.templateId }
            templates.map { t ->
                WeekTemplate(
                    t.id, t.validFrom.toDate(),
                    byTemplate[t.id].orEmpty().map { it.toDomain() }.associateBy { it.dayOfWeek },
                )
            }
        }

    override suspend fun saveTemplate(validFrom: LocalDate, days: List<TemplateDay>) {
        db.withTransaction {
            val now = now()
            val existing = dao.templateByValidFrom(validFrom.toString())
            val id = existing?.id ?: Ids.newId()
            if (existing == null) {
                dao.insertTemplate(WeekTemplateEntity(id, validFrom.toString(), now, now))
            } else {
                dao.deleteTemplateDays(id)
                dao.touchTemplate(id, now)
            }
            dao.insertTemplateDays(days.map { it.toEntity(id) })
        }
    }

    override fun observeTrainingDays(from: LocalDate, to: LocalDate): Flow<List<TrainingDay>> =
        dao.observeTrainingDays(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun getTrainingDay(date: LocalDate): TrainingDay? = dao.getTrainingDay(date.toString())?.toDomain()

    override suspend fun ensureTrainingDay(day: TrainingDay) = dao.insertTrainingDayIfAbsent(day.toEntity(now()))

    override suspend fun updateTrainingDayCache(day: TrainingDay) =
        dao.updateCache(day.date.toString(), day.effectiveType?.name, day.isDeload, day.paused, day.volumeFactorPct, now())

    override suspend fun updatePlannedType(date: LocalDate, type: DayType) =
        dao.updatePlannedType(date.toString(), type.name, now())

    override suspend fun saveNote(date: LocalDate, note: String?, weekStart: LocalDate, plannedType: DayType) {
        db.withTransaction {
            val now = now()
            dao.insertTrainingDayIfAbsent(
                TrainingDayEntity(date.toString(), weekStart.toString(), plannedType.name, plannedType.name, false, false, 100, null, null, now),
            )
            dao.updateNote(date.toString(), note, now)
        }
    }

    override fun observeAdjustments(from: LocalDate, to: LocalDate): Flow<List<DayAdjustment>> =
        dao.observeAdjustments(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun addAdjustment(adjustment: DayAdjustment) = dao.insertAdjustment(adjustment.toEntity(now()))

    override suspend fun markAdjustmentsUndone(ids: List<String>, at: Instant) = dao.markUndone(ids, at.toEpochMilli())

    override fun observeItemStatuses(from: LocalDate, to: LocalDate): Flow<List<DayItemStatus>> =
        dao.observeItemStatuses(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun setItemStatus(status: DayItemStatus) = dao.upsertItemStatus(status.toEntity(now()))

    override suspend fun getItemStatus(date: LocalDate, itemKey: String): DayItemStatus? =
        dao.getItemStatus(date.toString(), itemKey)?.toDomain()

    override suspend fun latestTrainingDayDate(): LocalDate? = dao.latestTrainingDayDate()?.toDate()

    override fun observeWeekOverrides(): Flow<Map<LocalDate, DeloadOverride>> =
        dao.observeWeekOverrides().map { l -> l.associate { it.weekStart.toDate() to enumOr(it.deload, DeloadOverride.FORCE_OFF) } }

    override suspend fun setWeekOverride(weekStart: LocalDate, override: DeloadOverride?) {
        if (override == null) dao.deleteWeekOverride(weekStart.toString())
        else dao.upsertWeekOverride(de.martin.trainingsplan.data.db.entity.WeekOverrideEntity(weekStart.toString(), override.name, now()))
    }

    override fun observePauses(): Flow<List<Pause>> = dao.observePauses().map { l -> l.map { it.toDomain() } }

    override suspend fun autoAdjustmentsFrom(from: LocalDate): List<DayAdjustment> = dao.autoAdjustmentsFrom(from.toString()).map { it.toDomain() }

    override suspend fun updateAdjustment(adjustment: DayAdjustment) = dao.updateAdjustment(
        adjustment.id, adjustment.originalType.name, adjustment.newType.name, adjustment.mode.name, adjustment.superseded, now(),
    )

    override suspend fun supersedeAdjustment(id: String) = dao.supersede(id, now())

    override suspend fun updateCompletion(date: LocalDate, completion: Double?) = dao.updateCompletion(date.toString(), completion, now())

    override suspend fun savePause(pause: Pause) {
        val existing = dao.observePauses().first().firstOrNull { it.id == pause.id }
        dao.upsertPause(pause.toEntity(existing?.createdAt ?: now(), now()))
    }

    override suspend fun deletePause(id: String) = dao.deletePause(id)
}

/** /PF4140/ /PF4240/ */
@Singleton
class ExerciseRepositoryImpl @Inject constructor(
    db: TrainingDatabase,
    private val clock: AppClock,
) : ExerciseRepository {
    private val dao = db.exerciseDao()
    override fun observeExercises(): Flow<List<Exercise>> = dao.observeExercises().map { l -> l.map { it.toDomain() } }
    override fun observeStages(): Flow<List<ExerciseStage>> = dao.observeStages().map { l -> l.map { it.toDomain() } }
    override suspend fun getExercise(id: String): Exercise? = dao.getExercise(id)?.toDomain()
    override suspend fun getStages(exerciseId: String): List<ExerciseStage> = dao.getStages(exerciseId).map { it.toDomain() }
    override suspend fun changeStage(change: ProgressionChange) = dao.changeStage(change.toEntity(change.changedAt.toEpochMilli()))
    override suspend fun setGtgEnabled(exerciseId: String, enabled: Boolean) =
        dao.setGtgEnabled(exerciseId, enabled, clock.now().toEpochMilli())
    override suspend fun setSetSizeOverride(exerciseId: String, value: Int?, at: Instant) =
        dao.setSetSizeOverride(exerciseId, value, at.toEpochMilli())
    override fun observeProgressionChanges(exerciseId: String): Flow<List<ProgressionChange>> =
        dao.observeProgressionChanges(exerciseId).map { l -> l.map { it.toDomain() } }
}

/** /PF4150/ */
@Singleton
class MaxTestRepositoryImpl @Inject constructor(
    db: TrainingDatabase,
    private val clock: AppClock,
) : MaxTestRepository {
    private val dao = db.maxTestDao()
    override fun observeMaxTests(): Flow<List<MaxTest>> = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override fun observeOpenRequests(): Flow<List<MaxTestRequest>> = dao.observeOpenRequests().map { l -> l.map { it.toDomain() } }
    override suspend fun recordTest(test: MaxTest) = dao.recordTest(test.toEntity(clock.now().toEpochMilli()))
    override suspend fun addRequest(request: MaxTestRequest) = dao.insertRequest(request.toEntity(clock.now().toEpochMilli()))
    override suspend fun dismissRequest(id: String, at: Instant) = dao.dismiss(id, at.toEpochMilli())
    override suspend fun openRequests(exerciseId: String): List<MaxTestRequest> = dao.openRequests(exerciseId).map { it.toDomain() }
}

/** /PF4170/ */
@Singleton
class GtgRepositoryImpl @Inject constructor(
    db: TrainingDatabase,
    private val clock: AppClock,
) : GtgRepository {
    private val dao = db.gtgDao()
    override fun observeSets(from: LocalDate, to: LocalDate): Flow<List<GtgSet>> =
        dao.observe(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }
    override suspend fun lastSet(exerciseId: String): GtgSet? = dao.lastSet(exerciseId)?.toDomain()
    override suspend fun insert(set: GtgSet) = dao.insert(set.toEntity(clock.now().toEpochMilli()))
    override suspend fun delete(id: String) = dao.delete(id)
    override suspend fun getSet(id: String): GtgSet? = dao.get(id)?.toDomain()
}
