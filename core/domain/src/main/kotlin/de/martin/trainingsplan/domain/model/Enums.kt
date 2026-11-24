package de.martin.trainingsplan.domain.model

/**
 * /PF4030/ Aufzählungen der Domäne. Stabile englische Konstanten (werden als TEXT gespeichert).
 * Anzeige-Texte kommen ausschließlich aus Android-Ressourcen (:app).
 */

/**
 * Tagestyp mit Ordnung REST(0) < LIGHT(1) < MEDIUM(2) < HEAVY(3).
 * ACHTUNG: Die Deklarationsreihenfolge ist fachlich relevant (minOf/maxOf in /PF5110/).
 */
enum class DayType(val level: Int) {
    REST(0), LIGHT(1), MEDIUM(2), HEAVY(3);

    fun lowered(steps: Int, floor: DayType): DayType = fromLevel(maxOf(level - steps, floor.level))
    fun raised(steps: Int, max: DayType): DayType = fromLevel(minOf(level + steps, max.level))

    companion object {
        fun fromLevel(level: Int): DayType = entries.first { it.level == level.coerceIn(0, 3) }
    }
}

enum class Movement { PUSH, PULL, LEGS, PLYO }
enum class Intensity { LIGHT, MEDIUM, HARD }
enum class LoadLevel(val level: Int) { NONE(0), LIGHT(1), MEDIUM(2), HIGH(3) }
enum class LoadArea { LEGS, PUSH, PULL_SHOULDERS, CORE, ENDURANCE }
enum class SessionStatus { RUNNING, COMPLETED, ABORTED }

/** /PF4160/ Status eines Tagesblocks. */
enum class ItemStatus { OPEN, DONE, SKIPPED_TODAY, DROPPED }

/** /PF4120/ Dichteblock-Modus je Wochentag. */
enum class DensityMode { NONE, FIXED, ALTERNATE }

/** /PF4340/ */
enum class AdjustmentCause { AUTO_ACTIVITY, AUTO_APPOINTMENT_CANCEL, MANUAL, SWAP, PAUSE }
enum class AdjustmentMode { APPLIED, SUGGESTED }

/** /PF4330/ */
enum class PauseKind { PAUSE, REDUCED }
enum class PauseReason { ILLNESS, VACATION, OTHER }

/** /PF4350/ */
enum class DeloadOverride { FORCE_ON, FORCE_OFF }

/** /PF4150/ */
enum class MaxTestReason { ONBOARDING, AFTER_DELOAD, MANUAL, STAGE_CHANGE, REENTRY }
enum class InputMode { COUNTER, NUMBER }

/** /PF4170/ */
enum class SetSource { APP, NOTIFICATION, WIDGET, SHORTCUT, IMPORT }

/** /PF4240/ */
enum class ProgressionReason { MANUAL, SUGGESTION_UP, SUGGESTION_DOWN, ONBOARDING, IMPORT }

/** Quelle des effektiven Tagestyps (/PF5110/). */
enum class DayTypeSource { PLAN, MANUAL, SWAP, AUTO_ACTIVITY, AUTO_APPOINTMENT_CANCEL, PAUSE }
