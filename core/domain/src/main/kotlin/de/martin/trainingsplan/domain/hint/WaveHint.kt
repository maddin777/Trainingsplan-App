package de.martin.trainingsplan.domain.hint

import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.model.SessionStatus
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import de.martin.trainingsplan.domain.usecase.ObservePlanContextUseCase
import de.martin.trainingsplan.domain.usecase.ObserveTrainingLogsUseCase
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** Fakten eines vergangenen Tages für den Wellen-Hinweis. */
data class WaveDayFacts(
    val date: LocalDate,
    /** Effektiver Tagestyp (null = pausiert). */
    val type: DayType?,
    /** Summe der verteilten Sätze aller Übungen. */
    val gtgDone: Int,
    /** Summe der Tagesziele aller GtG-Übungen. */
    val gtgTarget: Int,
    /** Leiter- bzw. Schock-Einheiten an diesem Tag (zählen nur an Nicht-schwer-Tagen als „zusätzlich"). */
    val ladderOrShockSessions: Int,
)

/**
 * /PF5690/ Wellen-Hinweis (Wunsch, /LF466/). Festlegungen (BAU-STATUS 62):
 * - Fenster: die 14 Tage **vor** heute (heute-14 … heute-1); der laufende Tag zählt nicht.
 * - Gezählt werden nur mittlere und leichte Tage (Ruhetage, schwere und pausierte Tage nie).
 * - „mehr als 125 % des GtG-Ziels" bezieht sich auf die **Summe** aller Übungen des Tages (Sätze > 1,25 × Ziel).
 * - Zusätzlicher Block = mindestens eine Leiter- oder Schock-Einheit an diesem (nicht schweren) Tag.
 * - Ab 3 solchen Tagen wird der Hinweis gezeigt, höchstens einmal je 14 Tage (Zeitpunkt im internen Schlüssel).
 */
object WaveHintPolicy {
    const val WINDOW_DAYS = 14L
    const val MIN_DAYS = 3
    const val THRESHOLD_PCT = 125

    fun overloaded(f: WaveDayFacts): Boolean {
        if (f.type != DayType.MEDIUM && f.type != DayType.LIGHT) return false
        val gtgOver = f.gtgTarget > 0 && f.gtgDone * 100 > f.gtgTarget * THRESHOLD_PCT
        return gtgOver || f.ladderOrShockSessions > 0
    }

    fun window(today: LocalDate): ClosedRange<LocalDate> = today.minusDays(WINDOW_DAYS)..today.minusDays(1)

    fun overloadedDays(today: LocalDate, facts: List<WaveDayFacts>): List<LocalDate> {
        val w = window(today)
        return facts.filter { it.date in w && overloaded(it) }.map { it.date }.distinct().sorted()
    }

    fun shouldShow(today: LocalDate, facts: List<WaveDayFacts>, lastShown: LocalDate?): Boolean {
        if (lastShown != null && ChronoUnit.DAYS.between(lastShown, today) < WINDOW_DAYS) return false
        return overloadedDays(today, facts).size >= MIN_DAYS
    }
}

/** Liest die Fakten der letzten 14 Tage und entscheidet, ob **Heute** den Wellen-Hinweis zeigt. */
class WaveHintUseCase @Inject constructor(
    private val observeContext: ObservePlanContextUseCase,
    private val observeLogs: ObserveTrainingLogsUseCase,
    private val settings: SettingsRepository,
    private val clock: AppClock,
) {
    suspend fun facts(today: LocalDate = clock.today()): List<WaveDayFacts> {
        val w = WaveHintPolicy.window(today)
        val ctx = observeContext(w.start, w.endInclusive).first()
        val logs = observeLogs.snapshot(w.start, w.endInclusive)
        return generateSequence(w.start) { it.plusDays(1) }.takeWhile { !it.isAfter(w.endInclusive) }.map { d ->
            val program = ctx.program(d)
            val day = logs.on(d)
            WaveDayFacts(
                date = d,
                type = if (program.effective.paused) null else program.effective.type,
                gtgDone = day.gtgSets.size,
                gtgTarget = program.gtg?.items.orEmpty().sumOf { it.target.target },
                ladderOrShockSessions = day.ladder.count { it.status == SessionStatus.COMPLETED } + day.shock.count { it.sets.isNotEmpty() },
            )
        }.toList()
    }

    /** true = Hinweis jetzt anzeigen. */
    suspend fun shouldShow(): Boolean {
        val today = clock.today()
        val last = settings.current()[SettingsCatalog.waveHintShownAt]?.let { LocalDate.ofInstant(java.time.Instant.ofEpochMilli(it), zone()) }
        if (last != null && ChronoUnit.DAYS.between(last, today) < WaveHintPolicy.WINDOW_DAYS) return false
        return WaveHintPolicy.shouldShow(today, facts(today), last)
    }

    /** „Verstanden": für 14 Tage ausblenden. */
    suspend fun acknowledge() {
        settings.set(SettingsCatalog.waveHintShownAt, clock.now().toEpochMilli())
    }

    private fun zone(): ZoneId = clock.zone()
}
