package de.martin.trainingsplan.domain.plan

import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.settings.StringKey
import java.time.LocalDate

/** Ein Baustein, aus dem der Nutzer einen Tagestyp zusammensetzt. */
sealed class BlockSpec {
    data object Gtg : BlockSpec()
    data object Shock : BlockSpec()
    data object Ladder : BlockSpec()
    data object Bss : BlockSpec()
    data object Density : BlockSpec()
    data object TechCheck : BlockSpec()

    /** Freier Satzblock: beliebige Übung mit Sätzen, Wiederholungen und Pause. */
    data class Sets(val exerciseId: String, val sets: Int, val reps: Int, val restSec: Int) : BlockSpec()
}

/**
 * Blockliste je Tagestyp (schwer, mittel, leicht). Gespeichert als Text in einem Einstellungsschlüssel;
 * `null` = Standard. Der Ruhetag ist nicht zusammensetzbar.
 */
object DayComposition {
    val TYPES = listOf(DayType.HEAVY, DayType.MEDIUM, DayType.LIGHT)
    val SETS_RANGE = 1..20
    val REPS_RANGE = 1..100
    val REST_RANGE = 0..600

    private val simple = listOf(
        "GTG" to BlockSpec.Gtg,
        "SHOCK" to BlockSpec.Shock,
        "LADDER" to BlockSpec.Ladder,
        "BSS" to BlockSpec.Bss,
        "DENSITY" to BlockSpec.Density,
        "TECH" to BlockSpec.TechCheck,
    )

    fun default(type: DayType): List<BlockSpec> = when (type) {
        DayType.HEAVY -> listOf(BlockSpec.Gtg, BlockSpec.Shock, BlockSpec.Ladder, BlockSpec.Bss)
        DayType.MEDIUM -> listOf(BlockSpec.Gtg, BlockSpec.Density)
        DayType.LIGHT -> listOf(BlockSpec.Gtg, BlockSpec.TechCheck)
        DayType.REST -> emptyList()
    }

    fun key(type: DayType): StringKey? = when (type) {
        DayType.HEAVY -> SettingsCatalog.blocksHeavy
        DayType.MEDIUM -> SettingsCatalog.blocksMedium
        DayType.LIGHT -> SettingsCatalog.blocksLight
        DayType.REST -> null
    }

    private const val DEFAULT_MARK = "*"
    private const val MAX_LENGTH = 2000

    /** Verlauf „ab Datum = Bausteine", aufsteigend; gespeichert als „datum=liste|datum=liste". */
    private fun history(raw: String?): List<Pair<LocalDate, String>> = raw.orEmpty().split('|').mapNotNull { e ->
        val i = e.indexOf('=')
        if (i < 0) return@mapNotNull null
        val date = runCatching { LocalDate.parse(e.substring(0, i)) }.getOrNull() ?: return@mapNotNull null
        date to e.substring(i + 1)
    }.sortedBy { it.first }

    private fun entry(settings: Settings, type: DayType, date: LocalDate): String? {
        val raw = key(type)?.let { settings[it] } ?: return null
        return history(raw).lastOrNull { !it.first.isAfter(date) }?.second?.takeIf { it != DEFAULT_MARK }
    }

    fun isCustom(settings: Settings, type: DayType, date: LocalDate): Boolean = entry(settings, type, date) != null

    /** Bausteine, die für diesen Tagestyp am Tag `date` gelten. Frühere Tage behalten ihren Stand. */
    fun of(settings: Settings, type: DayType, date: LocalDate): List<BlockSpec> =
        entry(settings, type, date)?.let { decode(it) } ?: default(type)

    /** Neuer gespeicherter Wert: gilt ab `from`; `blocks == null` = wieder Standard. */
    fun store(raw: String?, from: LocalDate, blocks: List<BlockSpec>?): String {
        val kept = history(raw).filter { it.first.isBefore(from) }.toMutableList()
        kept += from to (blocks?.let { encode(it) } ?: DEFAULT_MARK)
        fun joined() = kept.joinToString("|") { "${it.first}=${it.second}" }
        while (kept.size > 1 && joined().length > MAX_LENGTH) kept.removeAt(0)
        return joined()
    }

    fun encode(blocks: List<BlockSpec>): String = blocks.joinToString(";") { b ->
        if (b is BlockSpec.Sets) "SET:${b.exerciseId}:${b.sets}:${b.reps}:${b.restSec}"
        else simple.first { it.second == b }.first
    }

    /** Unbekannte oder ungültige Einträge werden übergangen; einfache Bausteine zählen nur einmal. */
    fun decode(raw: String): List<BlockSpec> {
        val out = mutableListOf<BlockSpec>()
        raw.split(';').forEach { token ->
            val fixed = simple.firstOrNull { it.first == token }?.second
            if (fixed != null) {
                if (fixed !in out) out += fixed
            } else {
                val p = token.split(':')
                if (p.size == 5 && p[0] == "SET") {
                    val sets = p[2].toIntOrNull()
                    val reps = p[3].toIntOrNull()
                    val rest = p[4].toIntOrNull()
                    if (p[1].isNotEmpty() && sets in SETS_RANGE && reps in REPS_RANGE && rest in REST_RANGE) {
                        out += BlockSpec.Sets(p[1], sets!!, reps!!, rest!!)
                    }
                }
            }
        }
        return out
    }

    private operator fun IntRange.contains(value: Int?): Boolean = value != null && value >= first && value <= last
}
