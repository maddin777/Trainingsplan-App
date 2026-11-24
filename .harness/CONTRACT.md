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
status: inaktiv
ziel:
ergebnis:
scope:
nie:
fertig_wenn:
checks:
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
