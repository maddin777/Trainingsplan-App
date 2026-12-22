package de.martin.trainingsplan.domain.activity

import de.martin.trainingsplan.domain.model.ActivityEntry
import de.martin.trainingsplan.domain.model.ActivityTemplate
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.Intensity
import de.martin.trainingsplan.domain.model.LoadArea
import de.martin.trainingsplan.domain.model.LoadLevel
import de.martin.trainingsplan.domain.model.LoadProfile
import de.martin.trainingsplan.domain.model.Movement
import de.martin.trainingsplan.domain.plan.ProgramBlock
import java.time.LocalDate

/**
 * /PF5720/ Wirksame Belastung je Eintrag und Bereich: `eff = clamp(profil + Δ, NONE, HIGH)` mit Δ = −1 (leicht),
 * 0 (mittel), +1 (hart); ein Bereich mit Profil NONE bleibt NONE. Erfüllt /LF512/, /LF518/, /LE977/.
 */
object ActivityLoad {

    fun effective(profile: LoadProfile, intensity: Intensity): LoadProfile {
        fun eff(l: LoadLevel): LoadLevel {
            if (l == LoadLevel.NONE) return LoadLevel.NONE
            val delta = when (intensity) {
                Intensity.LIGHT -> -1
                Intensity.MEDIUM -> 0
                Intensity.HARD -> 1
            }
            val v = (l.level + delta).coerceIn(LoadLevel.NONE.level, LoadLevel.HIGH.level)
            return LoadLevel.entries.first { it.level == v }
        }
        return LoadProfile(eff(profile.legs), eff(profile.push), eff(profile.pullShoulders), eff(profile.core), eff(profile.endurance))
    }

    /** /PF5670/ Anstrengung 1–10 → Intensität: 1–3 leicht, 4–6 mittel, 7–10 hart. */
    fun intensityOfEffort(effort: Int): Intensity = when {
        effort <= 3 -> Intensity.LIGHT
        effort <= 6 -> Intensity.MEDIUM
        else -> Intensity.HARD
    }

    /** Vorbelegung der Anstrengung für eine Intensität (Schieber 1–10, /LE977/). */
    fun effortOf(intensity: Intensity): Int = when (intensity) {
        Intensity.LIGHT -> 2
        Intensity.MEDIUM -> 5
        Intensity.HARD -> 8
    }

    /** Bereiche, in denen ein Eintrag hoch belastet (eff = HIGH). */
    fun highAreas(entry: ActivityEntry, template: ActivityTemplate): Set<LoadArea> {
        val eff = effective(template.profile, entry.intensity)
        return LoadArea.entries.filter { eff[it] == LoadLevel.HIGH }.toSet()
    }
}

/** Ein Belastungskonflikt zwischen einem Block und Fremdeinheiten (/PF5740/). */
data class LoadConflict(
    val itemKey: String,
    val areas: Set<LoadArea>,
    /** Auslösende Einträge (selber Tag oder Vortag). */
    val entries: List<ActivityEntry>,
    /** Ersatzübungen ohne Konflikt („Übung ersetzen"), leer = nur „Volumen senken". */
    val replacements: List<String>,
)

/**
 * /PF5740/ Belastungsabgleich: Bedarf je Block – SHOCK Jumpsquats/Niedersprung → Beine HIGH, explosive
 * Liegestütze → Drücken HIGH; LADDER → Drücken + Ziehen/Schultern HIGH; BSS → Beine HIGH; DENSITY → Bereich der
 * Übung HIGH; GTG → kein Konflikt. Konflikt, wenn eine Fremdeinheit am selben Tag oder am Vortag (Status ≠
 * NOT_HAPPENED) in einem beanspruchten Bereich `eff = HIGH` hat. Nur Hinweis, Entscheidung beim Nutzer (/LF524/).
 */
object LoadConflictDetector {

    val SHOCK_OPTIONS = listOf("ex-jump-squat", "ex-explosive-pushup")
    val DENSITY_OPTIONS = listOf("ex-bss", "ex-push", "ex-pull")

    fun areaOfExercise(ex: Exercise?): LoadArea? = when (ex?.builtinKey) {
        "jump_squat", "depth_jump", "bss", "squat" -> LoadArea.LEGS
        "explosive_pushup", "push" -> LoadArea.PUSH
        "pull" -> LoadArea.PULL_SHOULDERS
        else -> when (ex?.movement) {
            Movement.PUSH -> LoadArea.PUSH
            Movement.PULL -> LoadArea.PULL_SHOULDERS
            Movement.LEGS, Movement.PLYO -> LoadArea.LEGS
            null -> null
        }
    }

    fun demand(block: ProgramBlock, exercises: Map<String, Exercise>): Set<LoadArea> = when (block) {
        is ProgramBlock.Shock -> setOfNotNull(areaOfExercise(exercises[block.exerciseId]))
        is ProgramBlock.Ladder -> setOf(LoadArea.PUSH, LoadArea.PULL_SHOULDERS)
        is ProgramBlock.Bss -> setOf(LoadArea.LEGS)
        is ProgramBlock.SetBlock -> setOfNotNull(areaOfExercise(exercises[block.exerciseId]))
        is ProgramBlock.Density -> setOfNotNull(areaOfExercise(exercises[block.exerciseId]))
        else -> emptySet()
    }

    fun detect(
        date: LocalDate,
        blocks: List<ProgramBlock>,
        exercises: Map<String, Exercise>,
        entries: List<ActivityEntry>,
        templates: Map<String, ActivityTemplate>,
    ): List<LoadConflict> {
        val relevant = entries.filter { it.counts && (it.date == date || it.date == date.minusDays(1)) }
        val high: List<Pair<ActivityEntry, Set<LoadArea>>> = relevant.mapNotNull { e ->
            templates[e.templateId]?.let { e to ActivityLoad.highAreas(e, it) }
        }.filter { it.second.isNotEmpty() }
        if (high.isEmpty()) return emptyList()
        val loaded = high.flatMap { it.second }.toSet()
        return blocks.mapNotNull { b ->
            val d = demand(b, exercises)
            val hit = d intersect loaded
            if (hit.isEmpty()) return@mapNotNull null
            val options = when (b) {
                is ProgramBlock.Shock -> SHOCK_OPTIONS
                is ProgramBlock.Density -> DENSITY_OPTIONS
                else -> emptyList()
            }
            val replacements = options.filter { id ->
                val ex = exercises[id]
                ex != null && ex.active && id != currentExercise(b) && areaOfExercise(ex) !in loaded
            }
            LoadConflict(b.itemKey, hit, high.filter { (it.second intersect hit).isNotEmpty() }.map { it.first }, replacements)
        }
    }

    private fun currentExercise(b: ProgramBlock): String? = when (b) {
        is ProgramBlock.Shock -> b.exerciseId
        is ProgramBlock.Density -> b.exerciseId
        else -> null
    }
}
