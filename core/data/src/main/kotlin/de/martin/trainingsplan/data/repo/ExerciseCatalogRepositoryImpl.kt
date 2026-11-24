package de.martin.trainingsplan.data.repo

import de.martin.trainingsplan.data.db.TrainingDatabase
import de.martin.trainingsplan.data.db.entity.ExerciseEntity
import de.martin.trainingsplan.data.db.entity.ExerciseStageEntity
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ExerciseCatalogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF5580/ /PF7750/ Eigene Übungen/Stufen. Protokollbezüge werden generisch gezählt: jede Spalte einer anderen
 * Tabelle, deren Name auf `exercise_id` (Übung) bzw. `stage_id` (Stufe) endet – deckt Sätze, Max-Tests und
 * -Anforderungen, Einheiten, Stufenwechsel, Wochenplan und Tagesanpassungen ab, auch künftige Tabellen.
 */
@Singleton
class ExerciseCatalogRepositoryImpl @Inject constructor(
    private val db: TrainingDatabase,
    private val clock: AppClock,
) : ExerciseCatalogRepository {
    private val dao = db.exerciseDao()
    private fun now() = clock.now().toEpochMilli()

    override suspend fun insertExercise(exercise: Exercise, firstStage: ExerciseStage) {
        val t = now()
        dao.insertExerciseWithStage(
            ExerciseEntity(
                exercise.id, exercise.builtinKey, exercise.name, exercise.movement.name, exercise.currentStageId, exercise.active,
                exercise.gtgCapable, exercise.gtgEnabled, exercise.densityCapable, exercise.setSizeOverride, null,
                exercise.sortOrder, exercise.isBuiltin, t, t,
            ),
            firstStage.toEntity(t),
        )
    }

    override suspend fun updateExercise(exercise: Exercise) {
        val e = dao.getExercise(exercise.id) ?: return
        dao.updateExerciseRow(
            e.copy(
                name = exercise.name, movement = exercise.movement.name, currentStageId = exercise.currentStageId,
                active = exercise.active, gtgCapable = exercise.gtgCapable, gtgEnabled = exercise.gtgEnabled,
                densityCapable = exercise.densityCapable, sortOrder = exercise.sortOrder, updatedAt = now(),
            ),
        )
    }

    override suspend fun insertStage(stage: ExerciseStage) = dao.insertStageRow(stage.toEntity(now()))

    override suspend fun updateStage(stage: ExerciseStage) {
        val e = dao.getStage(stage.id) ?: return
        dao.updateStageRow(
            e.copy(
                name = stage.name, shortDescription = stage.shortDescription, techniqueNotes = stage.techniqueNotes,
                unilateral = stage.unilateral, active = stage.active, updatedAt = now(),
            ),
        )
    }

    override suspend fun reorderStages(exerciseId: String, orderedIds: List<String>) = dao.reorderStages(orderedIds, now())

    override suspend fun deleteExercise(id: String) = dao.deleteExerciseWithStages(id)

    override suspend fun deleteStage(id: String) = dao.deleteStageRow(id)

    override suspend fun exerciseReferences(id: String): Int = countReferences(id, "exercise_id")

    override suspend fun stageReferences(id: String): Int = countReferences(id, "stage_id")

    private suspend fun countReferences(id: String, suffix: String): Int = withContext(Dispatchers.IO) {
        val sql = db.openHelper.readableDatabase
        val tables = sql.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }.filter { it !in EXCLUDED && !it.startsWith("sqlite_") }
        var total = 0
        for (t in tables) {
            val cols = sql.query("PRAGMA table_info(`$t`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                buildList { while (c.moveToNext()) add(c.getString(nameIdx)) }
            }.filter { it.endsWith(suffix) }
            for (col in cols) {
                total += sql.query("SELECT COUNT(*) FROM `$t` WHERE `$col` = ?", arrayOf<Any?>(id)).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
            }
        }
        total
    }

    private fun ExerciseStage.toEntity(t: Long) = ExerciseStageEntity(
        id, exerciseId, orderIndex, name, shortDescription, techniqueNotes, unilateral, builtinKey, active, t, t,
    )

    companion object {
        /** Eigene Stammdaten (Stufen der Übung, aktuelle Stufe) sind keine Protokollbezüge. */
        private val EXCLUDED = setOf("exercise", "exercise_stage", "room_master_table", "android_metadata")
    }
}
