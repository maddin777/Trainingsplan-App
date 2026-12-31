# Trainingsplan-App

<!-- harness:start (von claude-harness verwaltet; Projektkarte darf angepasst werden) -->
## Harness

Grundsatz: Ein Prompt ist eine Bitte, die Harness ist eine Tatsache. Was hier steht,
wird soweit moeglich von Hooks erzwungen (`.harness/hooks/`).

**Projektkarte** - Details liegen neben dem Code, nicht hier. Lies die passende Datei,
wenn du in dem Bereich arbeitest:

| Thema | Datei |
|---|---|
| Anforderungen | `Lastenheft.md` (v1.4, IDs `/LFxxx/`, `/LExxx/`) - die `*_backup.md` sind alte Staende, nie aendern |
| Architektur, Fachlogik, DB-Schema | `Pflichtenheft.md` (v1.1, IDs `/PFxxxx/`): §3 Module/Pakete, §4 Schema und Migration, §5 Fachlogik |
| Stand, Abweichungen | `BAU-STATUS.md` - je Meilenstein Ergebnis, Tests, nummerierte Abweichungen/Annahmen; nach jeder Aenderung fortschreiben |
| Module | `:app`, `:core:domain` (reine Logik, die meisten Tests), `:core:data` (Room), `:core:platform`; Build-Konventionen in `build-logic/` |
| Tests ausfuehren | `powershell -File check.ps1` (alle Unit-Tests + Debug-Build, setzt JAVA_HOME/ANDROID_HOME) |
| Nie anfassen | `keystore.properties`, `*.jks`, `*.keystore`, `local.properties`, `*_backup.md` - zusaetzlich in `.harness/config.json` `geschuetzt` |

**Arbeitsweise**
1. **Vertrag und Plan zuerst, Freigabe durch den Nutzer.** Aufgabe ab ca. 20 Minuten oder mit
   Schreibzugriff auf Wichtiges: erst `/harness-vertrag` - Vertrag (ziel, scope, nie, fertig_wenn,
   checks) und Plan entwerfen, dem Nutzer vorlegen, Korrekturen einarbeiten, erst nach seinem
   ausdruecklichen OK aktivieren. Im Entwurf sperrt die Harness alle Aenderungen ausser an `.harness/`.
2. **Stand in Dateien.** Nach jeder fertigen Einheit `.harness/PROGRESS.md` pflegen
   (Aktuell, Plan abhaken, Erledigt, Entscheidungen, Sackgassen, Blockiert) und - wenn das Projekt
   git nutzt - committen, zuletzt abhaken. Planaenderungen unter "Entscheidungen" begruenden und
   dem Nutzer nennen. Bei `haltepunkte` im Vertrag: nach einer Haltepunkt-Einheit berichten und
   auf "weiter" warten (die Harness sperrt bis dahin).
3. **Fertig heisst belegt.** Beleg ist nur, was rot werden kann: Exit-Code von Tests,
   Typpruefung, Lint, Build, Screenshot-Vergleich. "Sollte jetzt gehen" ist kein Beleg.
   Bei aktivem Vertrag prueft das Stop-Gate die Checks selbst.
4. **Bauen und Pruefen trennen.** Vor dem Abschluss `/harness-abschluss`: ein separater
   Pruefer-Agent (`harness-pruefer`) sucht nach Fehlern, bei riskantem Code zusaetzlich
   `harness-stille-fehler` nach verschluckten.
5. **Ausgaenge.** Derselbe Fehler zweimal -> aufhoeren, unter "Blockiert" eintragen, Nutzer fragen.
   Keine endlosen Reparaturschleifen. Rueckfragen mitten in einer Vertragsaufgabe moeglichst
   ueber AskUserQuestion stellen (beendet den Zug nicht); haelt das Stop-Gate eine bewusste
   Pause an, das kurz sagen und ohne weitere Aenderung erneut beenden.
6. **Waende respektieren.** Verweigert ein Hook eine Aktion, nicht ueber Umwege
   (sed, echo >, Kopie, anderes Tool) ausweichen - Nutzer fragen.
7. **Fehler werden Harness.** Ging etwas schief: `/harness-fehler` - Ursache als fehlende
   Sicht, fehlendes Werkzeug oder fehlender Check einordnen und die Harness aendern, nicht nur den Lauf.
8. **Erst nachstellen, dann beheben.** Fehler am Geraet oder Live-System: erst messen oder mit einer
   eigenen Probe nachstellen, dann beheben und mit derselben Probe belegen, erst dann den Nutzer
   testen lassen. Handproben buendeln und nur verlangen, was Werkzeug oder Probe nicht koennen.
<!-- harness:end -->
