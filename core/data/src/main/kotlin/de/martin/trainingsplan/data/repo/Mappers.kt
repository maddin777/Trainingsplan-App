package de.martin.trainingsplan.data.repo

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
import de.martin.trainingsplan.data.db.entity.WeekTemplateDayEntity
import de.martin.trainingsplan.domain.model.AdjustmentCause
import de.martin.trainingsplan.domain.model.AdjustmentMode
import de.martin.trainingsplan.domain.model.DayAdjustment
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.GtgSet
import de.martin.trainingsplan.domain.model.InputMode
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.MaxTest
import de.martin.trainingsplan.domain.model.MaxTestReason
import de.martin.trainingsplan.domain.model.MaxTestRequest
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.Pause
import de.martin.trainingsplan.domain.model.PauseKind
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.ProgressionReason
import de.martin.trainingsplan.domain.model.SetSource
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.model.TrainingDay
import de.martin.trainingsplan.domain.model.UserProfile
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/**
 * Entity ↔ Domäne. /PF4020/ unbekannte Aufzählungswerte → Fallback im Betrieb (Import prüft Spalten, Pflichtfelder und Typen; Aufzählungen → Lücke, siehe BAU-STATUS).
 */
internal inline fun <reified E : Enum<E>> enumOr(value: String?, fallback: E): E =
    value?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: fallback

internal fun String.toDate(): LocalDate = LocalDate.parse(this)
internal fun Long.toInstant(): Instant = Instant.ofEpochMilli(this)

internal fun UserProfileEntity.toDomain() = UserProfile(
    displayName, programStartDate.toDate(), onboardingCompletedAt?.toInstant(), disclaimerAcceptedAt?.toInstant(),
)

internal fun WeekTemplateDayEntity.toDomain() = TemplateDay(
    dayOfWeek = DayOfWeek.of(dayOfWeek),
    dayType = enumOr(dayType, DayType.REST),
    shockExerciseId = shockExerciseId,
    densityMode = enumOr(densityMode, DensityMode.NONE),
    densityExerciseId = densityExerciseId,
    densityAltExerciseId = densityAltExerciseId,
)

internal fun TemplateDay.toEntity(templateId: String) = WeekTemplateDayEntity(
    templateId, dayOfWeek.value, dayType.name, shockExerciseId, densityMode.name, densityExerciseId, densityAltExerciseId,
)

internal fun ExerciseEntity.toDomain() = Exercise(
    id, builtinKey, name, enumOr(movement, Movement.PUSH), currentStageId, active, gtgCapable, gtgEnabled,
    densityCapable, setSizeOverride, sortOrder, isBuiltin,
)

internal fun ExerciseStageEntity.toDomain() = ExerciseStage(
    id, exerciseId, orderIndex, name, shortDescription, techniqueNotes, unilateral, builtinKey, active,
)

internal fun MaxTestEntity.toDomain() = MaxTest(
    id, exerciseId, stageId, date.toDate(), performedAt.toInstant(), zoneId, cleanReps, percentUsed, roundingUsed,
    computedSetSize, enumOr(reason, MaxTestReason.MANUAL), enumOr(inputMode, InputMode.NUMBER), requestId,
)

internal fun MaxTest.toEntity(now: Long) = MaxTestEntity(
    id, exerciseId, stageId, date.toString(), performedAt.toEpochMilli(), zoneId, cleanReps, percentUsed, roundingUsed,
    computedSetSize, reason.name, inputMode.name, requestId, now, now,
)

internal fun MaxTestRequestEntity.toDomain() = MaxTestRequest(
    id, exerciseId, enumOr(reason, MaxTestReason.MANUAL), createdDate.toDate(), fulfilledByTestId, dismissedAt?.toInstant(),
)

internal fun MaxTestRequest.toEntity(now: Long) = MaxTestRequestEntity(
    id, exerciseId, reason.name, createdDate.toString(), fulfilledByTestId, dismissedAt?.toEpochMilli(), null, now, now,
)

