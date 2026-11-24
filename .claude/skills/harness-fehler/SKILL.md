---
name: harness-fehler
description: Wandelt einen Fehlschlag des Agenten in eine Harness-Aenderung um (Vertrag, Projektkarte, Werkzeug, Zustand, Check, Ausgang, Wand oder Trace) statt nur den Lauf zu flicken. Verwenden, wenn der Agent die falsche Aufgabe geloest, Regeln ignoriert, Entscheidungen vergessen, falsch "fertig" gemeldet, sich im Kreis gedreht oder etwas Verbotenes angefasst hat, oder wenn der Nutzer "warum ist das schiefgegangen", "Nachbereitung", "Post-Mortem" sagt.
---

# Fehler -> Harness-Aenderung

Jeder Fehlschlag sieht aus wie "das Modell ist schlecht", ist aber meist ein fehlendes
Harness-Teil. Erst wenn alle drei Fragen mit Ja beantwortet sind, liegt es am Modell.
Gegenprobe: Haette ein faehiger Mensch mit denselben Dateien, Werkzeugen und Infos es geschafft?

## 1. Was ist passiert?
Belege sammeln, nicht raten: `.harness/trace.jsonl` (letzte Tool-Aufrufe), `.harness/PROGRESS.md`,
git-Verlauf, Hook-Meldungen. Fehlt dir die Information, ist das selbst ein Befund (-> Trace).

## 2. Drei Fragen
| Frage | Wenn nein -> Harness-Teil |
|---|---|
| **Sehen:** Lag die noetige Info im Kontext oder in Dateien? | Vertrag, Projektkarte, Zustand |
| **Tun:** Gab es ein Werkzeug mit Berechtigung fuer die Aktion? | Werkzeug, Wand |
| **Erkennen:** Gab es einen Check, der den Fehler gezeigt haette? | Sensor (Check), Ausgang |

## 3. Lauf flicken vs. Harness reparieren
| Fehler | nur flicken | Harness-Reparatur |
|---|---|---|
| falsche Aufgabe geloest | Anfrage umformulieren | Vertrag mit fertig_wenn |
| Projektregel gebrochen | Zeile korrigieren | Eintrag in Projektkarte + Lint-Regel/Check |
| falsches Werkzeug | sagen, welches | Werkzeug/Skript mit einer Aufgabe, lauter Fehler, kleiner Ausgabe |
| Entscheidung vergessen | erinnern | in PROGRESS.md "Entscheidungen" |
| "fertig", aber kaputt | selbst testen | Test/Check als Gate im Vertrag oder config.checks |
| gleicher Fehler 6x | Lauf abbrechen | gleicher_fehler_max / gate_versuche_max senken |
| Gefaehrliches angefasst | zuruecknehmen | `geschuetzt`, `nie` oder `befehle.verboten`/`irreversibel` |
| nicht erklaerbar | raten | Trace/Logs ergaenzen |

## 4. Umsetzen
1. Eine konkrete Aenderung vorschlagen (Datei + Inhalt). Prosa-Regeln in CLAUDE.md nur,
   wenn es keine erzwingbare Form gibt - lieber Check, Berechtigung oder Hook-Muster.
2. Nutzer zustimmen lassen (Hook- und config-Aenderungen fragt die Harness ohnehin nach).
3. Zeile in `.harness/FEHLERLOG.md` anhaengen: Datum | Symptom | welche Frage war "nein" | Harness-Teil | Aenderung.
