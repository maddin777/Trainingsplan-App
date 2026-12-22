# Vertrag

Wird vor der Arbeit geschrieben (Skill `/harness-vertrag`), nicht danach. Der Plan dazu
steht in `.harness/PROGRESS.md` unter "Plan".
Status: `entwurf` | `aktiv` | `erledigt` | `inaktiv`.
- `entwurf`: Planungsphase - die Harness sperrt alle Aenderungen ausser an `.harness/`.
- `aktiv`: nur nach Freigabe durch den Nutzer (die Harness fragt beim Umschalten nach);
  Scope-Wand und Check-Gate greifen.
Den Block unten liest die Harness maschinell: `schluessel: wert` oder `schluessel:` mit
`- eintrag`-Zeilen darunter.

```harness
status: erledigt
ziel: Der Nutzer stellt je Tagestyp (schwer, mittel, leicht) selbst zusammen, welche Bloecke (inkl. freier Satzbloecke) in welcher Reihenfolge laufen, und kann alle Anzahlen ab 1 einstellen
ergebnis: ein Commit pro Einheit auf master, installierte Debug-APK; Push erst nach Rueckfrage
scope:
  - app/**
  - core/**
  - BAU-STATUS.md
nie:
  - Lastenheft.md
  - Pflichtenheft.md
fertig_wenn:
  - Test belegt je Tagestyp eigene Blockauswahl und Reihenfolge im Tagesprogramm
  - Test belegt, dass ohne eigene Auswahl das Programm wie bisher aussieht
  - Test belegt Minimum 1 fuer Saetze, Wiederholungen, Leitern, Sprossen und Dichteblock-Minuten
  - Bulgarian-Split-Squat-Saetze je Bein sind einstellbar (bisher fest 3)
  - Freier Satzblock (Uebung, Saetze, Wdh., Pause) laesst sich anlegen und ausfuehren; jeder Satz wird gespeichert und steht im Tagesverlauf
  - Test belegt Datenbank-Migration 1 nach 2 ohne Datenverlust
  - Test belegt, dass eine geaenderte Zusammenstellung vergangene Tage nicht veraendert
  - alle Unit-Tests und der Debug-Build sind gruen
checks:
  - powershell -NoProfile -ExecutionPolicy Bypass -File check.ps1
haltepunkte: keine
```

`haltepunkte`: `keine` | `jede_einheit` | Einheitsnummern (`2, 4`). Nach einer
Haltepunkt-Einheit (im Plan abgehakt) sperrt die Harness weitere Aenderungen, bis der
Nutzer mit "weiter" (oder ja/ok/passt/los) antwortet.

<!--
Beispiel:
status: aktiv
ziel: /v1-Endpunkte auf /v2 umstellen, Antworten in snake_case
ergebnis: ein Commit pro Endpunkt
scope:
  - api/routes/**
  - tests/api/**
nie:
  - db/**
  - auth/**
fertig_wenn:
  - jeder Endpunkt hat einen v2-Test, der vorher rot war und jetzt gruen ist
  - komplette Testsuite gruen
checks:
  - pytest -q
haltepunkte: jede_einheit
-->

## Notizen
