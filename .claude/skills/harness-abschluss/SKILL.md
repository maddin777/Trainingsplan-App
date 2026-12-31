---
name: harness-abschluss
description: Schliesst eine Aufgabe mit aktivem Vertrag ab - Checks laufen lassen, unabhaengigen Pruefer-Agenten (harness-pruefer) urteilen lassen, bei riskantem Code nach stillen Fehlern suchen (harness-stille-fehler), PROGRESS.md pflegen, Vertrag auf erledigt setzen. Verwenden, wenn eine Vertragsaufgabe fertig erscheint oder der Nutzer "abschliessen", "fertig machen" o. ae. sagt.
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
   **Stille Fehler suchen, nur wenn es passt:** Aendert die Aufgabe Fehlerbehandlung oder
   Netz-, Datei-, Datenbank- oder Geraetezugriffe, danach den Agenten `harness-stille-fehler`
   starten. Ihm die geaenderten Dateien **der ganzen Aufgabe** nennen (bei git: alle Commits
   seit Vertragsbeginn plus Offenes) - von sich aus sieht er nur die letzte Aenderung.
   Reine Oberflaechen-, Text- oder Konfigurationsaenderung: auslassen und das im Bericht sagen.
   - `[HOCH]` in Code, den diese Aufgabe geaendert hat -> beheben, Schritt 1-2 wiederholen und
     nur die behobenen Stellen erneut pruefen lassen. Hoechstens zwei Durchgaenge, dann unter
     "Blockiert" eintragen und den Nutzer fragen.
   - Alles andere (`[MITTEL]`, `[NIEDRIG]`, Verdacht, Altbestand, ausserhalb von `scope`) ->
     nicht nebenbei beheben, sondern dem Nutzer nennen. Er entscheidet.
4. **Stand festhalten** in `.harness/PROGRESS.md`: Erledigt (mit Commit-Bereich, falls git),
   Entscheidungen, Sackgassen; "Aktuell" leeren. Den abgehakten Plan aus `## Plan` nach
   `## Archiv` verschieben (als Kurzzeile, ohne `[x]`-Kaestchen), damit `## Plan` fuer den
   naechsten Vertrag leer ist - sonst haelt die Harness alte Einheiten fuer Haltepunkte des neuen
   (beobachteter Fehlalarm, 26.11.2026).
   Bei Arbeit an einer Oberflaeche: vorher einen Screenshot-Durchlauf am Geraet machen
   (z. B. `adb exec-out screencap`) - Layout-Fehler zeigen weder Tests noch Pruefer.
   **Fehlerlog:** Gab es waehrend des Vertrags ein `DURCHGEFALLEN` oder eine Korrektur, die nicht
   geholfen hat, muss dazu eine Zeile in `.harness/FEHLERLOG.md` stehen (Skill `/harness-fehler`).
   Fehlt sie, erst nachtragen, vorher den Vertrag nicht schliessen. Hat der Nutzer der
   Harness-Aenderung noch nicht zugestimmt, sie dort als "vorgeschlagen" eintragen und ihm nennen.
5. **Vertrag schliessen:** `status: erledigt` im ```harness-Block (die Harness fragt
   dafuer beim Nutzer nach - das ist gewollt).
6. **Commit**, wenn das Projekt git nutzt: eine Einheit, eine Nachricht. Kein Push ohne
   ausdrueckliche Anweisung.
7. Dem Nutzer berichten: Urteil des Pruefers, Check-Ergebnisse, Befunde zu stillen Fehlern
   (oder warum die Suche ausgelassen wurde), was offen bleibt.
