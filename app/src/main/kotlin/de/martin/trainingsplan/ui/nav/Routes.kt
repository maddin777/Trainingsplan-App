package de.martin.trainingsplan.ui.nav

import kotlinx.serialization.Serializable

/** /PF6110/ Typsichere Routen (@Serializable). Fünf Hauptziele mit eigenem Back-Stack (verschachtelte Graphen). */

@Serializable data object TodayGraph
@Serializable data object WeekGraph
@Serializable data object HistoryGraph
@Serializable data object ExercisesGraph
@Serializable data object SettingsGraph

@Serializable data object TodayRoute
@Serializable data object WeekRoute
@Serializable data object WeekEditRoute
@Serializable data object HistoryRoute
@Serializable data object ExercisesRoute
@Serializable data class ExerciseDetailRoute(val exerciseId: String)
@Serializable data object SettingsRoute
@Serializable data class SettingsGroupRoute(val group: String, val highlightKey: String? = null)

/** Gemeinsame Unterziele (auf oberster Ebene registriert). */
/** `techCheck` = Übung, für die der Technik-Check-Dialog sofort geöffnet wird (Benachrichtigung „Auffällig", M7). */
@Serializable data class GtgRoute(val techCheck: String? = null)
@Serializable data class MaxTestRoute(val exerciseId: String? = null)

/** M3: Zuverlässigkeit (/PF2420/), Ersteinrichtung (/PF6340/), Tabellen-Einstellungen. */
@Serializable data object ReliabilityRoute
@Serializable data object OnboardingRoute
@Serializable data object AppointmentsRoute
@Serializable data object ReminderWindowsRoute

/** M4: geführte Einheiten (/PF6240/–/PF6270/). `chain` = schwerer Tag verkettet (/PF6120/). */
@Serializable data class ShockRoute(val chain: Boolean = false)
@Serializable data class LadderRoute(val chain: Boolean = false)
@Serializable data object BssRoute
@Serializable data object DensityRoute

/** M5: Fremdeinheiten (/PF6350/), Aktivitätsarten (/PF6370/), Pause & Anpassung (/PF6380/). */
@Serializable data class ActivityRoute(val entryId: String? = null, val date: String? = null)
@Serializable data object ActivityTypesRoute
@Serializable data object PauseRoute

/** M6: Verlauf (/PF6300/), Auswertung (/PF6290/), Tageszusammenfassung, Daten (/PF6360/), Hilfe (/PF6330/). */
@Serializable data class DayDetailRoute(val date: String)
@Serializable data object ChartsRoute
/** `weekStart` null = aktuelle Woche; `interim` = Zwischenauswertung bis gestern (Ruhetag). */
@Serializable data class ReviewRoute(val weekStart: String? = null, val interim: Boolean = false)
@Serializable data class DaySummaryRoute(val date: String? = null)
/** Eigene Zusammenstellung der Tagestypen und freier Satzblock. */
@Serializable data object CompositionRoute
@Serializable data class SetBlockRoute(val itemKey: String)
@Serializable data object DataRoute
/** M7: `topic` = Abschnitt für kontextbezogene „?"-Sprünge (/PF6330/), null = Anfang. */
@Serializable data class HelpRoute(val topic: String? = null)
/** M7: Stoppuhr einer Fremdeinheit (/PF5730/, /LF520/). */
@Serializable data class StopwatchRoute(val templateId: String? = null)

/** Noch nicht umgesetzte Ziele als leere Screens mit Titel. */
@Serializable data class PlaceholderRoute(val kind: String)

/**
 * Historische Sprungziele aus M0–M4 (Heute/Woche/Einstellungen rufen sie weiter auf); seit M5/M6 werden sie in
 * [AppNavHost] auf die echten Screens abgebildet (`routeFor`).
 */
enum class PlaceholderKind(val milestone: String) {
    REST_DAY("M6"),
    WEEK_REVIEW("M6"),
    ACTIVITY("M5"),
    ACTIVITY_TYPES("M5"),
    PAUSE("M5"),
    DATA("M6"),
    HELP("M6"),
    HISTORY_PLACEHOLDER("M6"),
}
