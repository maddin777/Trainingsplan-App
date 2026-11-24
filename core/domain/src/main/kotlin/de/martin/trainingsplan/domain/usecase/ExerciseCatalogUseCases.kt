package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ExerciseStage
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.ProgressionReason
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * /PF5580/ /PF7750/ Schreibzugriff für eigene Übungen/Stufen (Bearbeiten-Modus der Übungsbibliothek).
 * Stufen-Reihenfolge (`order_index`) ist je Übung eindeutig → [reorderStages] schreibt alle Indizes in einer Transaktion.
 */
interface ExerciseCatalogRepository {
    suspend fun insertExercise(exercise: Exercise, firstStage: ExerciseStage)
    suspend fun updateExercise(exercise: Exercise)
    suspend fun insertStage(stage: ExerciseStage)
    suspend fun updateStage(stage: ExerciseStage)
    /** Neue Reihenfolge der Stufen einer Übung (IDs in Zielreihenfolge, 0 = leichteste). */
    suspend fun reorderStages(exerciseId: String, orderedIds: List<String>)
    /** Löscht die Übung samt ihrer Stufen (nur ohne Protokollbezug, siehe [exerciseReferences]). */
    suspend fun deleteExercise(id: String)
    suspend fun deleteStage(id: String)
    /** Anzahl Zeilen anderer Tabellen (Protokolle, Wochenplan, Anpassungen …), die auf die Übung verweisen. */
    suspend fun exerciseReferences(id: String): Int
    /** Anzahl Zeilen anderer Tabellen, die auf die Stufe verweisen (ohne `exercise.current_stage_id`). */
    suspend fun stageReferences(id: String): Int
}

/** Ergebnis einer Bearbeitung; [error] ist ein fester Fehlercode (Text in der UI-Schicht). */
data class CatalogResult(val error: CatalogError? = null, val id: String? = null, val deactivatedInstead: Boolean = false) {
    val ok: Boolean get() = error == null
}

enum class CatalogError { NAME_EMPTY, NAME_TOO_LONG, NAME_DUPLICATE, NOT_FOUND, BUILTIN_NOT_DELETABLE, LAST_ACTIVE_STAGE }

/**
 * Regeln /PF5580/: Name 1–40 Zeichen, eindeutig je Bewegung (Groß-/Kleinschreibung egal, Vergleich über den
 * angezeigten Namen – eingebaute Namen stehen als `res:`-Schlüssel in der DB, daher übergibt die UI [resolve]).
 * Eingebaute Einträge: umbenennen und deaktivieren, nie löschen. Eigene Einträge: löschen nur ohne Protokollbezug,
 * sonst deaktivieren (/PF4040/). Sortieren über „nach oben/unten" (Abweichung: kein Ziehen & Ablegen).
 */
