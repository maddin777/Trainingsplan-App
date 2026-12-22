package de.martin.trainingsplan.data.repo

import androidx.room.withTransaction
import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.db.dao.BssWithSets
import de.martin.trainingsplan.data.db.dao.DensityWithSets
import de.martin.trainingsplan.data.db.dao.LadderSessionFull
import de.martin.trainingsplan.data.db.dao.ShockWithSets
import de.martin.trainingsplan.data.db.entity.AppointmentExceptionEntity
import de.martin.trainingsplan.data.db.entity.BssSessionEntity
import de.martin.trainingsplan.data.db.entity.BssSetEntity
import de.martin.trainingsplan.data.db.entity.DensityBlockEntity
import de.martin.trainingsplan.data.db.entity.DensitySetEntity
import de.martin.trainingsplan.data.db.entity.FixedAppointmentEntity
import de.martin.trainingsplan.data.db.entity.LadderEntity
import de.martin.trainingsplan.data.db.entity.LadderMovementEntity
import de.martin.trainingsplan.data.db.entity.LadderReductionEntity
import de.martin.trainingsplan.data.db.entity.LadderRungEntity
import de.martin.trainingsplan.data.db.entity.LadderSessionEntity
import de.martin.trainingsplan.data.db.entity.QuietPeriodEntity
import de.martin.trainingsplan.data.db.entity.ReminderLogEntity
import de.martin.trainingsplan.data.db.entity.ReminderWindowEntity
import de.martin.trainingsplan.data.db.entity.SelfAssessmentEntity
import de.martin.trainingsplan.data.db.entity.ShockSessionEntity
import de.martin.trainingsplan.data.db.entity.ShockSetEntity
import de.martin.trainingsplan.data.db.entity.TimerStateEntity
import de.martin.trainingsplan.domain.model.ActivityBlock
import de.martin.trainingsplan.domain.model.ActivityStatus
import de.martin.trainingsplan.domain.model.AppointmentException
import de.martin.trainingsplan.domain.model.AppointmentExceptionKind
import de.martin.trainingsplan.domain.model.AssessmentRef
import de.martin.trainingsplan.domain.model.BssSession
import de.martin.trainingsplan.domain.model.BssSet
import de.martin.trainingsplan.domain.model.DayScope
import de.martin.trainingsplan.domain.model.DensityBlock
import de.martin.trainingsplan.domain.model.DensitySet
import de.martin.trainingsplan.domain.model.FixedAppointment
import de.martin.trainingsplan.domain.model.Ladder
import de.martin.trainingsplan.domain.model.LadderMovement
import de.martin.trainingsplan.domain.model.LadderReduction
import de.martin.trainingsplan.domain.model.LadderRung
import de.martin.trainingsplan.domain.model.LadderSession
import de.martin.trainingsplan.domain.model.LadderStatus
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.QuietKind
import de.martin.trainingsplan.domain.model.QuietPeriod
import de.martin.trainingsplan.domain.model.ReminderAction
import de.martin.trainingsplan.domain.model.ReminderKind
import de.martin.trainingsplan.domain.model.ReminderLogEntry
import de.martin.trainingsplan.domain.model.ReminderWindow
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.model.ShockSession
import de.martin.trainingsplan.domain.model.ShockSet
import de.martin.trainingsplan.domain.model.ShockSetEnd
import de.martin.trainingsplan.domain.model.Side
import de.martin.trainingsplan.domain.model.TimerKind
import de.martin.trainingsplan.domain.model.TimerRunState
import de.martin.trainingsplan.domain.model.TimerState
import de.martin.trainingsplan.domain.repo.ActivityBlockRepository
import de.martin.trainingsplan.domain.repo.ReminderConfigRepository
import de.martin.trainingsplan.domain.repo.ReminderLogRepository
import de.martin.trainingsplan.domain.repo.SessionRepository
import de.martin.trainingsplan.domain.repo.TimerStateRepository
import de.martin.trainingsplan.domain.repo.TrainingHistoryRepository
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.PullVariant
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.Ids
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

// ------------------------------------------------------------------------------------------- Mapper M3
internal fun AppointmentExceptionEntity.toDomain() = AppointmentException(
    id, appointmentId, date.toDate(), enumOr(kind, AppointmentExceptionKind.SUSPENDED), newDate?.toDate(), newStartMin, newEndMin, reason,
)

