package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.gtg.GtgTarget
import de.martin.trainingsplan.domain.model.DayItemStatus
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.DensityMode
import de.martin.trainingsplan.domain.model.Exercise
import de.martin.trainingsplan.domain.model.ItemKeys
import de.martin.trainingsplan.domain.model.ItemStatus
import de.martin.trainingsplan.domain.model.TemplateDay
import de.martin.trainingsplan.domain.settings.LadderOrder
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import java.time.LocalDate

/** Ein Block des Tagesprogramms (/PF5030/). */
sealed class ProgramBlock {
    abstract val itemKey: String
    abstract val status: ItemStatus

    /** Verteilte Sätze: je aktiver Übung ein Ziel. Status je Übung in [GtgItem]. */
    data class Gtg(val items: List<GtgItem>) : ProgramBlock() {
        override val itemKey: String = "GTG"
        override val status: ItemStatus =
            if (items.isNotEmpty() && items.all { it.status != ItemStatus.OPEN }) ItemStatus.DONE else ItemStatus.OPEN
    }

    data class Shock(val exerciseId: String, val sets: Int, val reps: Int, val restSec: Int, override val status: ItemStatus) :
        ProgramBlock() { override val itemKey: String = ItemKeys.SHOCK }

    data class Ladder(
        val ladderCount: Int,
        val pushTopRung: Int,
        val pullTopRung: Int,
        val order: LadderOrder,
        override val status: ItemStatus,
    ) : ProgramBlock() { override val itemKey: String = ItemKeys.LADDER }

    /** BSS-Abschluss: Vorgabe 3 Sätze je Bein, Ziel „1–3 Wdh. in Reserve". */
    data class Bss(val setsPerSide: Int, override val status: ItemStatus) : ProgramBlock() {
        override val itemKey: String = ItemKeys.BSS
    }

    data class Density(val exerciseId: String, val durationMin: Int, override val status: ItemStatus) : ProgramBlock() {
        override val itemKey: String = ItemKeys.DENSITY
    }

    /** Freier Satzblock (eigene Zusammenstellung). */
    data class SetBlock(
        override val itemKey: String,
        val exerciseId: String,
        val sets: Int,
        val reps: Int,
        val restSec: Int,
        override val status: ItemStatus,
    ) : ProgramBlock()

    data class TechCheck(override val status: ItemStatus) : ProgramBlock() { override val itemKey: String = ItemKeys.TECH_CHECK }
    data object RestInfo : ProgramBlock() { override val itemKey = "REST_INFO"; override val status = ItemStatus.OPEN }
    data object InterimReview : ProgramBlock() { override val itemKey = "INTERIM_REVIEW"; override val status = ItemStatus.OPEN }
    data object JointCheck : ProgramBlock() { override val itemKey = "JOINT_CHECK"; override val status = ItemStatus.OPEN }
}

data class GtgItem(val exerciseId: String, val target: GtgTarget, val status: ItemStatus)

/** Geordnetes Tagesprogramm. */
data class DayProgram(
    val date: LocalDate,
    val effective: EffectiveDay,
    val isDeload: Boolean,
    val factors: VolumeFactors,
    val blocks: List<ProgramBlock>,
    /**
     * /PF5800/ /LF558/ Durch Anpassung entfallene Blöcke des geplanten Typs (Status DROPPED, bzw. DONE, wenn bereits
     * erledigt – zählt dann als „zusätzlich"). Werden nicht verschoben/nachgeholt, bleiben aber manuell startbar.
     * Abweichung: abgeleitet (geplantes minus effektives Programm), nicht als `day_item_status` gespeichert.
     */
    val dropped: List<ProgramBlock> = emptyList(),
) {
    val gtg: ProgramBlock.Gtg? get() = blocks.filterIsInstance<ProgramBlock.Gtg>().firstOrNull()

    /** Alle manuell startbaren Blöcke (effektives Programm + entfallene). */
    val startable: List<ProgramBlock> get() = blocks + dropped
}

/** Eingaben für [DayProgramBuilder]; erleichtert Tests. */
data class DayProgramInput(
    val date: LocalDate,
    val effective: EffectiveDay,
    val isDeload: Boolean,
    val factors: VolumeFactors,
    val settings: Settings,
    /** Vorlagentag des Datums (Schock-/Dichteblock-Konfiguration, /PF5040/). */
    val templateDay: TemplateDay,
    val exercises: List<Exercise>,
    val itemStatuses: List<DayItemStatus>,
    /** 0-basierter Index der gezählten Programmwoche (/PF5040/ ALTERNATE). */
    val countedWeekIndex: Int,
    /**
     * /PF5040/ Ersatz, falls der Tag einen Typ erhält, für den die Vorlage keine Übung kennt
     * („am längsten nicht ausgeführt", berechnet in [PlanContext] über FallbackExercisePolicy).
     */
    val fallbackShockExerciseId: String? = "ex-jump-squat",
    val fallbackDensityExerciseId: String? = "ex-bss",
    /** Vorlagentag des Datums selbst (bei Tausch für die entfallenen Blöcke des geplanten Typs); null = [templateDay]. */
    val ownTemplateDay: TemplateDay? = null,
)

