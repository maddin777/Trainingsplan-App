package de.martin.trainingsplan.data.repo

import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.db.entity.ActivityEntryEntity
import de.martin.trainingsplan.data.db.entity.ActivityTemplateEntity
import de.martin.trainingsplan.data.db.entity.SelfAssessmentEntity
import de.martin.trainingsplan.data.db.entity.WarningEventEntity
import de.martin.trainingsplan.data.db.entity.WeekReviewEntity
import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivitySource
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.AssessmentContext
import de.martin.trainingsplan.domain.model.AssessmentRef
import de.martin.trainingsplan.domain.model.FollowupState
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.LoadProfile
import de.martin.trainingsplan.domain.model.SelfAssessment
import de.martin.trainingsplan.domain.model.WarningEvent
import de.martin.trainingsplan.domain.model.WarningStatus
import de.martin.trainingsplan.domain.model.WarningType
import de.martin.trainingsplan.domain.model.WeekReview
import de.martin.trainingsplan.domain.repo.ActivityRepository
import de.martin.trainingsplan.domain.repo.AssessmentRepository
import de.martin.trainingsplan.domain.repo.WarningRepository
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

// ------------------------------------------------------------------------------------------- Mapper M5/M6
internal fun ActivityTemplateEntity.toDomain() = ActivityTemplate(
    id, builtinKey, name, iconKey, colorArgb,
    LoadProfile(
        enumOr(loadLegs, LoadLevel.NONE), enumOr(loadPush, LoadLevel.NONE), enumOr(loadPullShoulders, LoadLevel.NONE),
        enumOr(loadCore, LoadLevel.NONE), enumOr(loadEndurance, LoadLevel.NONE),
    ),
    typicalDurationMin, enumOr(defaultIntensity, Intensity.MEDIUM), bufferBeforeMin, bufferAfterMin, loweringSteps, active, sortOrder,
)

internal fun ActivityTemplate.toEntity(created: Long, now: Long) = ActivityTemplateEntity(
    id, builtinKey, name, iconKey, colorArgb, profile.legs.name, profile.push.name, profile.pullShoulders.name, profile.core.name,
    profile.endurance.name, typicalDurationMin, defaultIntensity.name, bufferBeforeMin, bufferAfterMin, loweringSteps, active, sortOrder, created, now,
)

internal fun ActivityEntryEntity.toDomain() = ActivityEntry(
    id, templateId, date.toDate(), startAt?.toInstant(), zoneId, durationMin, enumOr(intensity, Intensity.MEDIUM), effort, distanceM, note,
    enumOr(status, ActivityStatus.DONE), enumOr(source, ActivitySource.MANUAL), enumOr(followupState, FollowupState.NONE), createdAt.toInstant(),
)

internal fun ActivityEntry.toEntity(now: Long) = ActivityEntryEntity(
    id, templateId, date.toString(), startAt?.toEpochMilli(), zoneId, durationMin, intensity.name, effort, distanceM, note, status.name,
    source.name, followupState.name, createdAt.toEpochMilli(), now,
)

internal fun WarningEventEntity.toDomain() = WarningEvent(
    id, enumOr(type, WarningType.CONSECUTIVE_HEAVY), date.toDate(), weekStart.toDate(), dedupeKey, contextJson,
    enumOr(status, WarningStatus.OPEN), createdAt.toInstant(), resolvedAt?.toInstant(),
)

internal fun SelfAssessmentEntity.toDomain() = SelfAssessment(
    id, date.toDate(), recordedAt.toInstant(), enumOr(context, AssessmentContext.DAILY), elbows, chest, shoulders, rir,
    refType?.let { enumOr(it, AssessmentRef.GTG) }, refId, note,
)

/** /PF4310/ /PF4320/ */
@Singleton
class ActivityRepositoryImpl @Inject constructor(db: TrainingDatabase, private val clock: AppClock) : ActivityRepository {
    private val dao = db.activityDao()
    private fun now() = clock.now().toEpochMilli()

    override fun observeTemplates(): Flow<List<ActivityTemplate>> = dao.observeTemplates().map { l -> l.map { it.toDomain() } }
    override fun observeEntries(from: LocalDate, to: LocalDate): Flow<List<ActivityEntry>> =
        dao.observeEntries(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }
    override suspend fun entriesFrom(from: LocalDate) = dao.entriesFrom(from.toString()).map { it.toDomain() }
    override suspend fun getEntry(id: String) = dao.getEntry(id)?.toDomain()
    override suspend fun latestEntry() = dao.latestEntry()?.toDomain()
    override suspend fun saveEntry(entry: ActivityEntry) = dao.upsertEntry(entry.toEntity(now()))
    override suspend fun deleteEntry(id: String) = dao.deleteEntry(id)
    override suspend fun saveTemplate(template: ActivityTemplate) {
        val existing = dao.getTemplate(template.id)
        dao.upsertTemplate(template.toEntity(existing?.createdAt ?: now(), now()))
    }
    override suspend fun deleteOrDeactivateTemplate(id: String): Boolean = dao.deleteOrDeactivate(id, now())
}

/** /PF4230/ */
@Singleton
class WarningRepositoryImpl @Inject constructor(db: TrainingDatabase, private val clock: AppClock) : WarningRepository {
    private val dao = db.warningDao()
    override fun observe(from: LocalDate, to: LocalDate) = dao.observe(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }
    override suspend fun between(from: LocalDate, to: LocalDate) = dao.between(from.toString(), to.toString()).map { it.toDomain() }
    override suspend fun insert(event: WarningEvent) = dao.insert(
        WarningEventEntity(
            event.id, event.type.name, event.date.toString(), event.weekStart.toString(), event.dedupeKey, event.contextJson, event.status.name,
            event.createdAt.toEpochMilli(), event.resolvedAt?.toEpochMilli(), clock.now().toEpochMilli(),
        ),
    )
    override suspend fun setStatus(id: String, status: WarningStatus, resolvedAt: Instant?) =
        dao.setStatus(id, status.name, resolvedAt?.toEpochMilli(), clock.now().toEpochMilli())
}

/** /PF4220/ */
@Singleton
class AssessmentRepositoryImpl @Inject constructor(db: TrainingDatabase, private val clock: AppClock) : AssessmentRepository {
    private val dao = db.assessmentDao()
    override fun observe(from: LocalDate, to: LocalDate) = dao.observe(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }
    override suspend fun add(assessment: SelfAssessment) {
        val n = clock.now().toEpochMilli()
        dao.insert(
            SelfAssessmentEntity(
                assessment.id, assessment.date.toString(), assessment.recordedAt.toEpochMilli(), assessment.context.name, assessment.elbows,
                assessment.chest, assessment.shoulders, assessment.rir, assessment.refType?.name, assessment.refId, assessment.note, n, n,
            ),
        )
    }
    override fun observeReview(weekStart: LocalDate) = dao.observeReview(weekStart.toString()).map { r ->
        r?.let { WeekReview(it.weekStart.toDate(), it.completedAt?.toInstant(), it.note) }
    }
    override suspend fun saveReview(review: WeekReview) = dao.upsertReview(
        WeekReviewEntity(review.weekStart.toString(), review.completedAt?.toEpochMilli(), review.note, clock.now().toEpochMilli()),
    )
}
