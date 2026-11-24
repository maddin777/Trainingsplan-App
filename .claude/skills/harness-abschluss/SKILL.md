---
name: harness-abschluss
description: Schliesst eine Aufgabe mit aktivem Vertrag ab - Checks laufen lassen, unabhaengigen Pruefer-Agenten (harness-pruefer) urteilen lassen, PROGRESS.md pflegen, Vertrag auf erledigt setzen. Verwenden, wenn eine Vertragsaufgabe fertig erscheint oder der Nutzer "abschliessen", "fertig machen" o. ae. sagt.
---

# Aufgabe abschliessen

Wer baut, urteilt nicht selbst ueber "fertig".

## Schritte

0. **Plan pruefen:** Sind alle Einheiten im Abschnitt `## Plan` von `.harness/PROGRESS.md`
   abgehakt oder begruendet gestrichen? Offene Einheiten -> erst erledigen oder mit dem
   Nutzer klaeren, nicht abschliessen.
1. **Checks selbst ausfuehren** (aus `.harness/CONTRACT.md`, sonst `.harness/config.json`)
   und die Exit-Codes nennen. Rot -> zurueck an die Arbeit, nicht weiter.
2. **Pruefer starten:** Agent `harness-pruefer` mit kurzem Auftrag: Vertrag liegt in
   `.harness/CONTRACT.md`, welche Dateien geaendert wurden, was er pruefen soll.
   Keine Behauptungen wie "Tests laufen" mitgeben - er prueft selbst.
3. **Urteil auswerten:**
   - `DURCHGEFALLEN` -> Befunde beheben, Schritt 1-2 wiederholen. Nach zwei
     Durchgaengen mit denselben Befunden: aufhoeren, unter "Blockiert" eintragen, Nutzer fragen.
   - `BESTANDEN` -> weiter.
4. **Stand festhalten** in `.harness/PROGRESS.md`: Erledigt (mit Commit-Bereich, falls git),
   Entscheidungen, Sackgassen; "Aktuell" leeren.
5. **Vertrag schliessen:** `status: erledigt` im ```harness-Block (die Harness fragt
   dafuer beim Nutzer nach - das ist gewollt).
6. **Commit**, wenn das Projekt git nutzt: eine Einheit, eine Nachricht. Kein Push ohne
   ausdrueckliche Anweisung.
7. Dem Nutzer berichten: Urteil des Pruefers, Check-Ergebnisse, was offen bleibt.