/**
 * /PF5030/ Tagesprogramm: HEAVY → [GTG, SHOCK, LADDER, BSS]; MEDIUM → [GTG, DENSITY];
 * LIGHT → [GTG, TECH_CHECK]; REST → [REST_INFO, INTERIM_REVIEW, JOINT_CHECK]. GTG nur, wenn /LE335/
 * den Tagestyp einschließt und ≥ 1 Übung aktiv ist; SHOCK entfällt bei „keine" Schock-Übung.
 * Pause → keine Blöcke. Erfüllt /LF040/, /LF050/, /LF060/, /LF070/, /LF100/, /LF558/, /LF080/, /LF090/.
 */
object DayProgramBuilder {

    fun build(input: DayProgramInput): DayProgram {
        val eff = input.effective
        val type = eff.type
        if (eff.paused || type == null) {
            return DayProgram(input.date, eff, input.isDeload, input.factors, emptyList())
        }
        val s = input.settings
        val f = input.factors
        val rowOf: (String) -> DayItemStatus? = { key -> input.itemStatuses.firstOrNull { it.itemKey == key && it.date == input.date } }
        val statusOf: (String) -> ItemStatus = { key -> rowOf(key)?.status ?: ItemStatus.OPEN }
        // /PF5740/ Block-Volumen aus dem Belastungsabgleich (min mit dem Tagesfaktor, keine Multiplikation)
        val pctOf: (String, Int) -> Int = { key, dayPct -> minOf(dayPct, rowOf(key)?.volumePct ?: 100) }
        val blocks = mutableListOf<ProgramBlock>()

        if (type == DayType.REST) {
            blocks += ProgramBlock.RestInfo
            blocks += ProgramBlock.InterimReview
            blocks += ProgramBlock.JointCheck
            return DayProgram(input.date, eff, input.isDeload, f, blocks, dropped(input, blocks))
        }
        val specs = DayComposition.of(s, type, input.date)
        // Eigene Zusammenstellung gilt wörtlich; beim Standard filtert zusätzlich /LE335/.
        val gtgAllowed = DayComposition.isCustom(s, type, input.date) || type in s[SettingsCatalog.gtgDayTypes]
        val shockId = if (BlockSpec.Shock in specs) {
            shockExercise(input)?.let { rowOf(ItemKeys.SHOCK)?.overrideExerciseId ?: it }
        } else {
            null
        }
        val legShock = input.exercises.firstOrNull { it.id == shockId }?.builtinKey in LEG_SHOCK_KEYS
        val seenSets = mutableMapOf<String, Int>()

        specs.forEach { spec ->
            when (spec) {
                BlockSpec.Gtg -> if (gtgAllowed) {
                    val target = GtgTarget.compute(s, f.gtgSetsPct)
                    val items = gtgExercises(input.exercises).map { ex -> GtgItem(ex.id, target, statusOf(ItemKeys.gtg(ex.id))) }
                    if (items.isNotEmpty()) blocks += ProgramBlock.Gtg(items)
                }
                BlockSpec.Shock -> if (shockId != null) {
                    blocks += ProgramBlock.Shock(
                        exerciseId = shockId,
                        sets = VolumeFactors.scale(s[SettingsCatalog.shockSets], pctOf(ItemKeys.SHOCK, f.shockSetsPct)),
                        reps = s[SettingsCatalog.shockReps],
                        restSec = s[SettingsCatalog.shockRestSec],
                        status = statusOf(ItemKeys.SHOCK),
                    )
                }
                BlockSpec.Ladder -> blocks += ProgramBlock.Ladder(
                    ladderCount = VolumeFactors.scale(s[SettingsCatalog.ladderCount], pctOf(ItemKeys.LADDER, f.ladderCountPct)),
                    pushTopRung = s[SettingsCatalog.ladderPushTopRung],
                    pullTopRung = s.ladderPullTopRungEffective,
                    order = s[SettingsCatalog.ladderOrder],
                    status = statusOf(ItemKeys.LADDER),
                )
                // Beine nicht doppelt: nach einer Bein-Schock-Übung entfallen die Split Squats (abschaltbar).
                BlockSpec.Bss -> if (!(legShock && s[SettingsCatalog.bssLegRule])) {
                    blocks += ProgramBlock.Bss(
                        VolumeFactors.scale(s[SettingsCatalog.bssSets], pctOf(ItemKeys.BSS, f.bssSetsPct)),
                        statusOf(ItemKeys.BSS),
                    )
                }
                BlockSpec.Density -> densityExercise(input)?.let { planned ->
                    val exId = rowOf(ItemKeys.DENSITY)?.overrideExerciseId ?: planned
                    blocks += ProgramBlock.Density(
                        exerciseId = exId,
                        durationMin = VolumeFactors.scale(s[SettingsCatalog.densityDurationMin], pctOf(ItemKeys.DENSITY, f.densityDurationPct)),
                        status = statusOf(ItemKeys.DENSITY),
                    )
                }
                BlockSpec.TechCheck -> blocks += ProgramBlock.TechCheck(statusOf(ItemKeys.TECH_CHECK))
                is BlockSpec.Sets -> if (input.exercises.any { it.id == spec.exerciseId && it.active }) {
                    val base = ItemKeys.sets(spec.exerciseId, spec.sets, spec.reps)
                    val n = seenSets.merge(base, 1, Int::plus)!!
                    val itemKey = "$base#$n"
                    blocks += ProgramBlock.SetBlock(
                        itemKey = itemKey,
                        exerciseId = spec.exerciseId,
                        sets = VolumeFactors.scale(spec.sets, pctOf(itemKey, f.bssSetsPct)),
                        reps = spec.reps,
                        restSec = spec.restSec,
                        status = statusOf(itemKey),
                    )
                }
            }
        }
        return DayProgram(input.date, eff, input.isDeload, f, blocks, dropped(input, blocks))
    }