internal fun GtgSetEntity.toDomain() = GtgSet(
    id, date.toDate(), performedAt.toInstant(), zoneId, exerciseId, stageId, plannedReps, actualReps, belowMinGap,
    enumOr(source, SetSource.APP), rir,
)

internal fun GtgSet.toEntity(now: Long) = GtgSetEntity(
    id, date.toString(), performedAt.toEpochMilli(), zoneId, exerciseId, stageId, plannedReps, actualReps, belowMinGap,
    null, null, null, rir, source.name, now, now,
)

internal fun TrainingDayEntity.toDomain() = TrainingDay(
    date.toDate(), weekStart.toDate(), enumOr(plannedType, DayType.REST), effectiveType?.let { enumOr(it, DayType.REST) },
    isDeload, paused, volumeFactorPct, note, completion,
)

internal fun TrainingDay.toEntity(now: Long) = TrainingDayEntity(
    date.toString(), weekStart.toString(), plannedType.name, effectiveType?.name, isDeload, paused, volumeFactorPct,
    note, completion, now,
)

internal fun DayItemStatusEntity.toDomain() = DayItemStatus(
    date.toDate(), itemKey, enumOr(status, ItemStatus.OPEN), snoozedUntil?.toInstant(), overrideExerciseId, volumePct,
)

internal fun DayItemStatus.toEntity(now: Long) = DayItemStatusEntity(
    date.toString(), itemKey, status.name, snoozedUntil?.toEpochMilli(), overrideExerciseId, volumePct, now,
)

internal fun DayAdjustmentEntity.toDomain() = DayAdjustment(
    id, date.toDate(), enumOr(originalType, DayType.REST), enumOr(newType, DayType.REST),
    enumOr(cause, AdjustmentCause.MANUAL), triggerRef, swapGroupId, enumOr(mode, AdjustmentMode.APPLIED),
    undone, superseded, createdAt.toInstant(),
)

internal fun DayAdjustment.toEntity(now: Long) = DayAdjustmentEntity(
    id, date.toString(), originalType.name, newType.name, cause.name, triggerRef, swapGroupId, mode.name, undone,
    null, superseded, createdAt.toEpochMilli(), now,
)

internal fun PauseEntity.toDomain() = Pause(
    id, enumOr(kind, PauseKind.PAUSE), startDate.toDate(), endDate?.toDate(), volumeFactorPct, countersMode,
    enumOr(reasonCategory, de.martin.trainingsplan.domain.model.PauseReason.OTHER), reason,
    enumOr(origin, de.martin.trainingsplan.domain.model.PauseOrigin.USER),
    reentryDecision?.let { enumOr(it, de.martin.trainingsplan.domain.model.ReentryDecision.DECLINED) }, reentryOf, startedAt.toInstant(),
)

internal fun Pause.toEntity(createdAt: Long, now: Long) = PauseEntity(
    id, kind.name, startDate.toString(), endDate?.toString(), startedAt?.toEpochMilli() ?: now, reasonCategory.name, reason,
    volumeFactorPct, countersMode, origin.name, reentryDecision?.name, reentryOf, createdAt, now,
)

internal fun ProgressionChangeEntity.toDomain() = ProgressionChange(
    id, exerciseId, oldStageId, newStageId, date.toDate(), changedAt.toInstant(), enumOr(reason, ProgressionReason.MANUAL),
)

internal fun ProgressionChange.toEntity(now: Long) = ProgressionChangeEntity(
    id, exerciseId, oldStageId, newStageId, date.toString(), changedAt.toEpochMilli(), reason.name, null, now, now,
)

internal fun FixedAppointmentEntity.toDomain() = FixedAppointment(
    id, name, active, daysMask, startMin, endMin, bufferBeforeMin, bufferAfterMin,
)
