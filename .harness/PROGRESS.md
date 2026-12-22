# PROGRESS

> Gedaechtnis ausserhalb des Kontextfensters. Was hier nicht steht, ist nicht passiert.
> Nach jeder fertigen Einheit aktualisieren. Eine frische Sitzung muss allein hieraus weitermachen koennen.

## Aktuell
Offen ist nur noch Einheit 5: APK aufs Handy installieren (WLAN-Verbindung noetig), danach Vertrag auf erledigt und Push nach Rueckfrage.

## Plan
<!-- Einheiten in Reihenfolge, jede klein und pruefbar: "- [x] 1. Was | Beleg: welcher Test/Check".
     Wird mit dem Vertrag entworfen und vom Nutzer freigegeben. Abhaken mit [x] (+ Commit).
     Schritte aendern/ergaenzen/streichen: unter "Entscheidungen" begruenden und dem Nutzer berichten. -->
- [x] 1. Minimum 1 fuer alle Anzahlen, abhaengige Werte mitziehen | Beleg: SettingsCatalogTest, Tests mit Wert 1
- [x] 2. BSS-Saetze je Bein einstellbar, Schalter "Split Squats bei Bein-Schock weglassen" | Beleg: DayCompositionTest
- [x] 3. Blockliste je Tagestyp (Auswahl und Reihenfolge) in der Fachlogik | Beleg: DayCompositionTest
- [x] 4. Einstellungs-Screen "Einheiten zusammensetzen", Heute-Ansicht folgt der Reihenfolge | Beleg: AppSmokeTest
- [x] 4b. Satzblock speichern (Tabelle set_log, DB v2), ausfuehren, im Verlauf und Export | Beleg: SetLogMigrationTest
- [ ] 5. BAU-STATUS.md, check.ps1, Pruefer (/harness-abschluss), APK installieren | Beleg: check.ps1 Exit 0

## Erledigt
- 22.12.2026: Einheiten 1-4b, Commits 7ecdbbd..d09019a. check.ps1 Exit 0 (JAVA_HOME auf JDK 17), Pruefer: BESTANDEN.

## Entscheidungen
- 22.12.2026: Nutzer waehlte "Mit freiem Satzblock" (Freigabe inkl. dieser Erweiterung).
- Satzbloecke bekommen eine eigene Tabelle set_log (DB v2 mit Migration). Ein reiner Status haette Teilstaende
  verloren und im Verlauf nichts angezeigt.
- Zusammenstellung wird mit Gueltig-ab-Datum gespeichert, sonst aendert sich der Erledigungsgrad alter Tage.
- Einheiten 1-4b haengen an denselben Dateien und wurden in einem Commit geliefert statt je Einheit.

## Sackgassen

## Blockiert