class ExerciseCatalogUseCase @Inject constructor(
    private val exercises: ExerciseRepository,
    private val catalog: ExerciseCatalogRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    companion object {
        const val MAX_NAME = 40

        fun validateName(name: String): CatalogError? {
            val n = name.trim()
            return when {
                n.isEmpty() -> CatalogError.NAME_EMPTY
                n.length > MAX_NAME -> CatalogError.NAME_TOO_LONG
                else -> null
            }
        }
    }

    private suspend fun duplicateExercise(name: String, movement: Movement, exceptId: String?, resolve: (String) -> String): Boolean =
        exercises.observeExercises().first().any {
            it.id != exceptId && it.movement == movement && resolve(it.name).trim().equals(name.trim(), ignoreCase = true)
        }

    private fun duplicateStage(name: String, stages: List<ExerciseStage>, exceptId: String?, resolve: (String) -> String): Boolean =
        stages.any { it.id != exceptId && resolve(it.name).trim().equals(name.trim(), ignoreCase = true) }

    /** Neue Übung mit erster Stufe (wird aktuelle Stufe, damit Abhaken/Max-Test sofort funktionieren). */
    suspend fun createExercise(
        name: String,
        movement: Movement,
        firstStageName: String,
        gtgCapable: Boolean,
        resolve: (String) -> String = { it },
    ): CatalogResult {
        validateName(name)?.let { return CatalogResult(it) }
        validateName(firstStageName)?.let { return CatalogResult(it) }
        if (duplicateExercise(name, movement, null, resolve)) return CatalogResult(CatalogError.NAME_DUPLICATE)
        val all = exercises.observeExercises().first()
        val id = "ex-u-" + Ids.newId()
        val stageId = "st-u-" + Ids.newId()
        val ex = Exercise(
            id = id, builtinKey = null, name = name.trim(), movement = movement, currentStageId = stageId, active = true,
            gtgCapable = gtgCapable, gtgEnabled = gtgCapable, densityCapable = false, setSizeOverride = null,
            sortOrder = (all.maxOfOrNull { it.sortOrder } ?: 0) + 10, isBuiltin = false,
        )
        val stage = ExerciseStage(stageId, id, 0, firstStageName.trim(), "", "", false, null, true)
        catalog.insertExercise(ex, stage)
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = id)
    }

    suspend fun renameExercise(id: String, name: String, resolve: (String) -> String = { it }): CatalogResult {
        val ex = exercises.getExercise(id) ?: return CatalogResult(CatalogError.NOT_FOUND)
        validateName(name)?.let { return CatalogResult(it) }
        if (duplicateExercise(name, ex.movement, id, resolve)) return CatalogResult(CatalogError.NAME_DUPLICATE)
        catalog.updateExercise(ex.copy(name = name.trim()))
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = id)
    }

    suspend fun setExerciseActive(id: String, active: Boolean): CatalogResult {
        val ex = exercises.getExercise(id) ?: return CatalogResult(CatalogError.NOT_FOUND)
        catalog.updateExercise(ex.copy(active = active))
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = id)
    }

    /** Tauscht die Sortierposition mit dem Nachbarn derselben Bewegung. */
    suspend fun moveExercise(id: String, up: Boolean): CatalogResult {
        val ex = exercises.getExercise(id) ?: return CatalogResult(CatalogError.NOT_FOUND)
        val list = exercises.observeExercises().first().filter { it.movement == ex.movement }.sortedWith(compareBy({ it.sortOrder }, { it.id }))
        val i = list.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (j !in list.indices) return CatalogResult(id = id)
        val other = list[j]
        // Gleiche sortOrder (z. B. Import) sauber auseinanderziehen.
        val (a, b) = if (ex.sortOrder == other.sortOrder) {
            if (up) other.sortOrder - 1 to other.sortOrder else other.sortOrder + 1 to other.sortOrder
        } else other.sortOrder to ex.sortOrder
        catalog.updateExercise(ex.copy(sortOrder = a))
        catalog.updateExercise(other.copy(sortOrder = b))
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = id)
    }

    /** Löschen nur für eigene Übungen ohne Protokollbezug; sonst wird deaktiviert (`deactivatedInstead`). */
    suspend fun deleteExercise(id: String): CatalogResult {
        val ex = exercises.getExercise(id) ?: return CatalogResult(CatalogError.NOT_FOUND)
        if (ex.isBuiltin) return CatalogResult(CatalogError.BUILTIN_NOT_DELETABLE)
        if (catalog.exerciseReferences(id) > 0) {
            catalog.updateExercise(ex.copy(active = false))
            bus.emit(DomainEvent.ExercisesChanged)
            return CatalogResult(id = id, deactivatedInstead = true)
        }
        catalog.deleteExercise(id)
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = id)
    }

    // ------------------------------------------------------------------ Stufen

    /** Neue Stufe am Ende (schwerste) der Leiter. */
    suspend fun addStage(exerciseId: String, name: String, unilateral: Boolean = false, resolve: (String) -> String = { it }): CatalogResult {
        exercises.getExercise(exerciseId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        validateName(name)?.let { return CatalogResult(it) }
        val stages = exercises.getStages(exerciseId)
        if (duplicateStage(name, stages, null, resolve)) return CatalogResult(CatalogError.NAME_DUPLICATE)
        val id = "st-u-" + Ids.newId()
        catalog.insertStage(ExerciseStage(id, exerciseId, (stages.maxOfOrNull { it.orderIndex } ?: -1) + 1, name.trim(), "", "", unilateral, null, true))
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = id)
    }

    suspend fun renameStage(stageId: String, name: String, resolve: (String) -> String = { it }): CatalogResult {
        val stage = findStage(stageId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        validateName(name)?.let { return CatalogResult(it) }
        if (duplicateStage(name, exercises.getStages(stage.exerciseId), stageId, resolve)) return CatalogResult(CatalogError.NAME_DUPLICATE)
        catalog.updateStage(stage.copy(name = name.trim()))
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = stageId)
    }

    /** Verschiebt die Stufe um eine Position (leichter = nach oben). */
    suspend fun moveStage(stageId: String, up: Boolean): CatalogResult {
        val stage = findStage(stageId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        val ordered = exercises.getStages(stage.exerciseId).sortedBy { it.orderIndex }.map { it.id }.toMutableList()
        val i = ordered.indexOf(stageId)
        val j = if (up) i - 1 else i + 1
        if (j !in ordered.indices) return CatalogResult(id = stageId)
        ordered[i] = ordered[j].also { ordered[j] = ordered[i] }
        catalog.reorderStages(stage.exerciseId, ordered)
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = stageId)
    }

    /**
     * Stufe (de)aktivieren. Die letzte aktive Stufe kann nicht deaktiviert werden. Ist sie die aktuelle Stufe,
     * wechselt die Übung auf die nächstleichtere (sonst nächstschwerere) aktive Stufe – protokolliert als Stufenwechsel.
     */
    suspend fun setStageActive(stageId: String, active: Boolean): CatalogResult {
        val stage = findStage(stageId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        val ex = exercises.getExercise(stage.exerciseId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        if (!active) {
            val stages = exercises.getStages(ex.id)
            if (stages.none { it.active && it.id != stageId }) return CatalogResult(CatalogError.LAST_ACTIVE_STAGE)
            if (ex.currentStageId == stageId) moveCurrentAway(ex, stage, stages)
        }
        catalog.updateStage(stage.copy(active = active))
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = stageId)
    }

    /** Löschen nur für eigene Stufen ohne Protokollbezug, sonst deaktivieren. */
    suspend fun deleteStage(stageId: String): CatalogResult {
        val stage = findStage(stageId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        if (stage.builtinKey != null) return CatalogResult(CatalogError.BUILTIN_NOT_DELETABLE)
        val ex = exercises.getExercise(stage.exerciseId) ?: return CatalogResult(CatalogError.NOT_FOUND)
        val stages = exercises.getStages(ex.id)
        if (stages.none { it.active && it.id != stageId }) return CatalogResult(CatalogError.LAST_ACTIVE_STAGE)
        if (catalog.stageReferences(stageId) > 0) return setStageActive(stageId, false).copy(deactivatedInstead = true)
        if (ex.currentStageId == stageId) moveCurrentAway(ex, stage, stages)
        catalog.deleteStage(stageId)
        // Lücken in der Reihenfolge schließen.
        catalog.reorderStages(ex.id, stages.filter { it.id != stageId }.sortedBy { it.orderIndex }.map { it.id })
        bus.emit(DomainEvent.ExercisesChanged)
        return CatalogResult(id = stageId)
    }

    private suspend fun moveCurrentAway(ex: Exercise, stage: ExerciseStage, stages: List<ExerciseStage>) {
        val others = stages.filter { it.active && it.id != stage.id }
        val target = others.filter { it.orderIndex < stage.orderIndex }.maxByOrNull { it.orderIndex }
            ?: others.minByOrNull { it.orderIndex } ?: return
        exercises.changeStage(
            ProgressionChange(Ids.newId(), ex.id, stage.id, target.id, clock.today(), clock.now(), ProgressionReason.MANUAL),
        )
    }

    private suspend fun findStage(stageId: String): ExerciseStage? = exercises.observeStages().first().firstOrNull { it.id == stageId }
}
