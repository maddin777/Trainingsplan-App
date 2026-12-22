package de.martin.trainingsplan.data.db.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import de.martin.trainingsplan.data.db.entity.BssSessionEntity
import de.martin.trainingsplan.data.db.entity.BssSetEntity
import de.martin.trainingsplan.data.db.entity.SetLogEntity
import de.martin.trainingsplan.data.db.entity.DensityBlockEntity
import de.martin.trainingsplan.data.db.entity.DensitySetEntity
import de.martin.trainingsplan.data.db.entity.LadderEntity
import de.martin.trainingsplan.data.db.entity.LadderMovementEntity
import de.martin.trainingsplan.data.db.entity.LadderReductionEntity
import de.martin.trainingsplan.data.db.entity.LadderRungEntity
import de.martin.trainingsplan.data.db.entity.LadderSessionEntity
import de.martin.trainingsplan.data.db.entity.SelfAssessmentEntity
import de.martin.trainingsplan.data.db.entity.ShockSessionEntity
import de.martin.trainingsplan.data.db.entity.ShockSetEntity
import de.martin.trainingsplan.data.db.entity.TimerStateEntity
import kotlinx.coroutines.flow.Flow

data class ShockWithSets(
    @Embedded val session: ShockSessionEntity,
    @Relation(parentColumn = "id", entityColumn = "session_id") val sets: List<ShockSetEntity>,
)

data class LadderWithRungs(
    @Embedded val ladder: LadderEntity,
    @Relation(parentColumn = "id", entityColumn = "ladder_id") val rungs: List<LadderRungEntity>,
)

data class MovementWithLadders(
    @Embedded val movement: LadderMovementEntity,
    @Relation(entity = LadderEntity::class, parentColumn = "id", entityColumn = "movement_id") val ladders: List<LadderWithRungs>,
    @Relation(parentColumn = "id", entityColumn = "movement_id") val reductions: List<LadderReductionEntity>,
)

data class LadderSessionFull(
    @Embedded val session: LadderSessionEntity,
    @Relation(entity = LadderMovementEntity::class, parentColumn = "id", entityColumn = "session_id") val movements: List<MovementWithLadders>,
)

data class DensityWithSets(
    @Embedded val block: DensityBlockEntity,
    @Relation(parentColumn = "id", entityColumn = "block_id") val sets: List<DensitySetEntity>,
)

data class BssWithSets(
    @Embedded val session: BssSessionEntity,
    @Relation(parentColumn = "id", entityColumn = "session_id") val sets: List<BssSetEntity>,
)

data class ExerciseDate(val exercise_id: String, val date: String)

/** /PF4180/–/PF4220/ Geführte Einheiten (M4). */
@Dao
interface SessionDao {
    // ---- Schock
    @Transaction
    @Query("SELECT * FROM shock_session WHERE date = :date ORDER BY started_at DESC")
    fun observeShock(date: String): Flow<List<ShockWithSets>>

    @Transaction
    @Query("SELECT * FROM shock_session WHERE date BETWEEN :from AND :to ORDER BY started_at DESC")
    fun observeShockBetween(from: String, to: String): Flow<List<ShockWithSets>>

    @Upsert suspend fun upsertShock(s: ShockSessionEntity)
    @Insert suspend fun insertShockSet(s: ShockSetEntity)

    // ---- Leitern
    @Transaction
    @Query("SELECT * FROM ladder_session WHERE date = :date ORDER BY started_at DESC")
    fun observeLadder(date: String): Flow<List<LadderSessionFull>>

    @Transaction
    @Query("SELECT * FROM ladder_session WHERE status = 'COMPLETED' AND date < :before ORDER BY date DESC, started_at DESC LIMIT 1")
    suspend fun latestCompletedLadderBefore(before: String): LadderSessionFull?

    @Insert suspend fun insertLadderSession(s: LadderSessionEntity)
    @Insert suspend fun insertMovements(m: List<LadderMovementEntity>)
    @Insert suspend fun insertLadders(l: List<LadderEntity>)

    @Transaction
    suspend fun createLadderSession(s: LadderSessionEntity, m: List<LadderMovementEntity>, l: List<LadderEntity>) {
        insertLadderSession(s)
        insertMovements(m)
        insertLadders(l)
    }

    @Query("UPDATE ladder_session SET status = :status, ended_at = :endedAt, rir = :rir, updated_at = :now WHERE id = :id")
    suspend fun updateLadderSession(id: String, status: String, endedAt: Long?, rir: Int?, now: Long)

    @Upsert suspend fun upsertLadder(l: LadderEntity)
    @Insert suspend fun insertRung(r: LadderRungEntity)
    @Insert suspend fun insertReduction(r: LadderReductionEntity)

