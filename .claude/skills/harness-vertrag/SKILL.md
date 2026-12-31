---
name: harness-vertrag
description: Legt vor Arbeitsbeginn Vertrag (.harness/CONTRACT.md - ziel, ergebnis, scope, nie, fertig_wenn, checks) und Plan (.harness/PROGRESS.md, Abschnitt Plan) an, laesst beides vom Nutzer pruefen und korrigieren und aktiviert erst nach seiner Freigabe. Verwenden, bevor eine Aufgabe ab ca. 20 Minuten oder mit Schreibzugriff auf Wichtiges umgesetzt wird, oder wenn der Nutzer "Vertrag", "Plan", "Auftrag festlegen" o. ae. sagt.
---

# Vertrag und Plan anlegen

Ziel: Die Anfrage wird zu einem pruefbaren Objekt und einem Plan, *bevor* gearbeitet wird -
und der Nutzer hat beides gesehen, korrigiert und freigegeben. Wer `fertig_wenn` nicht
formulieren kann, kann nur aufhoeren, nicht fertig werden.

Solange der Vertrag auf `status: entwurf` steht, verweigert die Harness jede Aenderung
ausser an CONTRACT.md, PROGRESS.md und FEHLERLOG.md. Die Planungsphase ist also erzwungen.

## 1. Groesse pruefen
Eine Frage oder ein Einzeiler braucht keinen Vertrag - dann sag das und arbeite ohne.

**Neuer Vertrag, neue Sitzung:** Wurde in dieser Sitzung schon ein Vertrag umgesetzt, den Stand in
`.harness/PROGRESS.md` sichern und dem Nutzer vor dem Entwurf eine frische Sitzung vorschlagen. Sie
arbeitet allein aus den Dateien weiter, eine lange Sitzung verliert beim Zusammenfassen Details.

## 2. Verstehen, ohne zu aendern
Projektkarte in CLAUDE.md und betroffenen Code lesen. Unklarheiten sammeln, nicht raten.

## 3. Vertrag entwerfen
Felder im ```harness-Block von `.harness/CONTRACT.md`, `status: entwurf`:
- `ziel`: ein Satz, was danach anders ist.
- `ergebnis`: Form der Lieferung (z. B. ein Commit pro Einheit, ein PR, eine Datei).
- `scope`: Globs der Dateien, die geaendert werden duerfen - so eng wie moeglich.
- `nie`: Globs, die tabu sind (zusaetzlich zu `geschuetzt` in .harness/config.json).
- `fertig_wenn`: pruefbare Kriterien. Mindestens eines muss **jetzt rot** sein.
  Vorher fragen: Welche Ausfaelle wuerde ein Fachmann hier provozieren (Neustart, kein Netz, voller
  Speicher, Abbruch mittendrin ...), und was belegt das ausser Claude selbst? Die wichtigsten
  werden eigene Kriterien.
- `checks`: Shell-Befehle, Exit-Code 0 = gruen (Tests, Typpruefung, Lint, Build, Datenpruefung).
- `haltepunkte`: wo Claude nach einer Einheit anhaelt und auf "weiter" wartet:
  `keine` | `jede_einheit` | Einheitsnummern (`2, 4`). Hat der Nutzer nichts gesagt, einen
  Vorschlag machen: `jede_einheit` bei riskanten oder schwer umkehrbaren Aufgaben (Daten,
  Live-Systeme, Umbauten), Haltepunkte nach Meilensteinen bei laengeren Plaenen, sonst `keine`.

**Checks einmal ausfuehren:** Startet der Befehl? Ist rot, was rot sein soll? Ein Check,
der nicht laufen kann, ist kein Sensor - dann gehoert "Check lauffaehig machen" in den Plan
oder als offene Frage an den Nutzer.

## 4. Plan entwerfen
Abschnitt `## Plan` in `.harness/PROGRESS.md`, eine Zeile pro Einheit:

```
- [ ] 1. <was> | Beleg: <welcher Test/Check zeigt, dass diese Einheit fertig ist>
- [ ] 2. ...
```