internal fun FixedAppointment.toEntity(sortOrder: Int, created: Long, now: Long) = FixedAppointmentEntity(
    id, name, active, daysMask, startMin, endMin, bufferBeforeMin, bufferAfterMin, sortOrder, created, now,
)

internal fun ReminderWindowEntity.toDomain() = ReminderWindow(id, enumOr(dayScope, DayScope.ALL), startMin, endMin, label, sortOrder)
internal fun QuietPeriodEntity.toDomain() = QuietPeriod(id, enumOr(kind, QuietKind.CUSTOM), daysMask, startMin, endMin, label)

internal fun ReminderLogEntity.toDomain() = ReminderLogEntry(
    id, enumOr(kind, ReminderKind.SET), plannedAt.toInstant(), firedAt.toInstant(),
    exerciseIds?.split(',')?.filter { it.isNotBlank() }.orEmpty(), action?.let { enumOr(it, ReminderAction.DONE) }, actionAt?.toInstant(),
)

/** /PF4130/ */
@Singleton
class AppointmentRepositoryImpl @Inject constructor(db: TrainingDatabase, private val clock: AppClock) :
    de.martin.trainingsplan.domain.repo.AppointmentRepository {
    private val dao = db.appointmentDao()
    private fun now() = clock.now().toEpochMilli()

    override fun observeFixedAppointments(): Flow<List<FixedAppointment>> = dao.observeAll().map { l -> l.map { it.toDomain() } }

    override fun observeExceptions(from: LocalDate, to: LocalDate): Flow<List<AppointmentException>> =
        dao.observeExceptions(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun upsertException(exception: AppointmentException) {
        val n = now()
        dao.replaceException(
            AppointmentExceptionEntity(
                exception.id, exception.appointmentId, exception.date.toString(), exception.kind.name, exception.newDate?.toString(),
                exception.newStartMin, exception.newEndMin, exception.reason, n, n,
            ),
        )
    }

    override suspend fun deleteException(appointmentId: String, date: LocalDate) = dao.deleteException(appointmentId, date.toString())

    override suspend fun saveAppointment(appointment: FixedAppointment) {
        val existing = dao.get(appointment.id)
        dao.upsert(appointment.toEntity(existing?.sortOrder ?: 100, existing?.createdAt ?: now(), now()))
    }

    override suspend fun deleteAppointment(id: String) = dao.delete(id)
}

/** /PF4250/ */
@Singleton
class ReminderConfigRepositoryImpl @Inject constructor(db: TrainingDatabase, private val clock: AppClock) : ReminderConfigRepository {
    private val dao = db.reminderConfigDao()
    private fun now() = clock.now().toEpochMilli()
    override fun observeWindows() = dao.observeWindows().map { l -> l.map { it.toDomain() } }
    override fun observeQuietPeriods() = dao.observeQuiet().map { l -> l.map { it.toDomain() } }
    override suspend fun saveWindow(window: ReminderWindow) = dao.upsertWindow(
        ReminderWindowEntity(window.id, window.dayScope.name, window.startMin, window.endMin, window.label, window.sortOrder, now(), now()),
    )
    override suspend fun deleteWindow(id: String) = dao.deleteWindow(id)
    override suspend fun saveQuietPeriod(period: QuietPeriod) = dao.upsertQuiet(
        QuietPeriodEntity(period.id, period.kind.name, period.daysMask, period.startMin, period.endMin, period.label, now(), now()),
    )
    override suspend fun deleteQuietPeriod(id: String) = dao.deleteQuiet(id)
}

/** /PF4370/ */
@Singleton
class ReminderLogRepositoryImpl @Inject constructor(db: TrainingDatabase) : ReminderLogRepository {
    private val dao = db.reminderLogDao()
    override suspend fun insert(entry: ReminderLogEntry) = dao.insert(
        ReminderLogEntity(
            entry.id, entry.kind.name, entry.plannedAt.toEpochMilli(), entry.firedAt.toEpochMilli(),
            entry.exerciseIds.joinToString(",").ifEmpty { null }, entry.action?.name, entry.actionAt?.toEpochMilli(),
        ),
    )
    override suspend fun setAction(id: String, action: ReminderAction, at: Instant) = dao.setAction(id, action.name, at.toEpochMilli())
    override fun observeSince(from: Instant) = dao.observeSince(from.toEpochMilli()).map { l -> l.map { it.toDomain() } }
    override suspend fun since(from: Instant) = dao.since(from.toEpochMilli()).map { it.toDomain() }
}

/** /PF5330/ Sperr-Sicht auf Fremdeinheiten (Tabelle wird ab M5 befüllt). */
@Singleton
class ActivityBlockRepositoryImpl @Inject constructor(db: TrainingDatabase) : ActivityBlockRepository {
    private val dao = db.activityBlockDao()
    override fun observeBlocks(date: LocalDate): Flow<List<ActivityBlock>> =
        dao.observe(date.minusDays(1).toString(), date.toString()).map { l ->
            l.map { ActivityBlock(it.startAt?.toInstant(), it.durationMin, enumOr(it.status, ActivityStatus.PLANNED), it.bufferBeforeMin, it.bufferAfterMin, it.typicalDurationMin) }
        }
}

// ------------------------------------------------------------------------------------------- Mapper M4
private fun ShockWithSets.toDomain() = ShockSession(
    session.id, session.date.toDate(), session.exerciseId, session.stageId, session.easing, session.setsPlanned, session.repsTarget,
    session.restS, session.startedAt.toInstant(), session.endedAt?.toInstant(), session.zoneId, enumOr(session.status, SessionStatus.RUNNING),
    sets.sortedBy { it.idx }.map { ShockSet(it.id, it.sessionId, it.idx, it.reps, enumOr(it.endedBy, ShockSetEnd.MANUAL), it.restActualS, it.completedAt.toInstant()) },
)

private fun LadderSessionFull.toDomain() = LadderSession(
    session.id, session.date.toDate(), session.startedAt.toInstant(), session.endedAt?.toInstant(), session.zoneId,
    enumOr(session.orderMode, LadderOrder.ALTERNATE), enumOr(session.status, SessionStatus.RUNNING), session.rir,
    movements.map { mw ->
        val m = mw.movement
        LadderMovement(
            m.id, m.sessionId, enumOr(m.movement, Movement.PUSH), m.exerciseId, m.stageId, m.pullVariant?.let { enumOr(it, PullVariant.ROW) },
            m.topRungPlanned, m.laddersPlanned,
            mw.ladders.map { lw ->
                Ladder(
                    lw.ladder.id, lw.ladder.movementId, lw.ladder.ladderIndex, lw.ladder.topRungTarget, enumOr(lw.ladder.status, LadderStatus.OPEN),
                    lw.rungs.sortedBy { it.rung }.map { LadderRung(it.id, it.ladderId, it.rung, it.repsTarget, it.repsDone, it.completedAt.toInstant()) },
                )
            }.sortedBy { it.ladderIndex },
            mw.reductions.map { LadderReduction(it.id, it.movementId, it.ladderIndex, it.atRung, it.oldTop, it.newTop, it.appliedToRest, it.createdAt.toInstant()) },
        )
    },
)

private fun DensityWithSets.toDomain() = DensityBlock(
    block.id, block.date.toDate(), block.exerciseId, block.stageId, block.setSize, block.perSide, block.durationPlannedS, block.durationActualS,
    block.startedAt?.toInstant(), block.endedAt?.toInstant(), block.zoneId, enumOr(block.status, SessionStatus.RUNNING), block.tempoEnabled,
    block.validSets, block.prevBlockId, block.prevValidSets, block.rir,
    sets.sortedBy { it.idx }.map { DensitySet(it.id, it.blockId, it.idx, it.elapsedMs, it.at.toInstant(), it.counts, it.afterEnd) },
)

private fun BssWithSets.toDomain() = BssSession(
    session.id, session.date.toDate(), session.stageId, session.setsPlanned, session.repsTarget, session.rir,
    enumOr(session.status, SessionStatus.RUNNING), session.startedAt.toInstant(), session.endedAt?.toInstant(),
    sets.sortedBy { it.idx }.map { BssSet(it.id, it.sessionId, enumOr(it.side, Side.LEFT), it.idx, it.reps, it.completedAt.toInstant()) },
)

/** /PF4180/–/PF4220/ */
@Singleton
class SessionRepositoryImpl @Inject constructor(private val db: TrainingDatabase, private val clock: AppClock) : SessionRepository {
    private val dao = db.sessionDao()
    private fun now() = clock.now().toEpochMilli()

    override fun observeShock(date: LocalDate) = dao.observeShock(date.toString()).map { l -> l.map { it.toDomain() } }
    override fun observeShockBetween(from: LocalDate, to: LocalDate) =
        dao.observeShockBetween(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun saveShockSession(s: ShockSession) = dao.upsertShock(
        ShockSessionEntity(
            s.id, s.date.toString(), s.exerciseId, s.stageId, s.easing, s.setsPlanned, s.repsTarget, s.restS, s.startedAt.toEpochMilli(),
            s.endedAt?.toEpochMilli(), s.zoneId, s.status.name, s.startedAt.toEpochMilli(), now(),
        ),
    )

    override suspend fun addShockSet(s: ShockSet) =
        dao.insertShockSet(ShockSetEntity(s.id, s.sessionId, s.idx, s.reps, s.endedBy.name, s.restActualS, s.completedAt.toEpochMilli()))

    override fun observeLadder(date: LocalDate) = dao.observeLadder(date.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun latestCompletedLadderBefore(before: LocalDate) = dao.latestCompletedLadderBefore(before.toString())?.toDomain()

    override suspend fun createLadderSession(s: LadderSession) {
        val n = now()
        dao.createLadderSession(
            LadderSessionEntity(s.id, s.date.toString(), s.startedAt.toEpochMilli(), s.endedAt?.toEpochMilli(), s.zoneId, s.orderMode.name, s.status.name, s.rir, n, n),
            s.movements.map { LadderMovementEntity(it.id, s.id, it.movement.name, it.exerciseId, it.stageId, it.pullVariant?.name, it.topRungPlanned, it.laddersPlanned) },
            s.movements.flatMap { m -> m.ladders.map { LadderEntity(it.id, m.id, it.ladderIndex, it.topRungTarget, it.status.name) } },
        )
    }

    override suspend fun updateLadderSession(id: String, status: SessionStatus, endedAt: Instant?, rir: Int?) =
        dao.updateLadderSession(id, status.name, endedAt?.toEpochMilli(), rir, now())

    override suspend fun updateLadder(l: Ladder) = dao.upsertLadder(LadderEntity(l.id, l.movementId, l.ladderIndex, l.topRungTarget, l.status.name))

    override suspend fun addRung(r: LadderRung) =
        dao.insertRung(LadderRungEntity(r.id, r.ladderId, r.rung, r.repsTarget, r.repsDone, r.completedAt.toEpochMilli()))

    override suspend fun addReduction(r: LadderReduction) = dao.insertReduction(
        LadderReductionEntity(r.id, r.movementId, r.ladderIndex, r.atRung, r.oldTop, r.newTop, r.appliedToRest, r.createdAt.toEpochMilli()),
    )

    override fun observeDensity(date: LocalDate) = dao.observeDensity(date.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun latestCompletedDensityBefore(exerciseId: String, before: LocalDate) =
        dao.latestCompletedDensityBefore(exerciseId, before.toString())?.toDomain()

    override suspend fun saveDensityBlock(b: DensityBlock) = dao.upsertDensity(
        DensityBlockEntity(
            b.id, b.date.toString(), b.exerciseId, b.stageId, b.setSize, b.perSide, b.durationPlannedS, b.durationActualS,
            b.startedAt?.toEpochMilli(), b.endedAt?.toEpochMilli(), b.zoneId, b.status.name, b.tempoEnabled, b.validSets,
            b.prevBlockId, b.prevValidSets, b.rir, b.startedAt?.toEpochMilli() ?: now(), now(),
        ),
    )

    override suspend fun addDensitySet(s: DensitySet) =
        dao.insertDensitySet(DensitySetEntity(s.id, s.blockId, s.idx, s.elapsedMs, s.at.toEpochMilli(), s.counts, s.afterEnd))

    override suspend fun setDensitySetCounts(id: String, counts: Boolean) = dao.setDensityCounts(id, counts)
    override suspend fun deleteDensitySet(id: String) = dao.deleteDensitySet(id)

    override fun observeBss(date: LocalDate) = dao.observeBss(date.toString()).map { l -> l.map { it.toDomain() } }

    override fun observeLadderBetween(from: LocalDate, to: LocalDate) =
        dao.observeLadderBetween(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }
    override fun observeDensityBetween(from: LocalDate, to: LocalDate) =
        dao.observeDensityBetween(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }
    override fun observeBssBetween(from: LocalDate, to: LocalDate) =
        dao.observeBssBetween(from.toString(), to.toString()).map { l -> l.map { it.toDomain() } }

    override suspend fun saveBssSession(s: BssSession) = dao.upsertBss(
        BssSessionEntity(
            s.id, s.date.toString(), s.stageId, s.setsPlanned, s.repsTarget, s.rir, s.status.name, s.startedAt.toEpochMilli(),
            s.endedAt?.toEpochMilli(), s.startedAt.toEpochMilli(), now(),
        ),
    )

    override suspend fun addBssSet(s: BssSet) = dao.insertBssSet(BssSetEntity(s.id, s.sessionId, s.side.name, s.idx, s.reps, s.completedAt.toEpochMilli()))
    override suspend fun deleteBssSet(id: String) = dao.deleteBssSet(id)

    override fun observeSetLogs(from: LocalDate, to: LocalDate) = dao.observeSetLogs(from.toString(), to.toString()).map { l ->
        l.map { de.martin.trainingsplan.domain.model.SetLog(it.id, LocalDate.parse(it.date), it.itemKey, it.exerciseId, it.idx, it.reps, it.completedAt.toInstant()) }
    }
    override suspend fun addSetLog(s: de.martin.trainingsplan.domain.model.SetLog) = dao.insertSetLog(
        de.martin.trainingsplan.data.db.entity.SetLogEntity(s.id, s.date.toString(), s.itemKey, s.exerciseId, s.idx, s.reps, s.completedAt.toEpochMilli()),
    )
    override suspend fun deleteSetLog(id: String) = dao.deleteSetLog(id)

    override suspend fun addSessionRir(date: LocalDate, at: Instant, rir: Int, ref: AssessmentRef, refId: String) {
        val n = now()
        dao.insertAssessment(
            SelfAssessmentEntity(Ids.newId(), date.toString(), at.toEpochMilli(), "AFTER_SESSION", null, null, null, rir, ref.name, refId, null, n, n),
        )
    }
}

/** /PF5040/ /PF5530/ */
@Singleton
class TrainingHistoryRepositoryImpl @Inject constructor(db: TrainingDatabase) : TrainingHistoryRepository {
    private val dao = db.sessionDao()
    override fun observeLastShockDates() = dao.observeLastShockDates().map { l -> l.associate { it.exercise_id to it.date.toDate() } }
    override fun observeLastDensityDates() = dao.observeLastDensityDates().map { l -> l.associate { it.exercise_id to it.date.toDate() } }
    override fun observeActiveDates() = dao.observeActiveDates().map { l -> l.mapNotNull { runCatching { it.toDate() }.getOrNull() }.toSet() }
}

/** /PF4360/ */
@Singleton
class TimerStateRepositoryImpl @Inject constructor(private val db: TrainingDatabase) : TimerStateRepository {
    private val dao = db.timerStateDao()
    private fun TimerStateEntity.toDomain() = TimerState(
        id, enumOr(kind, TimerKind.DENSITY), refId, startedAt.toInstant(), startedElapsed, bootCount, durationMs, endsAt?.toInstant(),
        pausedElapsed, pausedTotalMs, enumOr(state, TimerRunState.CANCELLED),
    )
    override fun observeAll() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun all() = dao.all().map { it.toDomain() }
    override suspend fun save(state: TimerState) = dao.replace(
        TimerStateEntity(
            state.id, state.kind.name, state.refId, state.startedAt.toEpochMilli(), state.startedElapsed, state.bootCount, state.durationMs,
            state.endsAt?.toEpochMilli(), state.pausedElapsed, state.pausedTotalMs, state.state.name,
        ),
    )
    override suspend fun delete(kind: TimerKind) = dao.deleteKind(kind.name)
}