    // ---- Dichteblock
    @Transaction
    @Query("SELECT * FROM density_block WHERE date = :date ORDER BY created_at DESC")
    fun observeDensity(date: String): Flow<List<DensityWithSets>>

    @Transaction
    @Query("SELECT * FROM density_block WHERE status = 'COMPLETED' AND exercise_id = :exerciseId AND date < :before ORDER BY date DESC, ended_at DESC LIMIT 1")
    suspend fun latestCompletedDensityBefore(exerciseId: String, before: String): DensityWithSets?

    @Upsert suspend fun upsertDensity(b: DensityBlockEntity)
    @Insert suspend fun insertDensitySet(s: DensitySetEntity)

    @Query("UPDATE density_set SET counts = :counts WHERE id = :id")
    suspend fun setDensityCounts(id: String, counts: Boolean)

    @Query("DELETE FROM density_set WHERE id = :id")
    suspend fun deleteDensitySet(id: String)

    // ---- BSS
    @Transaction
    @Query("SELECT * FROM bss_session WHERE date = :date ORDER BY started_at DESC")
    fun observeBss(date: String): Flow<List<BssWithSets>>

    // ---- Verlauf (M6): Zeiträume
    @Transaction
    @Query("SELECT * FROM ladder_session WHERE date BETWEEN :from AND :to ORDER BY started_at")
    fun observeLadderBetween(from: String, to: String): Flow<List<LadderSessionFull>>

    @Transaction
    @Query("SELECT * FROM density_block WHERE date BETWEEN :from AND :to ORDER BY created_at")
    fun observeDensityBetween(from: String, to: String): Flow<List<DensityWithSets>>

    @Transaction
    @Query("SELECT * FROM bss_session WHERE date BETWEEN :from AND :to ORDER BY started_at")
    fun observeBssBetween(from: String, to: String): Flow<List<BssWithSets>>

    @Upsert suspend fun upsertBss(s: BssSessionEntity)
    @Insert suspend fun insertBssSet(s: BssSetEntity)

    @Query("DELETE FROM bss_set WHERE id = :id")
    suspend fun deleteBssSet(id: String)

    // ---- Freie Satzblöcke
    @Query("SELECT * FROM set_log WHERE date BETWEEN :from AND :to ORDER BY completed_at")
    fun observeSetLogs(from: String, to: String): Flow<List<SetLogEntity>>

    @Insert suspend fun insertSetLog(s: SetLogEntity)

    @Query("DELETE FROM set_log WHERE id = :id")
    suspend fun deleteSetLog(id: String)

    // ---- Selbsteinschätzung
    @Insert suspend fun insertAssessment(a: SelfAssessmentEntity)

    // ---- Verlauf (/PF5040/, /PF5530/)
    @Query("SELECT s.exercise_id, MAX(s.date) AS date FROM shock_session s WHERE EXISTS (SELECT 1 FROM shock_set x WHERE x.session_id = s.id) GROUP BY s.exercise_id")
    fun observeLastShockDates(): Flow<List<ExerciseDate>>

    @Query("SELECT b.exercise_id, MAX(b.date) AS date FROM density_block b WHERE EXISTS (SELECT 1 FROM density_set x WHERE x.block_id = b.id) GROUP BY b.exercise_id")
    fun observeLastDensityDates(): Flow<List<ExerciseDate>>

    @Query(
        "SELECT date FROM gtg_set UNION SELECT date FROM day_item_status WHERE status = 'DONE' " +
            "UNION SELECT date FROM shock_session WHERE status = 'COMPLETED' UNION SELECT date FROM ladder_session WHERE status = 'COMPLETED' " +
            "UNION SELECT date FROM density_block WHERE status = 'COMPLETED' UNION SELECT date FROM bss_session WHERE status = 'COMPLETED'",
    )
    fun observeActiveDates(): Flow<List<String>>
}

/** /PF4360/ */
@Dao
interface TimerStateDao {
    @Query("SELECT * FROM timer_state")
    fun observeAll(): Flow<List<TimerStateEntity>>

    @Query("SELECT * FROM timer_state")
    suspend fun all(): List<TimerStateEntity>

    @Query("DELETE FROM timer_state WHERE kind = :kind")
    suspend fun deleteKind(kind: String)

    @Insert
    suspend fun insert(t: TimerStateEntity)

    /** Höchstens eine Zeile je Art (UQ kind). */
    @Transaction
    suspend fun replace(t: TimerStateEntity) {
        deleteKind(t.kind)
        insert(t)
    }
}