- Einheiten klein (je eine abgeschlossene, pruefbare Aenderung, ideal ein Commit).
- Reihenfolge so, dass frueh etwas Pruefbares entsteht (Test zuerst, dann Umsetzung).
- Riskanteste Einheit benennen. Direkt nach ihrer Umsetzung, vor dem Abhaken, den Agenten
  `harness-stille-fehler` auf ihre Aenderungen ansetzen, nicht erst beim Abschluss. Auslassen nur
  bei reinen Oberflaechen-, Text- oder Konfigurationsaenderungen.
- Letzte Einheit: Gesamt-Checks + `/harness-abschluss`.
- Vorher pruefen: Unter `## Plan` darf kein Plan eines frueheren Vertrags mehr stehen (sonst nach
  `## Archiv` verschieben). Die Harness liest nur den ersten `###`-Abschnitt, alte `[x]`-Zeilen
  davor oder darin loesen sonst Fehlalarme am Haltepunkt aus.
- Bei Oberflaechen-Aufgaben eine Einheit "Screenshot-Durchlauf am Geraet" einplanen.

## 5. Vorlegen und auf Freigabe warten
Dem Nutzer kompakt zeigen (keine ganzen Dateien):

```
Ziel:        ...
Ergebnis:    ...
Scope:       ...            Nie: ...
Fertig wenn: ...
Checks:      <befehl> -> jetzt Exit <n> (<kurz warum>)
Haltepunkte: <keine | jede Einheit | nach 2, 4> (<Begruendung des Vorschlags>)
Plan:        1. ... | Beleg: ...   (riskanteste Einheit mit "⚠" markieren)
             2. ...   (Haltepunkte im Plan mit "⏸" markieren)
Annahmen:    ...            Offene Fragen: ...
```

Dann fragen, ob es so passt oder was geaendert werden soll - und **den Zug beenden**.
Nicht weiterarbeiten, nicht "in der Zwischenzeit schon mal" etwas umsetzen.

## 6. Korrekturen einarbeiten
Aenderungswuensche in CONTRACT.md und Plan uebernehmen, die geaenderten Punkte erneut zeigen
und wieder fragen. So lange, bis der Nutzer ausdruecklich zustimmt ("passt", "ja", "los").
Ein "mach mal" ohne Bezug auf den gezeigten Stand ist keine Freigabe - dann nachfragen.

## 7. Aktivieren
Nach der Freigabe `status: aktiv` setzen. Die Harness fragt dafuer noch einmal per
Berechtigungsdialog nach - das ist die harte Freigabe und gewollt. Unter "Aktuell" in
PROGRESS.md eine Zeile zum Vertrag eintragen, dann mit Einheit 1 beginnen.

## Danach gilt
- Schreiben ausserhalb von `scope` und in `nie` wird verweigert.
- Nach jeder Einheit in dieser Reihenfolge: Beleg laufen lassen, PROGRESS pflegen, committen
  (falls git), **dann** im Plan abhaken (`[x]`). Das Abhaken ist das Signal fuer die Harness.
- Ist die Einheit ein Haltepunkt, sperrt die Harness ab dem Abhaken weitere Aenderungen.
  Dann kurz berichten (was erledigt ist, Beleg mit Exit-Code, was die naechste Einheit tut)
  und den Zug beenden. Weiter erst, wenn der Nutzer mit "weiter" (oder ja/ok/passt/los)
  antwortet. Fragen oder Korrekturen von ihm beantworten bzw. in den Plan einarbeiten - der
  Haltepunkt bleibt bis zur Freigabe bestehen.
- Eine Einheit nie halb abhaken oder das Abhaken hinauszoegern, um einen Haltepunkt zu umgehen.
- Plan aendern (Einheit ergaenzen, teilen, streichen, umsortieren) ist erlaubt, aber unter
  "Entscheidungen" begruenden und dem Nutzer im naechsten Bericht nennen. Aendert sich dabei
  Ziel, Scope oder fertig_wenn, braucht es eine Vertragsaenderung (fragt die Harness nach).
- Beim Beenden laufen die Checks (Stop-Gate). Abschluss ueber `/harness-abschluss`.