    /** /PF5800/ Blöcke des geplanten Typs, die im effektiven Programm fehlen (nur Sitzungsblöcke, nie GtG). */
    private fun dropped(input: DayProgramInput, effectiveBlocks: List<ProgramBlock>): List<ProgramBlock> {
        val eff = input.effective
        if (eff.paused || eff.type == null || eff.type == eff.planned) return emptyList()
        val plannedProgram = build(
            input.copy(effective = EffectiveDay(eff.planned, eff.planned), templateDay = input.ownTemplateDay ?: input.templateDay),
        )
        val keys = effectiveBlocks.map { it.itemKey }.toSet()
        return plannedProgram.blocks.filter { it.itemKey !in keys }.mapNotNull { b ->
            val st = if (b.status == ItemStatus.OPEN) ItemStatus.DROPPED else b.status
            when (b) {
                is ProgramBlock.Shock -> b.copy(status = st)
                is ProgramBlock.Ladder -> b.copy(status = st)
                is ProgramBlock.Bss -> b.copy(status = st)
                is ProgramBlock.Density -> b.copy(status = st)
                is ProgramBlock.TechCheck -> b.copy(status = st)
                is ProgramBlock.SetBlock -> b.copy(status = st)
                else -> null
            }
        }
    }

    /** Aktive GtG-Übungen (/LE310/), sortiert. */
    fun gtgExercises(exercises: List<Exercise>): List<Exercise> =
        exercises.filter { it.active && it.gtgCapable && it.gtgEnabled }.sortedBy { it.sortOrder }

    /** /PF5040/ Schock-Übung des Tages. */
    fun shockExercise(input: DayProgramInput): String? {
        val td = input.templateDay
        return if (td.dayType == DayType.HEAVY) td.shockExerciseId // null = „keine"
        else input.fallbackShockExerciseId
    }

    /** /PF5040/ Dichteblock-Übung des Tages (FIXED / ALTERNATE mit /LE530/). */
    fun densityExercise(input: DayProgramInput): String? {
        val td = input.templateDay
        if (td.dayType != DayType.MEDIUM || td.densityMode == DensityMode.NONE || td.densityExerciseId == null) {
            return input.fallbackDensityExerciseId
        }
        return when (td.densityMode) {
            DensityMode.FIXED -> td.densityExerciseId
            DensityMode.ALTERNATE -> {
                val alternate = input.settings[SettingsCatalog.densityAlternateWeekly]
                if (!alternate || input.countedWeekIndex % 2 == 0 || td.densityAltExerciseId == null) td.densityExerciseId
                else td.densityAltExerciseId
            }
            DensityMode.NONE -> input.fallbackDensityExerciseId
        }
    }

    /** Standard für die Split-Squat-Sätze je Bein (einstellbar über `bss.sets`). */
    const val BSS_SETS_PER_SIDE = 3

    /** Schock-Übungen, die die Beine belasten (`builtinKey`). */
    private val LEG_SHOCK_KEYS = setOf("jump_squat", "depth_jump")
}
