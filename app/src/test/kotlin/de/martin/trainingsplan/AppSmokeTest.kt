package de.martin.trainingsplan

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Laufzeit-Smoke-Test ohne Gerät (Robolectric): Hilt-Graph, Room-Seed, Flows und Compose-Screens der
 * Meilensteine M0–M2 starten fehlerfrei; die fünf Hauptziele sind erreichbar (/PF6110/); Max-Test 15 → 7 (/LZ020/).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class AppSmokeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(matcher: SemanticsMatcher) {
        rule.waitUntil(20_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForText(text: String, substring: Boolean = false) = waitFor(hasText(text, substring = substring))

    /** /PF6340/ Erster Start zeigt die Ersteinrichtung (überspringbar). */
    private fun skipOnboarding() {
        waitForText("Überspringen")
        rule.onNodeWithText("Überspringen").performScrollTo().performClick()
        waitForText("Training pausieren")
    }

    /** M7 /PF6340/ vollständige Ersteinrichtung mit 8 Schritten (Wochenplan, Termine, Zeitfenster, Startstufen + Max-Test). */
    @Test
    fun onboardingCompletesWithPullupBar() {
        waitForText("Willkommen")
        rule.onNodeWithText("Verstanden").performClick()
        waitForText("Programmstart")
        rule.onNodeWithText("Erster Tag der Woche").assertExists()
        rule.onNodeWithText("Weiter").performScrollTo().performClick()
        waitForText("Wochenplan")
        rule.onNodeWithText("Weiter").performScrollTo().performClick()
        waitForText("Feste Termine")
        rule.onNodeWithText("Weiter").performScrollTo().performClick()
        waitForText("Zeitfenster und Ruhezeiten")
        rule.onNodeWithText("Weiter").performScrollTo().performClick()
        waitForText("Klimmzugstange vorhanden?")
        rule.onNodeWithText("Ja – Klimmzüge").performClick()
        waitForText("Startstufen und Max-Tests")
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performScrollTo().performTextInput("12")
        rule.onNodeWithText("Weiter").performScrollTo().performClick()
        waitForText("Fertig")
        rule.onNodeWithText("Fertig").performScrollTo().performClick()
        waitForText("Training pausieren")
        // Startstufe Ziehen = Klimmzüge
        rule.onAllNodesWithText("Übungen").onFirst().performClick()
        waitForText("Stufe: Klimmzüge")
    }

    /** M7: Tag tauschen (Woche), Hilfe-„?" mit Sprung, Tonauswahl, Stoppuhr. */
    @Test
    fun m7FeaturesAreReachable() {
        skipOnboarding()
        rule.onAllNodesWithText("Woche").onFirst().performClick()
        waitForText("KW ", substring = true)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Tag tauschen"))
        rule.onNodeWithText("Tag tauschen").performClick()
        waitForText("Tauschen")
        rule.onNodeWithText("Abbrechen").performClick()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Deload"))
        // Kontext-„?" springt in die Hilfe (Abschnitt Tag tauschen)
        rule.onNode(hasContentDescription("Hilfe:", substring = true)).performClick()
        waitForText("Tag tauschen und Deload verschieben")
        rule.onAllNodes(hasContentDescription("Zurück")).onFirst().performClick()
        // Stoppuhr aus „Fremdeinheit erfassen"
        rule.onAllNodesWithText("Heute").onFirst().performClick()
        waitForText("Fremdeinheit +")
        rule.onNodeWithText("Fremdeinheit +").performClick()
        waitForText("Intensität")
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Stoppuhr starten"))
        rule.onNodeWithText("Stoppuhr starten").performClick()
        waitForText("Start")
        rule.onNodeWithText("Start").performScrollTo().performClick()
        waitForText("Stopp")
        rule.onNodeWithText("Stopp").performScrollTo().performClick()
        waitForText("Fremdeinheit bearbeiten", substring = true)
    }

    /** M8 /PF5580/: eigene Übung im Bearbeiten-Modus anlegen, Stufe ergänzen; /PF3070/ Fehlerprotokoll in Zuverlässigkeit. */
    @Test
    fun m8CustomExerciseAndErrorLog() {
        skipOnboarding()
        rule.onAllNodesWithText("Übungen").onFirst().performClick()
        waitForText("Bearbeiten")
        rule.onNodeWithText("Bearbeiten").performClick()
        waitForText("Neue Übung")
        rule.onNodeWithText("Neue Übung").performClick()
        waitForText("Neue Übung anlegen")
        val fields = rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())
        fields[0].performTextInput("Dips")
        fields[1].performTextInput("Bank")
        rule.onNodeWithText("Speichern").performScrollTo().performClick()
        // Speichern ist asynchron: scrollen, bis die neue Übung in der Liste erscheint.
        rule.waitUntil(20_000) {
            runCatching { rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Dips · eigene")) }.isSuccess
        }
        waitForText("Dips · eigene")
        // zurück in die normale Liste: neue Übung mit erster Stufe
        rule.onNodeWithText("Fertig").performClick()
        rule.waitUntil(20_000) {
            runCatching { rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Stufe: Bank", substring = true)) }.isSuccess
        }
        rule.onNodeWithText("Stufe: Bank", substring = true).assertExists()
        // Fehlerprotokoll in Zuverlässigkeit
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        waitForText("G03", substring = true)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Zuverlässigkeit"))
        rule.onNodeWithText("Zuverlässigkeit").performClick()
        waitForText("Exakte Alarme erlaubt")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Fehlerprotokoll"))
        rule.onNodeWithText("Fehlerprotokoll").assertExists()
    }

    /** Einheiten zusammensetzen: für jeden Tagestyp einen Satzblock anlegen. */
    @Test
    fun composeSetBlockPerDayType() {
        skipOnboarding()
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        waitForText("G01", substring = true)
        rule.onNodeWithText("G01", substring = true).performClick()
        waitForText("Einheiten zusammensetzen")
        rule.onNodeWithText("Einheiten zusammensetzen").performClick()
        waitForText("Gilt ab heute", substring = true)
        listOf("Schwer", "Mittel", "Leicht").forEach { type ->
            rule.onAllNodesWithText(type, ignoreCase = true).onFirst().performClick()
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("+ Eigener Satzblock"))
            rule.onNodeWithText("+ Eigener Satzblock").performClick()
            waitForText("Speichern")
            rule.onNodeWithText("Speichern").performClick()
            rule.waitUntil(20_000) {
                runCatching { rule.onNode(hasScrollAction()).performScrollToNode(hasText("3 × 8 · Pause 60 s", substring = true)) }.isSuccess
            }
        }
    }

    /** Die im Dichteblock gewählte Übung gilt auch in „Heute". */
    @Test
    fun densityExerciseChoiceShowsOnToday() {
        skipOnboarding()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Tagestyp ändern"))
        rule.onNodeWithText("Tagestyp ändern").performClick()
        waitFor(hasText("Mittel", ignoreCase = true))
        rule.onAllNodesWithText("Mittel", ignoreCase = true).onFirst().performClick()
        listOf("Bulgarian Split Squats", "Liegestütze").forEach { name ->
            rule.waitUntil(20_000) {
                runCatching { rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Dichteblock")) }.isSuccess
            }
            rule.onNodeWithText("Dichteblock").performClick()
            waitForText("Starten")
            rule.onNode(hasText(name) and androidx.compose.ui.test.hasClickAction()).performScrollTo().performClick()
            rule.onAllNodes(hasContentDescription("Zurück")).onFirst().performClick()
            rule.waitUntil(20_000) {
                runCatching { rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("$name · ", substring = true)) }.isSuccess
            }
        }
    }

    /** Listen-Einstellungen führen zu ihren Editoren; Programm-Startdatum ist änderbar. */
    @Test
    fun weekPlanGroupLinksToEditors() {
        skipOnboarding()
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        waitForText("G01", substring = true)
        rule.onNodeWithText("G01", substring = true).performClick()
        waitForText("Einheiten zusammensetzen")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Programm-Startdatum"))
        rule.onNodeWithText("Programm-Startdatum").performClick()
        waitForText("Speichern")
        rule.onNodeWithText("Speichern").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Tagestypen der Wochentage bearbeiten"))
        rule.onNodeWithText("Tagestypen der Wochentage bearbeiten").performClick()
        waitForText("Wochenplan bearbeiten")
    }

    @Test
    fun reliabilityAndTableEditorsAreReachable() {
        skipOnboarding()
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        waitForText("G02", substring = true)
        rule.onNodeWithText("G02", substring = true).performClick()
        // Gruppen-Screen geladen: Übersicht (G03) weg, Liste da
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasText("G03", substring = true)).fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size == 1
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Feste Termine bearbeiten", substring = true))
        rule.onNodeWithText("Feste Termine bearbeiten", substring = true).performClick()
        waitForText("Puffer vor")
        repeat(2) {
            rule.onAllNodes(hasContentDescription("Zurück")).onFirst().performClick()
            rule.waitForIdle()
        }
        waitForText("G03", substring = true)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Zuverlässigkeit"))
        rule.onNodeWithText("Zuverlässigkeit").performClick()
        waitForText("Exakte Alarme erlaubt")
        rule.onNodeWithText("Benachrichtigungen erlaubt").assertExists()
    }

    /** M4: geführte Einheit des Tages öffnen (abhängig vom Systemdatum: schwer → Schock, mittel → Dichteblock). */
    @Test
    fun guidedSessionOpensFromToday() {
        skipOnboarding()
        // Erste scrollbare Liste = Heute-Liste (die Schnellaktions-Zeile unten ist ebenfalls scrollbar)
        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        when {
            rule.onAllNodes(hasText("Schockmethode")).fetchSemanticsNodes().isNotEmpty() -> {
                list.performScrollToNode(hasText("Schockmethode"))
                rule.onAllNodesWithText("Schockmethode").onFirst().performClick()
                waitForText("Kein Konditionstraining", substring = true)
                rule.onNodeWithText("Starten").performScrollTo().performClick()
                waitFor(hasContentDescription("Wiederholung zählen", substring = true))
            }
            rule.onAllNodes(hasText("Dichteblock")).fetchSemanticsNodes().isNotEmpty() -> {
                list.performScrollToNode(hasText("Dichteblock"))
                rule.onAllNodesWithText("Dichteblock").onFirst().performClick()
                waitForText("Starten")
                rule.onNodeWithText("Starten").performScrollTo().performClick()
                waitFor(hasContentDescription("Satz zählen", substring = true))
                rule.onNode(hasContentDescription("Satz zählen", substring = true)).performScrollTo().performClick()
                waitFor(hasContentDescription("bisher 1 gültige", substring = true))
            }
        }
    }

    @Test
    fun navigatesThroughMainDestinations() {
        skipOnboarding()
        // Heute: Tagestyp-Band erscheint (einer der vier Typen), Aktionszone vorhanden
        rule.waitUntil(10_000) {
            listOf("SCHWER", "MITTEL", "LEICHT", "RUHE").any { rule.onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty() }
        }
        rule.onNodeWithText("Training pausieren").assertExists()

        // Woche
        rule.onAllNodesWithText("Woche").onFirst().performClick()
        waitForText("KW ", substring = true)
        rule.onAllNodesWithText("Montag", substring = true).onFirst().assertExists()

        // Übungen → Detail mit Stufenleiter
        rule.onAllNodesWithText("Übungen").onFirst().performClick()
        waitForText("Liegestütze")
        rule.onNodeWithText("Liegestütze").performClick()
        waitForText("Satzgröße")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Stufe hoch"))
        rule.onNodeWithText("Stufe hoch").performClick()
        // /PF5250/ Dialog „Jetzt Max-Test für die neue Stufe?"
        waitForText("Jetzt Max-Test", substring = true)
        rule.onNodeWithText("Später").performClick()

        // Einstellungen → Gruppe G03
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        waitForText("G03", substring = true)
        rule.onNodeWithText("G03", substring = true).performClick()
        waitForText("Satzgröße in Prozent des Max")

        // Verlauf (M6): Kalender mit Legende, Liste, Diagramme
        rule.onAllNodesWithText("Verlauf").onFirst().performClick()
        waitForText("Kalender")
        waitForText("Farbe = Tagestyp", substring = true)
        rule.onNodeWithText("Liste").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Diagramme").performClick()
        waitForText("Fortschritt")
    }

    /** M5/M6: Fremdeinheit erfassen, Pause-Screen, Daten und Hilfe sind erreichbar. */
    @Test
    fun m5m6ScreensAreReachable() {
        skipOnboarding()
        rule.onNodeWithText("Fremdeinheit +").performClick()
        waitForText("Intensität")
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Speichern"))
        rule.onNodeWithText("Speichern").performClick()
        waitForText("Fremdeinheit gespeichert", substring = true)
        rule.onAllNodes(hasContentDescription("Zurück")).onFirst().performClick()
        waitForText("Training pausieren")
        rule.onNodeWithText("Training pausieren").performClick()
        waitForText("Pause starten")
        rule.onAllNodes(hasContentDescription("Zurück")).onFirst().performClick()
        waitForText("Training pausieren")
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        waitForText("G03", substring = true)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Daten: Export, Import, Backup"))
        rule.onNodeWithText("Daten: Export, Import, Backup").performClick()
        waitForText("Alle Daten löschen")
        rule.onAllNodes(hasContentDescription("Zurück")).onFirst().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Alle Daten löschen")).fetchSemanticsNodes().isEmpty() }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Hilfe und Glossar"))
        rule.onNodeWithText("Hilfe und Glossar").performClick()
        waitForText("Grease the Groove", substring = true)
    }

    @Test
    fun maxTestComputesSetSizeAndSetCanBeLogged() {
        skipOnboarding()
        rule.onAllNodesWithText("Übungen").onFirst().performClick()
        waitForText("Max-Test")
        rule.onAllNodesWithText("Max-Test").onFirst().performClick()
        val counter = hasContentDescription("Wiederholung zählen", substring = true)
        waitFor(counter)
        rule.onNode(counter).performScrollTo()
        repeat(15) { rule.onNode(counter).performClick() }
        waitFor(hasContentDescription("bisher 15", substring = true))
        rule.onNodeWithText("Speichern").performScrollTo().performClick()
        // /LZ020/: Max 15 → Satzgröße 7
        waitForText("15 × 50 % = 7", substring = true)

        // Heute: an Tagen mit verteilten Sätzen einen Satz abhaken (abhängig vom Systemdatum)
        rule.onAllNodesWithText("Heute").onFirst().performClick()
        waitForText("Training pausieren")
        if (rule.onAllNodes(hasText("Abhaken")).fetchSemanticsNodes().isNotEmpty()) {
            rule.onAllNodes(hasText("Abhaken")).onFirst().performClick()
            waitForText("Gezählt", substring = true)
        }
    }
}
