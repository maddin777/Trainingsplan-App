package de.martin.trainingsplan.domain.gtg

import de.martin.trainingsplan.domain.settings.TechCheckMode

/** Antworten des Technik-Checks (/PF5360/): drei Ja/Nein-Fragen plus optional Reserve 0–5 (/LF430/). */
data class TechCheckAnswers(
    val slowLastRep: Boolean,
    val hipSag: Boolean,
    val breathHold: Boolean,
    val rir: Int? = null,
) {
    val anyIssue: Boolean get() = slowLastRep || hipSag || breathHold
}

/**
 * /PF5360/ Technik-Check: gefragt nach jedem k-ten Satz (/LE340/: aus / jeder / jeder n-te) und an leichten Tagen
 * zusätzlich einmal je Übung (Block TECH_CHECK, erster Satz ab dem zweiten). Wird eine Frage bejaht → Vorschlag
 * „Satzgröße um /LE345/ senken" (mindestens 1). Erfüllt /LF300/, /LF060/.
 */
object TechCheckPolicy {

    /**
     * @param setNumber Nummer des gerade abgehakten Satzes heute (1-basiert).
     * @param lightDayCheck Tagesprogramm enthält TECH_CHECK (leichter Tag) und der Block ist nicht ausgelassen.
     * @param lightDayDone Technik-Check der Übung heute bereits beantwortet.
     */
    fun isDue(mode: TechCheckMode, n: Int, setNumber: Int, lightDayCheck: Boolean, lightDayDone: Boolean): Boolean {
        if (setNumber < 1) return false
        val periodic = when (mode) {
            TechCheckMode.OFF -> false
            TechCheckMode.EVERY -> true
            TechCheckMode.EVERY_NTH -> n >= 1 && setNumber % n == 0
        }
        val light = lightDayCheck && !lightDayDone && setNumber >= 2
        return periodic || light
    }

    /** Vorschlag der neuen Satzgröße (null = kein Vorschlag). */
    fun suggestion(answers: TechCheckAnswers, currentSetSize: Int, reduceBy: Int): Int? =
        if (!answers.anyIssue) null else (currentSetSize - reduceBy).coerceAtLeast(1).takeIf { it < currentSetSize }
}
