package de.martin.trainingsplan.domain.model

import java.time.Instant
import java.time.LocalDate

/*
 * M5/M6: Fremdeinheiten (/PF4310/, /PF4320/), Pausen-Zusatzfelder (/PF4330/), Warnungen (/PF4230/),
 * Selbsteinschätzung und Wochenauswertung (/PF4220/).
 */

/** /PF4320/ Quelle eines Fremdeinheit-Eintrags. */
enum class ActivitySource { MANUAL, QUICK_ACTION, STOPWATCH, DUPLICATE, IMPORT }

/** /PF4320/ Zustand der Nachfrage „fand statt?" (/PF5750/, M7). */
enum class FollowupState { NONE, PENDING, ASKED, ANSWERED }

/** /PF4310/ /LF512/ Belastungsprofil je Bereich. */
data class LoadProfile(
    val legs: LoadLevel = LoadLevel.NONE,
    val push: LoadLevel = LoadLevel.NONE,
    val pullShoulders: LoadLevel = LoadLevel.NONE,
    val core: LoadLevel = LoadLevel.NONE,
    val endurance: LoadLevel = LoadLevel.NONE,
) {
    operator fun get(area: LoadArea): LoadLevel = when (area) {
        LoadArea.LEGS -> legs
        LoadArea.PUSH -> push
        LoadArea.PULL_SHOULDERS -> pullShoulders
        LoadArea.CORE -> core
        LoadArea.ENDURANCE -> endurance
    }

    fun with(area: LoadArea, level: LoadLevel): LoadProfile = when (area) {
        LoadArea.LEGS -> copy(legs = level)
        LoadArea.PUSH -> copy(push = level)
        LoadArea.PULL_SHOULDERS -> copy(pullShoulders = level)
        LoadArea.CORE -> copy(core = level)
        LoadArea.ENDURANCE -> copy(endurance = level)
    }
}

/** /PF4310/ Aktivitätsart (Vorlage). */
data class ActivityTemplate(
    val id: String,
    val builtinKey: String?,
    val name: String,
    val iconKey: String,
    val colorArgb: Int,
    val profile: LoadProfile,
    val typicalDurationMin: Int,
    val defaultIntensity: Intensity,
    val bufferBeforeMin: Int,
    val bufferAfterMin: Int,
    val loweringSteps: Int,
    val active: Boolean,
    val sortOrder: Int,
)

/** /PF4320/ Fremdeinheit (einmalig, kein Wiederholungsmuster). `startAt` null = Uhrzeit unbekannt. */
data class ActivityEntry(
    val id: String,
    val templateId: String,
    val date: LocalDate,
    val startAt: Instant?,
    val zoneId: String,
    val durationMin: Int?,
    val intensity: Intensity,
    val effort: Int? = null,
    val distanceM: Int? = null,
    val note: String? = null,
    val status: ActivityStatus,
    val source: ActivitySource = ActivitySource.MANUAL,
    val followupState: FollowupState = FollowupState.NONE,
    /** Anlagezeitpunkt (für /LE987/ „im Voraus geplant"). */
    val createdAt: Instant,
) {
    /** Zählt fachlich (Belastung, Absenkung, Warnungen): alles außer „nicht stattgefunden". */
    val counts: Boolean get() = status != ActivityStatus.NOT_HAPPENED
}

/** /PF4330/ */
enum class PauseOrigin { USER, REENTRY }
enum class ReentryDecision { ACCEPTED, ADJUSTED, DECLINED }

/** /PF4230/ */
enum class WarningType {
    CONSECUTIVE_HEAVY, SHOCK_LIMIT, NO_REST_DAY, HEAVY_ON_APPOINTMENT_DAY, ZERO_RIR, LOAD_CONFLICT, JOINT_HIGH,
    WAVE_FLATTENING, HARD_ACTIVITY_RECOVERY, EARLY_SET,
}

enum class WarningStatus { OPEN, ACKNOWLEDGED, IGNORED, RESOLVED }

/** /PF4230/ Gespeicherte Warnung mit Lebenszyklus (/PF5680/). */
data class WarningEvent(
    val id: String,
    val type: WarningType,
    val date: LocalDate,
    val weekStart: LocalDate,
    val dedupeKey: String,
    val contextJson: String,
    val status: WarningStatus,
    val createdAt: Instant,
    val resolvedAt: Instant? = null,
) {
    /** Sichtbar in Heute/Woche: OPEN (hervorgehoben) und ACKNOWLEDGED. */
    val visible: Boolean get() = status == WarningStatus.OPEN || status == WarningStatus.ACKNOWLEDGED
}

/** /PF4220/ */
enum class AssessmentContext { REST_DAY, WEEKLY_REVIEW, DAILY, AFTER_SESSION }

data class SelfAssessment(
    val id: String,
    val date: LocalDate,
    val recordedAt: Instant,
    val context: AssessmentContext,
    val elbows: Int? = null,
    val chest: Int? = null,
    val shoulders: Int? = null,
    val rir: Int? = null,
    val refType: AssessmentRef? = null,
    val refId: String? = null,
    val note: String? = null,
) {
    val maxJoint: Int? get() = listOfNotNull(elbows, chest, shoulders).maxOrNull()
}

/** /PF4220/ */
data class WeekReview(val weekStart: LocalDate, val completedAt: Instant?, val note: String?)
