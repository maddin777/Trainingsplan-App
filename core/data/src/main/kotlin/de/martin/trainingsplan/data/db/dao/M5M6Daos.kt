package de.martin.trainingsplan.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import de.martin.trainingsplan.data.db.entity.ActivityEntryEntity
import de.martin.trainingsplan.data.db.entity.ActivityTemplateEntity
import de.martin.trainingsplan.data.db.entity.SelfAssessmentEntity
import de.martin.trainingsplan.data.db.entity.WarningEventEntity
import de.martin.trainingsplan.data.db.entity.WeekReviewEntity
import kotlinx.coroutines.flow.Flow

/** /PF4310/ /PF4320/ Aktivitätsarten und Fremdeinheiten (M5). */
@Dao
interface ActivityDao {
    @Query("SELECT * FROM activity_template ORDER BY sort_order, name")
    fun observeTemplates(): Flow<List<ActivityTemplateEntity>>

    @Query("SELECT * FROM activity_template WHERE id = :id")
    suspend fun getTemplate(id: String): ActivityTemplateEntity?

    @Upsert
    suspend fun upsertTemplate(t: ActivityTemplateEntity)

    @Query("SELECT COUNT(*) FROM activity_entry WHERE template_id = :id")
    suspend fun countEntries(id: String): Int

    @Query("DELETE FROM activity_template WHERE id = :id")
    suspend fun deleteTemplate(id: String)

    @Query("UPDATE activity_template SET active = 0, updated_at = :now WHERE id = :id")
    suspend fun deactivateTemplate(id: String, now: Long)

    @Transaction
    suspend fun deleteOrDeactivate(id: String, now: Long): Boolean {
        if (countEntries(id) > 0) {
            deactivateTemplate(id, now)
            return false
        }
        deleteTemplate(id)
        return true
    }

    @Query("SELECT * FROM activity_entry WHERE date BETWEEN :from AND :to ORDER BY date, start_at, created_at")
    fun observeEntries(from: String, to: String): Flow<List<ActivityEntryEntity>>

    @Query("SELECT * FROM activity_entry WHERE date >= :from")
    suspend fun entriesFrom(from: String): List<ActivityEntryEntity>

    @Query("SELECT * FROM activity_entry WHERE id = :id")
    suspend fun getEntry(id: String): ActivityEntryEntity?

    @Query("SELECT * FROM activity_entry ORDER BY created_at DESC LIMIT 1")
    suspend fun latestEntry(): ActivityEntryEntity?

    @Upsert
    suspend fun upsertEntry(e: ActivityEntryEntity)

    @Query("DELETE FROM activity_entry WHERE id = :id")
    suspend fun deleteEntry(id: String)
}

/** /PF4230/ */
@Dao
interface WarningDao {
    @Query("SELECT * FROM warning_event WHERE date BETWEEN :from AND :to ORDER BY date")
    fun observe(from: String, to: String): Flow<List<WarningEventEntity>>

    @Query("SELECT * FROM warning_event WHERE date BETWEEN :from AND :to")
    suspend fun between(from: String, to: String): List<WarningEventEntity>

    @Insert
    suspend fun insert(e: WarningEventEntity)

    @Query("UPDATE warning_event SET status = :status, resolved_at = :resolvedAt, updated_at = :now WHERE id = :id")
    suspend fun setStatus(id: String, status: String, resolvedAt: Long?, now: Long)
}

/** /PF4220/ */
@Dao
interface AssessmentDao {
    @Query("SELECT * FROM self_assessment WHERE date BETWEEN :from AND :to ORDER BY recorded_at")
    fun observe(from: String, to: String): Flow<List<SelfAssessmentEntity>>

    @Insert
    suspend fun insert(a: SelfAssessmentEntity)

    @Query("SELECT * FROM week_review WHERE week_start = :weekStart")
    fun observeReview(weekStart: String): Flow<WeekReviewEntity?>

    @Upsert
    suspend fun upsertReview(r: WeekReviewEntity)
}
