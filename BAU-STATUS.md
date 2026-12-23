# BAU-STATUS – Trainingsplan-App „Dreckige Methode der Sowjets"

Stand: 23.12.2026 · Grundlage: `Pflichtenheft.md` (v1.1), `Lastenheft.md` (v1.4) · App-Version `0.9.1` (versionCode 7)

## M8 Robustheit + Wunsch-Umfang (/PF9090/) – 22.11.2026

### Ergebnis

| Prüfung | Ergebnis |
|---|---|
| `gradlew assembleDebug test assembleRelease --offline` | grün – 277 Tests (domain 231, data 21, app 25; 323 Ausführungen inkl. Release-Varianten), 0 Fehler |
| APKs | `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/release/app-release-unsigned.apk` (R8; **signiert** als `app-release.apk`, sobald eine lokale `keystore.properties` existiert – siehe „Release-Signatur") |
| DB-Schema | unverändert **v1** (eigene Übungen/Stufen nutzen `exercise`/`exercise_stage` mit `is_builtin = 0`, Wellen-Hinweis einen internen Einstellungsschlüssel) → keine Migration |
| Neue Abhängigkeiten / Berechtigungen | keine (Glance liegt nicht im Gradle-Cache → Widget mit `AppWidgetProvider`/`RemoteViews`; `ShortcutManagerCompat` aus androidx.core 1.13.1). ManifestPermissionTest unverändert grün |

Neue Tests:

| Modul | Testklasse | Inhalt |
|---|---|---|
| `:core:domain` | `diag/ErrorLogTest` | Eintragsformat (Zeit, Art, Thread, Nachricht, Stacktrace), Rotation nach `crash.1.txt` bei Grenze, übergroßer Eintrag gekürzt, Standard 256 KB, Leeren, 8 parallele Schreiber ohne Verlust |
| `:core:domain` | `M8Test` | Widget-Zustand (Tagestyp, „erledigt/Ziel", nächste Erinnerung nur bei offenen Sätzen + Erinnerungen an, Zeilenbegrenzung, ausgelassen, Ruhetag/Pause nur Status), Tempo-Zyklus (runter/unten/hoch, Zyklus `down+pause+1`, mehrere Zyklen, `pause = 0`, Stillstand, Einstellungen), eigene Übungen/Stufen (Validierung 1–40 Zeichen, Eindeutigkeit je Bewegung über angezeigten Namen, erste Stufe = aktuelle Stufe + sofort abhakbar, eingebaut umbenennen/deaktivieren aber nicht löschen, Löschen vs. Deaktivieren nach Protokollbezug, Stufen anfügen/verschieben/umbenennen, aktuelle Stufe wandert beim Deaktivieren, letzte aktive Stufe bleibt, Reihenfolge-Lücken geschlossen, Übungen innerhalb der Bewegung verschieben), Wellen-Hinweis (125 %-Grenze exklusiv, nur mittel/leicht, heute zählt nicht, 14-Tage-Sperre, Use Case über echte Tagesfakten), zuletzt genutzte Aktivitätsarten |
| `:core:data` | `PreMigrationBackupTest` | Normalstart ohne Öffnen der DB (Version aus dem Dateikopf, kurze Datei sicher), Kopie nur bei `0 < user_version < Ziel`, WAL-Inhalt (auch einer noch offenen Verbindung) in der Kopie, keine Kopie bei fehlender Datei/aktueller Version, zweite Sicherung ersetzt die erste |
| `:core:data` | `M8DataTest` | eigene Übung + Stufen gegen Room (aufgeschobener FK `current_stage_id`, eindeutiger Index `(exercise_id, order_index)` beim Umsortieren, `foreign_key_check`), Löschen ohne Bezug, Deaktivieren mit Bezug (`gtg_set`), eingebaute Übung umbenennen |
| `:app` | `M8RobolectricTest` | Widget wird nach Platzierung gezeichnet, „+1" schreibt Satz mit Quelle `WIDGET`, PendingIntents je Übung eindeutig, dynamische Verknüpfungen (Reihenfolge, Text „Heute: Radfahren", Ziel `quickactivity:`), ungültige Art ohne Wirkung, Absturz-Handler installiert, Fehlerprotokoll schreibt/leert |
| `:app` | `AppSmokeTest` (erweitert) | Übungen → Bearbeiten → Neue Übung „Dips"/„Bank" → in Liste mit „Stufe: Bank"; Zuverlässigkeit zeigt „Fehlerprotokoll" |

### Fertig M8

- **Fehlerprotokoll (/PF3070/)**: `domain/diag/ErrorLog` (rotierend, synchronisiert, wirft nie), `platform/diag/CrashReporter` (Absturz-Handler als Erstes in `TrainingsplanApp.onCreate`, ohne DI, schreibt synchron und reicht an den System-Handler weiter). Protokolliert werden zusätzlich fehlgeschlagene Pipeline-Schritte (`PlanCoordinator.step`) und Fehler in Receivern (`runAsync`). **Zuverlässigkeit**: Karte „Fehlerprotokoll" mit Anzahl/Größe, Anzeigen (Ende der Datei), Exportieren (SAF `CreateDocument`, keine Berechtigung), Leeren mit Rückfrage.
- **DB-Kopie vor Migration (/PF4420/)**: `data/db/PreMigrationBackup` wird in `DatabaseFactory.create` vor Room aufgerufen: `user_version` lesen, bei älterer Version `PRAGMA wal_checkpoint(TRUNCATE)` und Kopie `files/backups/trainingsplan.db.v<alt>.bak` (eine Kopie, ersetzt). Greift erst mit DB v2 (Mechanismus + Test).
- **Release-Signatur (/PF2620/)**: `app/build.gradle.kts` liest `keystore.properties` (Projektwurzel oder `-PkeystoreProperties=<Pfad>`); nur wenn Datei und alle vier Schlüssel vorhanden sind, wird `signingConfigs.release` angelegt und genutzt. `.gitignore` schließt `keystore.properties`, `*.jks`, `*.keystore` aus. Es wurde **kein** Keystore erzeugt.
- **Widget „Heute" (/PF2510/, /PF6490/)**: `platform/widget/TodayWidget.kt` – `TodayWidgetProvider` (nicht exportiert, `updatePeriodMillis = 0`, 3×2, anpassbar bis ca. 4×3) und `WidgetUpdater` (Pipeline-Schritt 5, ohne platzierte Widgets keine Arbeit). Inhalt aus reinem `domain/widget/WidgetSnapshot`: Tagestyp-Band (Text + Farbe, „· Deload"), „5 von 16 Sätzen · Nächste Erinnerung 15:00" bzw. „Tagesziel erreicht", je Übung „3/8" + Taste „+1" (bis 3 Zeilen, „+N weitere in der App"), Ruhetag „Heute keine verteilten Sätze", Pause „PAUSIERT". „+1" = expliziter Broadcast → `LogGtgSetUseCase(source = WIDGET)` → `PlanCoordinator.run()` (Erinnerungsplanung und Widget aktualisiert). Tipp auf das Widget öffnet **Heute**.
- **Tempo-Variante (/PF5490/, /LF371/)**: `domain/density/TempoCycle` (Signale „runter" 0 s, „unten" nach `down`, „hoch" nach `down+pause`; Zyklus `down+pause+1` s) aus der laufenden Timerzeit ohne Pausen. `WorkoutTimerService` spielt die Signale über `TempoSignal` (ein wiederverwendeter `ToneGenerator`, freigegeben beim Dienstende); maßgeblich ist `density_block.tempo_enabled` des Blocks. **Dichteblock** zeigt „Tempo 3-2" und die aktuelle Phase groß (RUNTER/UNTEN/HOCH). Nebenbei: `SignalPlayer.preWarning` gibt seinen `ToneGenerator` jetzt frei.
- **Eigene Übungen/Stufen (/PF5580/, /PF6310/, /PF7750/)**: `ExerciseCatalogUseCase` + `ExerciseCatalogRepository` (Impl. `ExerciseCatalogRepositoryImpl`, Protokollbezüge generisch über alle Spalten `*exercise_id`/`*stage_id` anderer Tabellen). **Übungen** → „Bearbeiten": Neue Übung (Name, Bewegung, erste Stufe, „Für verteilte Sätze"), Umbenennen, Nach oben/unten, (De)aktivieren, Löschen (eigene; mit Protokollen → deaktiviert + Hinweis). **Übungsdetail** → „Bearbeiten": Stufen hinzufügen (als schwerste), umbenennen, verschieben, (de)aktivieren, löschen.
- **Wellen-Hinweis (/PF5690/, /LF466/)**: `domain/hint/WaveHint.kt` (`WaveHintPolicy` rein, `WaveHintUseCase` liest Tagesfakten der letzten 14 Tage). **Heute** zeigt die Karte „Wellen sind Absicht" mit Text nach /PF5690/, Anzahl der Tage, „Verstanden" (sperrt 14 Tage, interner Schlüssel `hint.wave.shownAt`) und „?" (Hilfe-Abschnitt Wellen).
- **Dynamische App-Verknüpfungen (/PF6470/)**: `domain/activity/RecentActivityTypes` + `platform/shortcut/ActivityShortcuts` (Pipeline, nur bei Änderung gesetzt). Verknüpfung „Heute: Radfahren" öffnet die App mit `quickactivity:<id>` → `MainViewModel.quickActivity` legt den Eintrag an (ID geprüft, Extra verbraucht, nicht erneut nach Drehen) und springt nach **Heute** (Absenkungs-Banner mit Rückgängig) + kurzer Hinweis.
- **Termin verschieben auch in Heute (/PF5760/)**: Terminkarte in **Heute** hat „Verschieben" (gleicher Dialog `MoveAppointmentDialog` und `MoveAppointmentUseCase` wie in **Woche**) – Abweichung 45 aufgehoben.

### Abweichungen / Annahmen M8

56. **Fehlerprotokoll**: „max. 256 KB, rotierend" = je Datei 256 KB, eine Rotationsdatei `crash.1.txt` (zusammen ≤ 512 KB); Einträge > 16 000 Zeichen werden gekürzt. Export im Zuverlässigkeits-Screen als Textdatei (SAF). Die Snackbar „Konnte nicht speichern – erneut versuchen" mit Rollback (/PF3070/ erster Satz, /PF3040/) ist weiterhin nicht allgemein umgesetzt (QS-Lücke).
57. **Widget ohne Glance** (nicht im Gradle-Cache, keine neue Abhängigkeit): `AppWidgetProvider` + `RemoteViews`, höchstens 3 Übungszeilen (keine Liste ohne `RemoteViewsService`). Bandfarben fest aus der kontrastreichen hellen Palette (/PF6020/, weiße Schrift ≥ 4,5 : 1) – unabhängig von /LE900/ und Dunkelmodus. Provider `exported="false"` (aktuelle Plattform-Doku). Die Wunsch-Kacheln „Heute: Radfahren/Schwimmen" im 4×3-Format sind **nicht** gebaut (stattdessen dynamische App-Verknüpfungen). Auf dem Gerät nicht geprüft (kein Gerät/Emulator).
58. **DB-Kopie vor Migration**: Ablage unter `files/backups/` (wie die Import-Sicherungen); ein Fehler beim Sichern verhindert den Start nicht. Der **Wiederherstellungsmodus** nach fehlgeschlagener Migration fehlt (bekannte Lücke). DB bleibt v1, der Mechanismus wird erst mit v2 wirksam.
59. **Eigene Übungen/Stufen**: Sortieren über „Nach oben/Nach unten" statt Ziehen & Ablegen. Neue Übungen sind nie dichteblock-fähig (Dichteblock-Auswahl bleibt nach /PF5040/), GtG-fähig nach Wahl, Max-Test nur für GtG-fähige. Eindeutigkeit des Namens je Bewegung über den **angezeigten** Namen (eingebaute `res:`-Namen werden aufgelöst), ohne Groß-/Kleinschreibung. Kurzbeschreibung/Technikhinweise eigener Stufen bleiben leer (nicht editierbar). Deaktivieren der aktuellen Stufe wechselt auf die nächstleichtere (sonst nächstschwerere) aktive Stufe als Stufenwechsel `MANUAL` **ohne** Max-Test-Anforderung. Eine deaktivierte Übung verschwindet aus verteilten Sätzen und Auswahllisten; ist sie im Wochenplan als Schock-/Dichteblock-Übung eingetragen, bleibt der Eintrag bestehen (Wochenplan manuell ändern). Umbenennen eingebauter Einträge überschreibt den `res:`-Schlüssel durch Klartext (Gruppe zurücksetzen stellt ihn nicht wieder her).
60. **Release-Signatur** nur als Gradle-Konfiguration; signierter Build ungeprüft, da bewusst kein Keystore erzeugt wurde.
61. **Tempo-Variante**: Bei `pause = 0` fallen „unten" und „hoch" zusammen → nur „hoch". Signale als kurze Töne (runter kurz, unten Doppelton, hoch lang) über `STREAM_ALARM` mit /LE954/-Lautstärke, unabhängig von /LE962/ (Signalart Pausenende). Gespeichert wird nur `tempo_enabled` im Block; die Sekundenwerte kommen aus den aktuellen Einstellungen. Nach einem Prozessneustart mitten im Block werden keine verpassten Signale nachgeholt.
62. **Wellen-Hinweis**: Fenster = 14 Tage **vor** heute; „mehr als 125 %" bezogen auf die **Summe** aller GtG-Sätze bzw. -Ziele des Tages; zusätzlicher Block = abgeschlossene Leiter- oder Schock-Einheit (≥ 1 Satz) an mittlerem/leichtem Tag; Ruhe-, schwere und pausierte Tage zählen nie. Anzeige als Karte in **Heute** (keine Benachrichtigung); „höchstens einmal je 14 Tage" zählt ab „Verstanden" – bis dahin bleibt die Karte sichtbar.
63. **Termin verschieben in Heute**: verschiebt den heutigen Termin (Zieldatum ≥ heute, ±7 Tage); Rückgängig wie bisher über „wieder einsetzen".
64. **Dynamische Verknüpfungen**: „zuletzt genutzt" = jüngster Anlagezeitpunkt eines Eintrags der letzten 180 Tage; nur aktive Arten, leer bei ausgeschalteten Fremdeinheiten (/LE970/). Ein Tipp führt die Schnellaktion **ohne Rückfrage** aus (wie die Kachel in Heute); Rückgängig über das Absenkungs-Banner bzw. die Fremdeinheiten-Liste (der Snackbar-„Rückgängig" aus Heute entfällt hier). Angeheftete Verknüpfungen auf gelöschte/inaktive Arten bewirken nichts.
65. **Sprungziele aus Intents** werden jetzt nach der Verarbeitung aus dem Intent entfernt und bei Neuerstellung der Activity (`savedInstanceState != null`) nicht erneut ausgeführt.
66. **„Neue Übung"** ist ein Formular direkt in der Bearbeiten-Liste (kein Dialog): ein `AlertDialog` mit Textfeldern wurde unter Robolectric nie „idle" (Compose-Test-Abbruch), Umbenennen/Stufe hinzufügen nutzen weiterhin kleine Dialoge (wie der vorhandene Satzgrößen-Dialog) und sind daher nur kompiliert, nicht im Smoke-Test bedient.

### Release-Signatur einrichten (/PF2620/) – Anleitung für den Auftraggeber

1. Keystore **außerhalb** des Projektordners anlegen (Passwort aus dem Passwortmanager, nicht im Klartext speichern):
   ```powershell
   & 'D:\Tools\jdk-17.0.21+9\bin\keytool.exe' -genkeypair -v -keystore D:\Sicher\trainingsplan-release.jks `
     -alias trainingsplan -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Trainingsplan, C=DE"
   ```
   (Pfad frei wählbar; `keytool` fragt Keystore- und Schlüsselpasswort interaktiv ab.)
2. Zwei Sicherungskopien der `.jks`-Datei an getrennten Orten ablegen (z. B. verschlüsselter USB-Stick + Passwortmanager-Anhang). Ohne diesen Schlüssel sind Updates nur per Neuinstallation + Export/Import möglich.
3. In der Projektwurzel `keystore.properties` anlegen (wird von `.gitignore` ausgeschlossen, nie einchecken):
   ```properties
   storeFile=D:/Sicher/trainingsplan-release.jks
   storePassword=…
   keyAlias=trainingsplan
   keyPassword=…
   ```
   Alternativ an einem anderen Ort ablegen und mit `.\gradlew.bat assembleRelease -PkeystoreProperties=D:/Sicher/keystore.properties` angeben.
4. `.\gradlew.bat assembleRelease --offline` → `app\build\outputs\apk\release\app-release.apk` (signiert). Ohne Datei entsteht wie bisher `app-release-unsigned.apk`.
5. `versionCode` in `app/build.gradle.kts` vor jedem verteilten Build erhöhen (jetzt 5).

## Änderung 23.12.2026 (0.9.1)

- **Fehler behoben:** Die im Dichteblock bzw. in der Schockmethode gewählte Übung wird jetzt für den Tag gespeichert und erscheint in **Heute** (vorher nur im Screen gemerkt).
- **Listen-Einstellungen:** Die Platzhalter „folgt in einem späteren Meilenstein" sind durch Verknüpfungen zu den Editoren ersetzt (Wochenplan bzw. Übungen); Programm-Startdatum ist unter Wochenplan änderbar.

## Änderung 22.12.2026: Einheiten selbst zusammensetzen (Version 0.9.0)

- **Einstellungen → Wochenplan → Einheiten zusammensetzen**: je Tagestyp (schwer, mittel, leicht) Bausteine wählen, sortieren, entfernen und eigene Satzblöcke (Übung, Sätze, Wdh., Pause) anlegen. Gilt ab dem Tag der Änderung; vergangene Tage behalten ihren Stand (`domain/plan/DayComposition`). Ohne eigene Auswahl bleibt alles wie bisher.
- **Satzblock**: Satz für Satz abhaken, Pausentimer mit Signalton, letzter Satz zurücknehmbar; erscheint im Tagesverlauf und in JSON-/CSV-Export. Neue Tabelle `set_log`, **DB-Schema v2** mit `MIGRATION_1_2`.
- **Split Squats**: Sätze je Bein einstellbar, Regel „nach Bein-Schock weglassen" abschaltbar (beides in der Gruppe Leitern).
- **Minimum 1** für verteilte Sätze, Schock-Sätze und -Wiederholungen, Leiter-Anzahl und Dichteblock-Minuten; „Erfüllt ab" wird beim Senken des Satzziels mitgezogen.

## Änderung 13.12.2026: Beine nicht dreimal hintereinander

Nutzerwunsch (zu intensiv, Schock + BSS am selben Tag und danach noch Dichteblock für die Beine):
- `DayProgramBuilder`: Am schweren Tag entfällt der BSS-Block, wenn die Schock-Übung eine Beinübung ist (`jump_squat`, `depth_jump`). Mit Test.
- Standardwochenplan (nur Neuinstallation): Dienstag-Dichteblock jetzt Ziehen/Drücken im Wechsel statt Bulgarian Split Squats. Beine damit nur Mo (Sprünge) und Sa (BSS).
- **Bestehende Installation:** `WeekPlanMigration` (aufgerufen aus `PlanCoordinator.run()`) stellt den Dienstag einmalig um, aber nur, wenn er noch genau dem alten Standard entspricht (mittel, fest, Bulgarian Split Squats); eine vom Nutzer geänderte Vorlage bleibt unberührt. Das Flag liegt in den SharedPreferences `migrations` (`tuesday_upper_2026_12_13`).

## Änderungswünsche 16.11.2026 (Wartung)

Auf Wunsch des Auftraggebers, bewusst abweichend vom Pflichtenheft (Änderung der Werte aus /LE320/, /LE330/):

1. **Mindestabstand** zwischen zwei Sätzen (`gtg.minGapMin`, /LE330/): Wertebereich 2–120 min (vorher 10–120), Standard unverändert 15.
2. **Tagesziel verteilte Sätze** (`gtg.targetSets`, /LE320/): Wertebereich 2–12 (vorher 5–12), Standard jetzt 5 (vorher 8).
3. **Signalton nach Ablauf des Mindestabstands:** neuer Alarm `REQ_GAP`/`ACTION_GAP` im `AlarmCoordinator` (Next-Alarm-Prinzip). Er wird auf den frühesten Zeitpunkt gestellt, an dem eine Übung mit offenem Tagesziel wieder bereit ist, und spielt `SignalPlayer.end()` nach den Signal-Einstellungen (/LE950/–/LE962/). Nur aktiv bei eingeschalteten Erinnerungen. Auf dem Gerät noch nicht geprüft.

## M7 Soll-Umfang (Teil 4, /PF9080/)

### Ergebnis

| Prüfung | Ergebnis |
|---|---|
| `gradlew assembleDebug test assembleRelease` (offline) | grün – 243 Tests (domain 209, data 14, app 20; 277 Ausführungen inkl. Release-Varianten) |
| APKs | `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/release/app-release-unsigned.apk` (R8, **unsigniert**) |
| DB-Schema | unverändert **v1** – alle M7-Daten passen in vorhandene Spalten (`activity_entry.followup_state`, `day_adjustment.swap_group_id`, `week_override`, `appointment_exception` MOVED, `day_item_status`, `reminder_log.kind` als TEXT) → keine Migration |
| Neue Abhängigkeiten | keine; keine neuen Berechtigungen (Tonwähler `RingtoneManager.ACTION_RINGTONE_PICKER` braucht keine) |

Neue Tests:

| Modul | Testklasse | Inhalt |
|---|---|---|
| `:core:domain` | `M7Test` | Tag tauschen (Typen, Schock-/Dichteblock-Konfiguration wandert mit, Rückgängig beider Zeilen, Abstand > 7/Vergangenheit/gleiches Datum ungültig, „auf morgen", Warnungen im Ergebnis), Deload vorziehen/verschieben/rückgängig, Termin verschieben (MOVED → Anhebung, Validierung), Stoppuhr (RUNNING → DONE, Dauer gerundet ≥ 1), Nachfrage (einmalig, Antwort, „unbestätigt"), Technik-Check (Policy jeder n-te/leichter Tag, Vorschlag −1, Status je Übung, Block erledigt), Schock-Zwischenstand, Hinweis-Planung (Morgen-Hinweis inkl. Pause, Wochenauswertung inkl. ganz pausierter Woche, Max-Test-Erinnerung 3×, Nachfrage inkl. Nachholen ≤ 12 h, zusammenfallende Ereignisse), Unterbrechungs-Erkennung, Monatsauswertung Dichteblock, Ersteinrichtung Startstufe + Max-Test jetzt/später, Wochenplan-Reset |
| `:core:domain` | `ImportRulesTest` | JsonMigrator-Kette (schrittweise, `formatVersion` fortgeschrieben, neuere/kaputte Versionen, fehlender Schritt), Aufzählungsprüfung je Tabelle/Spalte |
| `:core:data` | `M7DataTest` | CSV-Import aller Protokolltypen inkl. Elternsitzungen und Dubletten (2. Import alles übersprungen), unbekannter Aufzählungswert → Abbruch mit Tabelle/Zeile/Feld, `formatVersion` 2 → NEWER_VERSION, Gruppe zurücksetzen G14/G02/G13 (Seed-Werte, eigene Zeilen deaktiviert/entfernt), `week_override` setzen/löschen |
| `:app` | `AlarmRobolectricTest` (erweitert) | genau ein Hinweis-Alarm, Auslösen postet Morgen-Hinweis bzw. Wochenauswertung und protokolliert ihn, kein Doppel beim erneuten Auslösen |
| `:app` | `AppSmokeTest` (erweitert) | vollständige Ersteinrichtung (8 Schritte inkl. Max-Test-Eingabe), Tag-tauschen-Dialog, „?" springt in die Hilfe, Stoppuhr Start → Stopp → Formular |

### Fertig M7

- **Tag tauschen / verschieben (/PF5050/, /LF110/)**: `SwapDaysUseCase` (zwei SWAP-Zeilen mit `swap_group_id`, ≤ 7 Tage, ≥ heute; „Auf morgen verschieben"; Rückgängig der ganzen Gruppe; Warnungen der betroffenen Wochen im Snackbar). `PlanContext.swapPartner` → Schock-/Dichteblock-Konfiguration des Partner-Vorlagentags. UI: **Woche** „Tag tauschen" (Datumswahl), Rückgängig im Tagestyp-Dialog; **Heute** Belastungskarte „Verschieben" (/PF5740/), Rückgängig im Banner.
- **Deload vorziehen/verschieben (/PF5620/, /LF426/)**: `DeloadShiftUseCase` + `PlanRepository.setWeekOverride`; **Woche** Karte „Deload" (diese/nächste Woche, verschieben, Overrides rückgängig); Vorschlagskarte der Gelenk-Skala hat jetzt die dritte Aktion „Deload vorziehen" (/PF5660/).
- **Fremdtermin verschieben (/PF5760/)**: `MoveAppointmentUseCase` (MOVED, neues Datum ±7 Tage, Uhrzeit); **Woche** „Verschieben" je Termin, Anzeige „verschoben auf …" und am Zieldatum „(verschoben vom …)".
- **Nachfrage „fand statt?" (/PF5750/)** und **Stoppuhr (/PF5730/, /LF520/)**: `ActivityFollowupUseCase`, `StopwatchUseCase`; Benachrichtigung „Hat Schwimmen stattgefunden?" (Ja · Nicht stattgefunden ohne App-Start, Tipp öffnet das Formular); **Heute** zeigt unbestätigte Einheiten vergangener Tage mit Ja/Nein; **Stoppuhr**-Screen (Art wählen, Start, Pause/Weiter, Stopp → Formular, Verwerfen), Timer-Dienst mit aufwärts laufendem Chronometer, Wiederherstellung nach Neustart, Bildschirm an nach /LE992/.
- **Hinweis-Benachrichtigungen (/PF6450/, /PF6460/)**: `domain/hint/HintScheduler` (rein, deterministisch) + `HintPlanningUseCase`; ein Alarm `REQ_HINT` (Next-Alarm-Prinzip) für Morgen-Hinweis („Heute: SCHWER" · „Schock (Jumpsquats), Leitern, Split Squats · 8 Sätze je Übung über den Tag."; Ruhetag-Text; nicht an Pausentagen), Wochenauswertung („Deine Woche" · „6 von 7 Tagen erledigt · Dichteblock +2 Sätze …", öffnet die Auswertung der Woche; nicht bei ganz pausierter Woche), Max-Test offen (nach N, 2N, 3N Tagen; Jetzt testen · Später), Nachfrage. `HintNotifier`, Auslieferung protokolliert im `reminder_log` (neue `ReminderKind`-Werte) und dadurch nie doppelt.
- **Technik-Check (/PF5360/, /LF300/)**: `TechCheckPolicy` + `TechCheckUseCase`; Dialog (3 Ja/Nein-Fragen + Reserve 0–5) nach dem Abhaken in **Verteilte Sätze** und **Heute**, manuell je Übung; Vorschlag „Satzgröße senken" → manuelle Überschreibung; Folge-Benachrichtigung nach „Erledigt" aus der Erinnerung mit „Technik ok" (Receiver) / „Auffällig" (öffnet den Dialog direkt).
- **Monatsauswertung Dichteblock (/PF5490/)**: `DensityProgress` (erster/letzter vergleichbarer Block der letzten 28 Tage); Karte in **Fortschritt** und in der Wochenauswertung jeder vierten gezählten Woche.
- **Vollständige Ersteinrichtung (/PF6340/)**: 8 Schritte – Hinweis, Programmstart + Wochenbeginn, Wochenplan, feste Termine (Boxen: aktiv, Tage, Zeiten, Puffer), Zeitfenster + Nachtruhe, Klimmzugstange, Startstufen + Max-Tests (jetzt eintragen oder „später" = Anforderung ONBOARDING, `OnboardingStageUseCase`), Berechtigungen; „Zurück" je Schritt, überspringbar.
- **Import/Export (/PF4520/, /PF4550/, /LE915/)**: `JsonMigrator`-Kette (v1 aktuell, Mechanik getestet), Prüfung aller Aufzählungswerte (`ImportEnums`) mit Meldung „Tabelle, Zeile, Feld"; CSV-Import jetzt für **alle** Protokolltypen nach /PF4550/ (zusätzlich DICHTEBLOCK, DICHTEBLOCK_SATZ, LEITER_SPROSSE, SCHOCK_SATZ, BSS_SATZ inkl. Eltern-Sitzungen); **Daten**: Umfang je Export wählbar, bei „Zeitraum" Von/Bis + Schnellwahl 7/30/90/365 Tage.
- **Einstellungen**: Tonauswahl (/PF7950/) über den System-Tonwähler, „Standard"; Staffelung Wiedereinstieg bearbeiten (/PF7995/); **Gruppe zurücksetzen** inkl. Tabellenwerte (/PF7002/): G01 neue Standard-Vorlage „gilt ab" (/LE095/), G02 Boxen-Seed, G13 Zeitfenster/Nachtruhe-Seed, G14 Aktivitätsarten-Seed; eigene Zusatzzeilen nach Rückfrage deaktiviert (G13: entfernt) – `ResetSettingsGroupUseCase`, `SettingsRepository.resetGroup(group, deactivateCustomRows)`.
- **„Erinnerungen waren unterbrochen" (/PF5950/)**: `ReminderInterruption` (fehlender DAY_ROLLOVER-Eintrag im `reminder_log`) → Banner in **Heute** mit „Prüfen"/„Ausblenden".
- **Kontextbezogene „?"-Sprünge (/PF6330/)**: `HelpTopic`/`HelpButton`/`LocalOpenHelp`, `HelpRoute(topic)` scrollt zum Abschnitt und hebt ihn hervor; „?" in Heute, Woche, Wochenplan, Verteilte Sätze, Schock, Leitern, Dichteblock, BSS, Fremdeinheit, Stoppuhr, Pause, Daten. Neue Abschnitte Technik-Check, Tag tauschen/Deload, Erinnerungen.
- **Zähler eines laufenden Schock-Satzes sofort gespeichert (/PF3060/)**: `ShockLiveCounterUseCase` (jeder Tipp), Wiederherstellung beim Öffnen.
- **Banner „Absenkung zurückgenommen" nennt die Aktivität** (Anhang C: „Radfahren hat nicht stattgefunden – Tagestyp wieder schwer.").

### Abweichungen / Annahmen M7

39. **Ein Hinweis-Alarm** für alle Hinweisarten (`AlarmCoordinator.REQ_HINT`); Zeitpunkte sind deterministisch aus den Fakten berechnet, Doppelzustellung wird über `reminder_log` (Art + Sollzeitpunkt) verhindert. Neue `ReminderKind`-Werte MORNING_HINT, WEEKLY_REVIEW, MAX_TEST, FOLLOWUP (TEXT-Spalte, kein Schemawechsel). Verpasste Hinweise werden nicht nachgeholt (/PF5940/), Ausnahme: Nachfrage bis 12 h.
40. **Max-Test-Erinnerung** zur Uhrzeit des Morgen-Hinweises an den Tagen `Anforderung + k·N` (k = 1…3, /LE270/), auch wenn der Morgen-Hinweis aus ist; nicht an Pausentagen. „Später" blendet nur aus (nächste Runde nach N Tagen).
41. **Wochenauswertung**: ausgewertet wird die Woche des Auswertungstags, wenn er mindestens der 6. Tag der Woche ist, sonst die Vorwoche (z. B. „Montag 08:00" → Vorwoche). Text: „erledigt" = Tag mit 100 % oder Ruhetag, Bezug = nicht pausierte Tage; Dichteblock-Differenz = Summe gültiger Sätze ggü. Vorwoche.
42. **Stoppuhr-Benachrichtigung** über den vorhandenen Timer-Dienst (Kanal `timer_ongoing` statt `activities`, Titel generisch „Stoppuhr" statt „Radfahren läuft"); kein Wake-Lock; Dauer bleibt bis zum Stopp leer.
43. **Tag tauschen**: neue Typen = effektive Typen beider Tage beim Tausch; ein erneuter Tausch überlagert (jüngste SWAP-Zeile gilt). Der Plan-Kontext lädt Anpassungen ±7 Tage. Blöcke des ursprünglichen Typs eines getauschten Tages erscheinen unter „Entfallen" (manuell startbar).
44. **Deload vorziehen** nur für laufende/nächste Woche, **verschieben** nur für eine berechnete Deload-Woche ab der laufenden Woche; „Deload vorziehen" auf der Gelenk-Karte nimmt die laufende, sonst die nächste Woche.
45. **Termin verschieben**: Zieldatum höchstens ±7 Tage (Sperrintervalle laden Ausnahmen ±7 Tage); ~~nur in **Woche** (Heute bietet weiterhin Aussetzen)~~ – seit M8 auch in **Heute** (63).
46. **Technik-Check**: Status je Übung als `day_item_status` `TECH_CHECK:<id>`; /LE340/ = „aus" unterdrückt nur die periodische Abfrage, der einmalige Check an leichten Tagen bleibt (Block TECH_CHECK). Reserve als `self_assessment AFTER_SESSION` (ref GTG) statt `gtg_set.rir`. Die Folge-Benachrichtigung erscheint zusätzlich zur Bestätigung (eigene ID, still).
47. **Schock-Zwischenstand** im internen Schlüssel `shock.liveCounter` statt als unvollständiger `shock_set` (`ended_by` ist Pflicht, die Satzanzahl steuert den Ablauf); wird im JSON-Export mitgeführt.
48. **Unterbrechung** = kein DAY_ROLLOVER-Eintrag für heute (> 3 h nach 00:00:30), sofern früher einer existierte – wird auch nach ausgeschaltetem Gerät gemeldet; Banner wegklickbar bis zum nächsten App-Start.
49. **Ersteinrichtung**: Schritte 2–5 werden beim „Weiter" gespeichert (Wochenplan „gilt sofort"), Stufen/Max-Tests beim Abschluss; Ziehen-Stufe folgt ausschließlich aus „Klimmzugstange vorhanden?"; im Zeitfenster-Schritt nur die vorhandenen Fenster „Alle Tage" + Nachtruhe (weitere über den Tabellen-Editor).
50. **Gruppe zurücksetzen G13**: Zeitfenster/Ruhezeiten haben keine Aktiv-Spalte → eigene Zeilen werden nach Rückfrage **entfernt** statt deaktiviert.
51. **CSV-Import**: fehlende Eltern-Sitzungen (Leiter, Schock, BSS) werden als abgeschlossen angelegt (oberste Sprosse/Sätze = Maximum der importierten Zeilen) und nicht im Bericht gezählt; DICHTEBLOCK_SATZ verlangt einen vorhandenen bzw. vorher importierten Block.
52. **Aufzählungsprüfung**: unbekannte Werte brechen den Import ab (vorher Fallback im Betrieb); nicht geprüft werden Zahlenspalten wie `week_template_day.day_of_week`.
53. **Benachrichtigungs-IDs** der Hinweise ab 30001, Nachfrage 10000+, Technik-Check 20000+ (Satz-Erinnerungen belegen 2000–6095).
54. **„Einheit verschieben" auf der Belastungskarte** (/PF5740/) öffnet keinen Tauschdialog, sondern tauscht sofort heute ↔ morgen („Auf morgen verschieben", /PF5050/) – ein Tipp, Warnungen im Snackbar, Rückgängig über das Banner. Andere Tauschpaare über **Woche → Tag tauschen**.
55. **Max-Test-Erinnerung**: Text nach Anhang C („Nach der Deload-Woche: Liegestütze und Rudern neu testen.") nur, wenn alle fälligen Anforderungen aus einem Deload stammen; sonst „Bitte neu testen: …".

## M5–M6 (Teil 3)

### Ergebnis

| Prüfung | Ergebnis |
|---|---|
| `gradlew assembleDebug test assembleRelease` | grün – 213 Tests (domain 185, data 10, app 18; 241 Ausführungen inkl. Release-Varianten) |
| APKs | `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/release/app-release-unsigned.apk` (R8, **unsigniert**) |
| DB-Schema | unverändert **v1** (nur neue DAOs/Abfragen) → keine Migration |
| Neue Abhängigkeit | `androidx.work:work-runtime-ktx:2.9.1` (einmalig von Google Maven geladen; `ACCESS_NETWORK_STATE` per `tools:node="remove"` entfernt, ManifestPermissionTest grün) |

Neue Tests:

| Modul | Testklasse | Inhalt |
|---|---|---|
| `:core:domain` | `AdjustmentReconcilerTest` | Schnellaktion senkt 1 Stufe + „entfällt ersatzlos" (Schock/Leitern/BSS als DROPPED, manuell startbar), Rückgängig bleibt bestehen, Löschen → superseded, geplante Einheit → NOT_HAPPENED → DONE reaktiviert dieselbe Zeile, /LE987/ aus, Modus SUGGEST/OFF + Vorschlag übernehmen, mehrere Einheiten = Minimum, Untergrenze leicht/Ruhe, Ruhetag/Vergangenheit unberührt, Anhebung bei Aussetzen/Wiedereinsetzen/erneut Aussetzen + Rückgängig, unterdrückt durch Fremdeinheit bzw. anderen Termin, Stufen/Obergrenze/OFF, Ruhetag nie angehoben, Vorrang Pause > manuell > Absenkung > Anhebung > Plan |
| `:core:domain` | `WarningEngineTest` | Standardwoche ohne Warnung, zwei schwere Tage auch über die Wochengrenze, harte Fremdeinheit zählt (/LE982/), SHOCK_LIMIT als Warnung (abgeschlossene + geplante), kein Ruhetag inkl. /LE984/, schwer am Termintag, Reserve 0, **keine Gesamtbelastungsgrenze** (14 harte Einheiten → keine Warnung), Pause unterdrückt, Lebenszyklus OPEN/RESOLVED/wieder OPEN/IGNORED |
| `:core:domain` | `PauseTest` | Pause stoppt Programm und Erinnerungen, Überlappung, Beenden am Starttag löscht, Staffelung 3/4/10/12 Tage, Wiedereinstieg übernehmen → REDUCED 50 % 7 Tage + REENTRY-Max-Tests, Faktor wirkt (GtG 8 → 4), reduzierter Modus (Schritte, ein aktiver, Pause hat Vorrang), Ablehnen, Max-Test-Anforderung nach Deload beim Tageswechsel (idempotent) |
| `:core:domain` | `StatsTest` | Erledigungsgrad (GtG/m, abgebrochen 0,5, Ruhetag null), Cache + Verlauf, Summen/Reihen (Stufenwechsel-Markierung, Zeitraum), Statistik je Aktivitätsart, wirksame Belastung, Belastungsabgleich (Vortag, Ersatzübung, NOT_HAPPENED), Block ersetzen/Volumen 50 % |
| `:core:domain` | `CsvCodecTest` | RFC-4180-Escaping, BOM/Kommentar/Kopf, Rundreise, fremde/neuere Dateien, Dezimaltrenner, camel/snake |
| `:core:data` | `TransferAndAdjustmentTest` | Reconciler gegen Room (UQ, idempotent, superseded), Anhebung, Warnung NO_REST_DAY gespeichert, Erledigungsgrad-Cache, Pause; Export JSON (Defaults ausgeschrieben) + CSV, Alle Daten löschen (Seed neu, Ersteinrichtung), Vollimport (Einstellungen zurück), CSV-Zusammenführen (übersprungen), fremde Datei und ungültige Zeile → Abbruch ohne Änderung |
| `:app` | `AppSmokeTest` (erweitert) | Verlauf Kalender/Liste/Diagramme; Fremdeinheit erfassen + speichern, Pause-Screen, Daten, Hilfe; Heute mit Schnellaktions-Zeile |

### Fertig M5 Fremdeinheiten & Anpassungen (/PF9060/)

- **Fachlogik**: `activity/ActivityLoad.kt` (`ActivityLoad` /PF5720/, Anstrengung→Intensität; `LoadConflictDetector` /PF5740/ inkl. Ersatzübungen), `adjust/AdjustmentReconciler` (/PF5770/–/PF5790/, rein, idempotent über Schlüssel date/cause/trigger_ref: einfügen, reaktivieren/aktualisieren, superseded; undone nie neu), `pause/PausePolicy` (Überlappung, Beenden, Staffelung, offener Wiedereinstieg), `warning/WarningEngine` (CONSECUTIVE_HEAVY, SHOCK_LIMIT, NO_REST_DAY, HEAVY_ON_APPOINTMENT_DAY, ZERO_RIR + Lebenszyklus), `DayProgramBuilder` liefert `dropped` (entfallene Blöcke) und berücksichtigt `override_exercise_id`/`volume_pct`. Use Cases `ActivityUseCases.kt` (Speichern/Planen, Schnellaktion, Letzte duplizieren, Status/Löschen, Erholungshinweis /LF532/, Aktivitätsarten, Block anpassen, `ReconcileAdjustmentsUseCase`, Banner-Aktionen Rückgängig/Vorschlag), `PauseUseCases.kt` (Pause/Reduziert starten, beenden, Wiedereinstieg, `MaxTestPlanning`), `WarningUseCases.kt`, `DayRolloverUseCase` erzeugt AFTER_DELOAD-Anforderungen (Retest nach jeder Deload-Woche).
- **Pipeline**: `PlanCoordinator.run()` = Reconciler → TrainingDay-Cache → Erledigungsgrad (heute/gestern) → Warnungen → Alarme. **Abweichung 26 behoben**: Tageswechsel-Alarm, `SystemEventReceiver`, `NotificationActionReceiver`, App-Start, Vordergrund und Worker laufen über `PlanCoordinator.run()` (`PlatformEntryPoint.planCoordinator()`).
- **App**: **Fremdeinheit erfassen/planen** (Kacheln, Dauer-Schnellwahl, Intensität bzw. 1–10, Datum/Uhrzeit/„unbekannt", Strecke nach /LE994/, Notiz, Letzte duplizieren, Bearbeiten: erledigt/nicht stattgefunden/löschen, Liste gestern…+14 Tage), **Aktivitätsarten verwalten** (Profil 5×4, Dauer, Intensität, Puffer, Absenkung, Farbe, aktiv; Löschen nur ohne Einträge), **Pause & Anpassung** (Pause bis-ich-es-beende/3 Tage/1 Woche/Zeitraum + Grund, reduzierter Modus 25–100 %, Wiedereinstieg-Karte Übernehmen/Anpassen/Ablehnen, Pausenverlauf, Liste der Tagesanpassungen mit Rückgängig). **Heute**: Schnellaktions-Zeile „Heute: Fremdeinheit" (ein Tipp, Snackbar mit Rückgängig = Eintrag löschen), Banner Absenkung/Anhebung/Vorschlag/zurückgenommen, Pausenbanner mit „Pause beenden", Banner reduzierter Modus, Fremdeinheiten des Tages mit Belastungshinweis, Belastungskarte am Block (Übung ersetzen / Volumen senken / wie geplant), Warnkarten (Verstanden / Nicht mehr zeigen), eingeklappte „Entfallen"-Liste mit „Trotzdem starten". **Woche**: Fremdeinheiten je Tag, Erledigungsgrad, Warnmarke, Warnliste, Wochenübersicht Fremdbelastung mit Vorwoche (/LF536/, nur Information), Schnellaktion.

### Fertig M6 Verlauf, Auswertung, Daten (/PF9070/)

- **Fachlogik**: `stats/Stats.kt` (`CompletionCalculator` /PF5860/, `Summaries`/`PeriodSummary`, `ActivityTotals`, `ProgressSeries` /PF5880/, `ActivityStats`), `transfer/TransferFormat.kt` (Format-Konstanten, `CsvCodec`, `ImportException`), Use Cases `StatsUseCases.kt` (Protokolle eines Zeitraums, Verlauf, Erledigungsgrad-Cache, Gelenk-Skala, Wochennotiz), `DataUseCases.kt` (`DataTransferUseCase`, `BackupReminderPolicy`).
- **Daten**: DAOs `ActivityDao`, `WarningDao`, `AssessmentDao`, Zeitraum-Abfragen der Sitzungen, `reminder_log`-Bereinigung; `DataTransferRepositoryImpl`: generischer JSON-Export aller Tabellen außer `timer_state`/`reminder_log` (Spalten camelCase, alle Einstellungen inkl. Defaults, Umfang FULL/RANGE/LOGS_ONLY), CSV-Langformat mit allen 14 Typen (inkl. FREMDEINHEIT), Import mit Vorschau, Validierung (Tabelle/Spalte/Pflichtfeld/Typ mit Meldung „Tabelle, Zeile, Feld"), automatischer Sicherung `files/backups/pre-import-*.json` (letzte 3), einer Transaktion mit `foreign_key_check` (FULL = Ersetzen, sonst Zusammenführen mit übersprungen/verworfen), CSV-Import (SATZ_VERTEILT, MAX_TEST, FREMDEINHEIT, SELBSTEINSCHAETZUNG, TAG-Notiz), „Alle Daten löschen" (Tabellen leeren, Seed neu → Ersteinrichtung).
- **Plattform**: `work/DailyMaintenanceWorker` (WorkManager, täglich: `reminder_log` > 90 Tage löschen, Tageswechsel + Pipeline als Sicherheitsnetz, Backup-Erinnerung /LE920/ über `BackupNotifier`, Kanal `hints`, öffnet Daten-Screen).
- **App**: **Verlauf** (Kalender: Monatsraster, Farbe = Tagestyp, Zahl = Erledigungsgrad, Punkt = Fremdeinheit; Liste mit „Ältere laden" je 60 Tage), **Tagesdetail** (alle Protokolle, Fremdeinheiten, Anpassungen, Notiz bearbeitbar, Fremdeinheit nachtragen), **Fortschritt** (Canvas-Diagramme je Übung: Max mit Stufenwechsel-Markierung, Satzgröße, GtG je Tag, Leiter-Wdh., Dichteblock-, Schock-Sätze; Zeitraum 4 W/3 M/1 J/alles; Tipp zeigt Wert; Statistik Fremdeinheiten je Monat), **Ruhetag-Zwischenauswertung / Wochenauswertung** (Tage, Summen mit Vorwoche, Fremdeinheiten, Warnungen, Gelenk-Skala mit Vorschlagskarte „Volumen senken"/„Stufe zurück", Hinweise nächste Woche, Notiz + Abschließen), **Tageszusammenfassung** (Ende der Kette nach BSS – **Abweichung 24 behoben**), **Daten** (Export JSON/CSV per SAF, Import mit Bestätigung und Bericht, doppelte Bestätigung + „LÖSCHEN"), **Hilfe/Glossar**. Platzhalter-Ziele aus M0–M4 werden auf die echten Screens abgebildet (`routeFor`).

## M3–M4 (Teil 2)

### Ergebnis

| Prüfung | Ergebnis |
|---|---|
| `gradlew assembleDebug test` | grün – 175 Tests (domain 150, data 8, app 17; 200 Ausführungen inkl. Release-Varianten) → `app/build/outputs/apk/debug/app-debug.apk` |
| `gradlew assembleRelease` | grün (R8 + Ressourcen-Shrinking, **unsigniert**) → `app/build/outputs/apk/release/app-release-unsigned.apk` |
| DB-Schema | unverändert **v1** (alle Tabellen existierten bereits; nur neue DAOs/Abfragen) → keine Migration nötig |

Neue Tests:

| Modul | Testklasse | Inhalt |
|---|---|---|
| `:core:domain` | `AvailabilityCalculatorTest` | 4 Fenster Mo, Boxtag Mi ohne 17:00–20:30, ausgesetzter/verschobener Termin, nur Zeit ab `now`, Nachtruhe vom Vortag, Nachtruhe über Mitternacht an **29.03.2026** und **25.10.2026**, nicht existierende/doppelte Stunde, Fremdeinheit-Puffer, laufende Stoppuhr, Einheit ohne Uhrzeit/NOT_HAPPENED, nachgetragene Einheit, Fenstermodus-Rückfall, Intervall-Differenz |
| `:core:domain` | `GtgReminderPlannerTest` | gleichmäßig (8 Sätze, Fenster, ≥ 15 min), Boxtag, `earliest` (letzter Satz / letzte Erinnerung / Schlummern), auslassen, Ziel erreicht, zu wenig Zeit („ohne Erinnerung"), keine Zeit, Zusammenlegen ≤ 10 min, feste Uhrzeiten reihum (+ Sperrzeiten), nur morgens, 5-Min-Rundung |
| `:core:domain` | `ReminderUseCaseTest` | Plan über Use Case (16 Erinnerungen, Rollover 00:00:30), aus/Ruhetag/Pause, Deload REDUCED/NORMAL/OFF (/LE958/), Sätze reduzieren Rest, Schlummern (Status bleibt; Boxpuffer → 20:30; Nachtruhe → 07:00), Termin aussetzen/wiedereinsetzen, Rollover-Nachholen, Ersteinrichtung (Klimmzugstange ja/nein → Variante, Startstufe, oberste Sprosse), Überspringen |
| `:core:domain` | `LadderEngineTest` | Pausen 6/9/12/15/35, 15 Wdh. je Leiter 1–5, beide Reihenfolgen, Position, Reduktion während Sprosse 5 → endet bei 4, Pause nach Leiterende/letzter Sprosse, Abbruch |
| `:core:domain` | `DensityShockTest` | Tipps RUNNING/PAUSED/Nachlauf 10 s, „zählt nicht", Vergleichbarkeit, Satzgröße bss 5 je Bein, Timer ohne Pausen, Schock-Zähler (Ziel → Satzende), Wochenzählung/Limit, Niedersprung nach 6 Grundlagenwochen/manuell, Ersatzübung „am längsten nicht ausgeführt" |
| `:core:data` | `DatabaseSeedTest.remindersAndSessionsAgainstRealDatabase` | Fenster/Ruhezeiten-Seed, Aussetzen (UQ ersetzt), Erinnerungsplan + `reminder_log`, Schlummern, Ersteinrichtung, Rollover, Leiter (Start, Sprosse → 6 s, Reduktion für Rest, Abschluss → DONE, aktive Daten), Dichteblock (Satzgröße 5, Satz, „zählt nicht"), `timer_state` (eine Zeile je Art) |
| `:app` | `AlarmRobolectricTest` | genau ein DAY_ROLLOVER-Alarm (+ höchstens ein Satz-Alarm), BOOT_COMPLETED plant neu, ohne Exakt-Berechtigung inexakt, Aktionen Erledigt/Später/Auslassen schreiben Daten, Aktion > 12 h ohne Wirkung, 5 Kanäle |
| `:app` | `ManifestPermissionTest` (erweitert) | vollständige Liste /PF2310/ (keine weiteren `android.permission.*`), `SCHEDULE_EXACT_ALARM` maxSdk 32, Timer-Dienst `specialUse` + Unterart, nicht exportiert |
| `:app` | `AppSmokeTest` (erweitert) | Ersteinrichtung (Klimmzugstange → Klimmzüge), Überspringen, Zuverlässigkeit, Termin-Editor, geführte Einheit des Tages (datumsabhängig: Schock bzw. Dichteblock mit Satz) |

### Fertig M3 Erinnerungen (/PF9040/)

- **Fachlogik (`:core:domain`)**: `time/Intervals.kt` (`TimeInterval`, `ZonedIntervals`: lokale Zeit → Instant nach /PF5920/, Differenz, Zuschnitt, verkettete Zeitachse), `gtg/AvailabilityCalculator` (/PF5330/ exakt: Fenster nach /LE942/ mit Rückfall auf „Alle Tage", Ruhezeiten inkl. Vortag über Mitternacht, Termin-Sperren nach Ausnahmen inkl. MOVED, Fremdeinheit-Sperren als generische `ActivityBlock`-Eingabe), `gtg/GtgReminderPlanner` (/PF5340/ EVEN/FIXED_TIMES/MORNING_ONLY, Rundung mit Nachprüfung, Mindestabstand, Zusammenlegen ≤ 10 min auf späteren Zeitpunkt), `usecase/ReminderUseCases.kt` (`ReminderPlanning` inkl. /PF5370/ und /LE940/, `ObserveReminderPlanUseCase`, `SnoozeGtgUseCase` (Status bleibt, Sperr-/Ruhezeit → Ende), `Suspend/RestoreAppointmentUseCase`, `SaveAppointmentUseCase`/`SaveReminderConfigUseCase` mit `TableValidation`, `DayRolloverUseCase` (übersprungene Tage ≤ 31), `ReminderDelayStats` /PF2430/), `usecase/OnboardingUseCases.kt`.
- **Daten**: DAOs für Termine/Ausnahmen (Ersetzen über UQ), Zeitfenster, Ruhezeiten, `reminder_log`, Fremdeinheit-Sperrsicht (liest `activity_entry` – bis M5 leer), `day_item_status` lesen, jüngste Tageszeile, Profil „Ersteinrichtung abgeschlossen".
- **Plattform (`:core:platform`)**: Manifest mit vollständiger Liste /PF2310/, `NotificationChannels` (5 Kanäle /PF6410/), `ReminderNotifier` (/PF6420/: Titel „Liegestütze – 7 Wdh.", Text „Satz 4 von 8 · Stufe …", erster Satz mit Faustregel, Aktionen Erledigt/Später (n Min)/Heute auslassen, feste ID je Übung, Gruppe, `setTimeoutAfter` bis zur nächsten Erinnerung, Bestätigung „Gezählt: …" bzw. Mindestabstand-Hinweis), `AlarmCoordinator` (Next-Alarm-Prinzip: je ein Alarm für Satz-Erinnerung und Tageswechsel 00:00:30; exakt/inexakt nach `canScheduleExactAlarms()`, `SecurityException`-Rückfall), `AlarmReceiver`, `NotificationActionReceiver`, `SystemEventReceiver` (BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED, DATE_CHANGED, Exakt-Berechtigung) – alle über `goAsync()` + `PlatformEntryPoint`, `PlanCoordinator` (/PF3050/: Debounce 300 ms, `immediate`-Ereignisse sofort; Schritte Cache → Alarme), `ReliabilityChecker`.
- **App**: `TrainingsplanApp` (Kanäle, PlanCoordinator, asynchron Timer-Wiederherstellung + Rollover + rescheduleAll), `MainActivity` (Ersteinrichtung beim ersten Start, Sprungziele aus Benachrichtigung/Verknüpfung, Vordergrund → Rollover + Neuplanung + Timer-Dienst sicherstellen), **Ersteinrichtung** (Hinweis/Datenschutz, Programmstart, „Klimmzugstange vorhanden?", Berechtigungen; überspringbar, unter Einstellungen erneut aufrufbar), **Zuverlässigkeit** (Ampel: Benachrichtigungen, exakte Alarme, Akku-Ausnahme, Kanal; Hersteller-Hilfetexte offline; Verspätung 7 Tage; nächster Alarm), **Heute** (Banner „Erinnerungen sind aus" wegklickbar, „können sich verspäten", Verspätungshinweis, „nächste Erinnerung um …", „noch N Sätze ohne Erinnerung", Termin „Heute aussetzen/wieder einsetzen", Leiste „Einheit läuft – Fortsetzen"), **Woche** (Termin je Datum ≥ heute aussetzen/wieder einsetzen), Tabellen-Editoren **Feste Termine** (aktiv, Tage, Beginn/Ende 15-Min-Raster, Puffer, weitere Termine) und **Zeitfenster und Ruhezeiten** (je Geltungsbereich nach Modus, Nachtruhe, weitere Ruhezeiten), statische App-Verknüpfung „Satz abhaken" (/PF2520/).

### Fertig M4 Geführte Einheiten (/PF9050/)

- **Fachlogik**: `model/SessionModels.kt`, `ladder/LadderEngine` + `LadderRestPolicy` (/PF5410/–/PF5430/), `density/DensityEngine` + `DensityComparison` (/PF5460/–/PF5480/), `shock/ShockEngine`, `DepthJumpUnlock` (/PF5530/), `FallbackExercisePolicy` (/PF5040/ „am längsten nicht ausgeführt", jetzt in `PlanContext` verdrahtet), `usecase/SessionUseCases.kt` (Schock, Leitern inkl. Reduktion/„weniger geschafft"/Vorwochenvergleich, Dichteblock inkl. Vergleichswert-Momentaufnahme, BSS, Reserve → Sitzung + `self_assessment AFTER_SESSION`, Blockstatus DONE, laufende Einheiten). Schreiboperationen lesen den Stand frisch aus der DB und sind per Mutex serialisiert (Doppeltipps).
- **Daten**: `SessionDao` (Room-Relationen für alle Einheiten, Vorwochen-Abfragen, letzte Ausführung je Übung, aktive Trainingsdaten), `TimerStateDao`, Repositories `SessionRepository`, `TrainingHistoryRepository`, `TimerStateRepository`.
- **Plattform**: `TimerController` (Zustand sofort in `timer_state`, `elapsedRealtime` + Wanduhr-Ende + `Settings.Global.BOOT_COUNT`, Pause/Fortsetzen/Abbruch, `setAlarmClock`-Absicherung ≥ 20 s, Wiederherstellung nach Neustart /PF2250/), `WorkoutTimerService` (FGS `specialUse`/`workout_interval_timer`, Countdown-Chronometer, Pause/Weiter, „Stopp" öffnet die App zur Bestätigung, PARTIAL_WAKE_LOCK mit Timeout Rest + 10 s, Vorwarnung Dichteblock /LE550/, Ende-Signal + Benachrichtigung), `SignalPlayer` (/LE950/–/LE954/, /LE962/; `USAGE_ALARM`; kurz-lang 200/100/600).
- **App**: Screens **Schockmethode** (Übungswahl vor Start, Niedersprung gesperrt mit „x von 6 Wochen Grundlagenarbeit" + manuelle Freischaltung mit Warnung, Technikhinweise inkl. /LE645/, /LE650/, Zähler mit Auto-Satzende, „Explosivität lässt nach", Pausentimer automatisch, Wochenlimit-Hinweis, „Leitern schon begonnen"), **Leitern** (Reihenfolge vor Start, „Leiter x von L · Sprosse r von T", Fortschrittsbalken, wachsende Pause automatisch oder per Taste /LE455/, „weniger geschafft", Reduktion nach /LE460/ inkl. Abfrage saubere Wdh., Vorwochenvergleich mit „andere Stufe", „Schockmethode zuerst"), **BSS** (Links/Rechts-Kästchen, Tipp/langer Druck, Reserve), **Dichteblock** (bereit: Übung/Satzgröße änderbar; Restzeit groß, Pause/Weiter/Jetzt beenden, Tippfläche ≥ 1/3, Rückgängig-Snackbar, Satzliste mit „zählt nicht", Nachlauf 10 s, Vorwoche + Differenz bzw. „kein direkter Vergleich", Reserve), verkettete Abfolge Schock → Leitern → BSS (/PF6120/), Timer-Leiste über der NavigationBar (/PF6130/), `FLAG_KEEP_SCREEN_ON` nach /LE960/, Reserve-Dialog nach /LE855/. Wochenplan-Editor nutzt jetzt die Grundlagenwochen-Freischaltung.

### „Beim Bau prüfen" – Umsetzung (Stand Android 15/API 35, nach bestem Wissen)

1. **/PF2220/ exakte Alarme:** `USE_EXACT_ALARM` (API ≥ 33, bei Installation gewährt; bei Sideload unproblematisch) + `SCHEDULE_EXACT_ALARM maxSdkVersion=32` (API 31/32). Vor jedem Stellen `canScheduleExactAlarms()`; sonst `setAndAllowWhileIdle` + Banner. `setAlarmClock` (Timer) bei fehlender Berechtigung bzw. `SecurityException` → inexakter Rückfall. Für eine Play-Veröffentlichung müsste `USE_EXACT_ALARM` durch `SCHEDULE_EXACT_ALARM` ersetzt werden (/PF2630/).
2. **/PF2230/ FGS-Typ:** `foregroundServiceType="specialUse"` + `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="workout_interval_timer"/>`, Berechtigungen `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`, Start mit `ServiceCompat.startForeground(…, FOREGROUND_SERVICE_TYPE_SPECIAL_USE)` (API ≥ 34). Der Dienst wird nur aus der sichtbaren App gestartet (Start-Einschränkungen ab API 31); aus Receivern/Boot nie.
3. **Benachrichtigungs-Trampoline (API ≥ 31):** Aktions-Receiver starten keine Activity; alle PendingIntents `FLAG_IMMUTABLE`.
4. **Implizite Broadcasts:** BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED und die Exakt-Berechtigungsänderung sind ausgenommen; `DATE_CHANGED` ist nur Zusatzsignal (maßgeblich ist der DAY_ROLLOVER-Alarm).
5. **POST_NOTIFICATIONS (API ≥ 33):** Laufzeitanfrage in Ersteinrichtung und Zuverlässigkeit; ohne Erlaubnis bleibt die App nutzbar, Banner in Heute.

## M0–M2

### Ergebnis

| Prüfung | Ergebnis |
|---|---|
| `gradlew assembleDebug` | grün → `app/build/outputs/apk/debug/app-debug.apk` |
| `gradlew test` | grün – 113 Tests (127 Ausführungen, da `:app`/`:core:data` in Debug **und** Release laufen) |
| `gradlew assembleRelease` | grün (R8 + Ressourcen-Shrinking, **unsigniert**) |

Testverteilung:

| Modul | Werkzeug | Tests | Inhalt |
|---|---|---|---|
| `:core:domain` | JUnit 5 + AssertK, `FakeClock` | 99 | SetSizeCalculator (alle Rundungen, Max 0/1, Mindestgröße, Überschreibung), DeloadCalculator (N = 3/4/8/aus, FORCE_ON/OFF, Pausewochen, Wochenbeginn-Wechsel), DayTypeResolver (Vorrangregel komplett), WeekPlanResolver/WeekCalc, DayProgramBuilder (alle Tagestypen, Deload-Werte /LF422/, Wechsel So, Ersatzübungen), Volumenfaktoren/Satzziel, Mindestabstand (14:59 vs. 15:00, Sommerzeit, Mitternacht), Abhaken/Rückgängig, Progression (hoch/runter/Sonderregel Boden, Schwellen aus), Stufenwechsel inkl. Max-Test-Anforderung, SettingsCatalog (Defaults gültig, alle /LE/-IDs abgedeckt, Fallback, Kreuzvalidierung), Use Cases mit In-Memory-Repos |
| `:core:data` | Robolectric (SDK 34), echte SQLite | 7 | 37 Tabellen vorhanden, Seed-Zählung, `PRAGMA foreign_key_check`, Standardwochenplan, Settings-Roundtrip/Reset, Vorlage ersetzen, Use Cases end-to-end gegen Room |
| `:app` | JUnit 4, Robolectric + Compose-UI-Test | 7 | `ManifestPermissionTest` (zusammengeführtes Manifest jeder Variante: kein INTERNET/ACCESS_NETWORK_STATE, allowBackup=false, dataExtractionRules), WCAG-Kontrast aller Tagestypfarben (/PF8150/), App-Smoke-Test (Hilt-Graph + Room + alle 5 Hauptziele, Stufenwechsel-Dialog, Max-Test 15 → „15 × 50 % = 7", Satz abhaken) |

### Fertig

**M0 Gerüst (/PF9010/)**
- Module `:app`, `:core:domain` (reines Kotlin/JVM, keine Android-Abhängigkeit), `:core:data`, `:core:platform` (/PF3010/); Paket `de.martin.trainingsplan…` (/PF3020/).
- Versionskatalog `gradle/libs.versions.toml`, Convention-Plugins in `build-logic/` (`trainingsplan.jvm.library`, `trainingsplan.android.library`), Skript `check.ps1` (Tests + Debug-Build).
- Room-DB **v1 mit allen 37 Tabellen aus Kap. 4.2** (Schema exportiert nach `core/data/schemas/…/1.json`), WAL, Seed in einer Transaktion (/PF4430/).
- Seed: Übungen + 16 Stufen (/PF5570/, /PF5540/), Standardwochenplan Mo S · Di M · Mi L · Do R · Fr L · Sa S · So M inkl. Schock- (Mo Jumpsquats, Sa explosive Liegestütze) und Dichteblock-Belegung (Di BSS, So Liegestütze/Rudern im Wechsel), Boxen Mi/Fr 19:00–20:30 (Puffer 120/0), 6 Aktivitätsarten inkl. „Boxen (Zusatzeinheit)" (/PF5710/), 4 Zeitfenster, Nachtruhe 22:00–07:00, Profil (Programmstart = Installationsdatum).
- `AppClock` (domain) / `SystemAppClock` (platform) / `FakeClock` (domain `testFixtures`) (/PF2080/, /PF8030/).
- `SettingsCatalog` mit **allen** skalaren Schlüsseln aus Kap. 7.1 (inkl. interner Werte), typisiert (`BoolKey`, `IntKey` mit Bereich/Schritt, `NullableIntKey`, `TimeKey`, `EnumKey`, `EnumSetKey`, `StringKey`, `InstantKey`, `ReentryTiersKey`), Gruppen G01–G14, Suchbegriffe, Kreuzvalidierung (/PF7325/, /PF7420/), Folgeänderung Ziehen-Variante → oberste Sprosse; tabellenwertige Einstellungen als `tableSettings` beschrieben (/PF7001/–/PF7003/).
- Theme Material 3 hell/dunkel nach `ui.theme`, Tagestypfarben in 3 Paletten × 2 Schemata, Text immer zusätzlich zur Farbe (/PF6010/, /PF6020/); große Tasten (/PF6030/, `ui.largeButtons`).
- Navigation mit genau 5 Zielen und eigenem Back-Stack (typsichere `@Serializable`-Routen, /PF6110/); nicht umgesetzte Ziele als Platzhalter-Screens mit Titel und Meilenstein.
- Manifest: keine INTERNET-Berechtigung, `allowBackup=false`, `dataExtractionRules`/`fullBackupContent` schließen alles aus (/PF2130/, /PF2140/).

**M1 Plan & Heute (/PF9020/)**
- `WeekCalc` (/PF5010/), `WeekPlanResolver` (/PF5020/, inkl. Fallback auf früheste Vorlage und `planned_type`-Momentaufnahme), `DayTypeResolver` (/PF5110/ exakt nach Pseudocode, inkl. Absenkung/Anhebung – die *Erzeugung* der Auto-Zeilen ist M5), `DeloadCalculator` (/PF5610/ exakt, inkl. gezählter Wochen /PF5010/ und Overrides /PF5620/), `VolumeFactors` (/PF5630/, Ganzzahl-Prozent, min statt Produkt), `DayProgramBuilder` (/PF5030/, /PF5040/), `PlanContext` (bündelt alles für einen Zeitraum).
- Use Cases: `ObservePlanContext`, `EnsureTrainingDay` (Tageszeile + Cache, bei App-Start/Resume), `SetManualDayType`/`UndoManualAdjustment` (/PF5060/), `SaveWeekTemplate` („gilt ab" sofort/nächste Woche, /PF5020/), `SaveDayNote` (/PF5890/, Debounce 500 ms in der UI), `SetItemStatus` (Block auslassen).
- **Heute** (/PF6210/): Datum/Wochentag/KW, Tagestyp-Band mit Kennzeichen Deload/angepasst/Pause, Banner (Deload, manuelle Anpassung mit Rückgängig, offene Max-Tests), Fremdtermin-Hinweis + „Schultern/Arme schonen" (/LE170/), Blockliste in Programmreihenfolge mit Status und „Heute auslassen", GtG-Zeilen mit Ein-Tipp-Abhaken, Tagestyp ändern, Notizfeld, untere Aktionszone (Fremdeinheit +, Training pausieren → Platzhalter M5). Tageswechsel bei offener App wird minütlich erkannt.
- **Woche** (/PF6220/): KW, Zeitraum, Programmwoche, Deload-Markierung, 7 Zeilen (geplant → effektiv, feste Termine), Wochenwechsel per Pfeil und Wischen, Tagestyp je Datum ≥ heute ändern/zurücksetzen; **Wochenplan bearbeiten** (Typ, Schock-Übung, Dichteblock fest/wechselnd) mit Rückfrage „gilt ab" (Vorauswahl /LE095/).

**M2 Übungen, Max-Test, GtG (/PF9030/)**
- `SetSizeCalculator` (/PF5210/ Ganzzahl-Formel, /PF5220/ Überschreibung), `GtgTarget` (/PF5310/), `MinGapPolicy` (/PF5320/, Instant-basiert), `ProgressionPolicy` (/PF5560/ inkl. Sonderregel Boden < 5 → Tisch/Wand).
- Use Cases: `ObserveGtgDay`, `LogGtgSet` (Satzgröße, `below_min_gap`, Datum = lokales Datum), `DeleteGtgSet` (nur heute), `SkipGtgToday`, `RecordMaxTest` (erfüllt offene Anforderungen, liefert Vorschlag), `ChangeStage` (schreibt `progression_change`, legt `max_test_request STAGE_CHANGE` an, wenn /LE250/ ein), `SetSetSizeOverride`, `SetGtgEnabled`.
- **Verteilte Sätze** (/PF6230/): große Abhak-Fläche je Übung (≥ 1/3 Höhe), Stufe, Satzgröße (Kennzeichen „manuell"), „5 / 8 Sätze", letzter Satz, Countdown „Mindestabstand erreicht in mm:ss", Snackbar mit Rückgängig (5 s) und Hinweis bei < Mindestabstand, langer Druck bzw. /LE350/ = immer → Wiederholungen eingeben, Satzliste mit Löschen, „Heute auslassen", Faustregel-Fußzeile (/LF310/).
- **Übungen** (/PF6310/): Liste nach Bewegung; Detail mit Stufenleiter (aktuelle hervorgehoben, Kurzbeschreibung + Technikhinweise), Stufe hoch/runter bzw. Stufe antippen, Dialog „Jetzt Max-Test für die neue Stufe?", Satzgröße berechnet/manuell/zurücksetzen mit Formel, GtG ein/aus, Max-Verlauf, Stufenwechsel-Historie.
- **Max-Test** (/PF6280/): Übung + Stufe wählbar, Hinweis „nur saubere Wiederholungen", Tipp-Zähler (≥ 1/3 Höhe, 120 sp, −1) oder Zahleneingabe, Ergebnis mit Formel „15 × 50 % = 7", Hinweis bei erhaltener Überschreibung, Progressionsvorschlag als Karte (Übernehmen/Nein danke), offene Max-Tests.
- **Einstellungen** (/PF6320/): Gruppen G01–G14, Suche über Name/Gruppe/Synonyme mit Sprung + Hervorhebung, generische Editoren für alle skalaren Typen (nur gültige Werte möglich), „Standard" je Eintrag, „Gruppe zurücksetzen" mit Bestätigung; abgelehnte Werte → Snackbar.

### Bewusst offen / TODO (im Code mit `// TODO(Mx)` markiert)

| Meilenstein | Offen |
|---|---|
| M3 | **erledigt**; M7-Reste (Max-Test-/Morgen-/Wochenauswertungs-Hinweis, „Erinnerungen waren unterbrochen") **erledigt in M7** |
| M4 | **erledigt**; Tonauswahl und Schock-Zwischenstand **erledigt in M7**. Rest: Tempo-Variante (Wunsch, M8) |
| M5 | **erledigt**; Nachfrage, Stoppuhr, „Einheit verschieben", Banner mit Aktivitätsname, Reset G14 **erledigt in M7**. Rest: Warntyp HARD_ACTIVITY_RECOVERY weiterhin nur als Snackbar-Hinweis beim Speichern (kein `warning_event`) |
| M6 | **erledigt**; JsonMigrator, Aufzählungsprüfung, CSV-Import aller Protokolltypen, RANGE-Datumsauswahl, Monatsauswertung Dichteblock, Wochenauswertungs-Benachrichtigung, „?"-Sprünge **erledigt in M7**. DB-Kopie vor Migration (Mechanismus), Release-Signatur (Konfiguration), Fehlerprotokoll **erledigt in M8**. Rest: Wiederherstellungsmodus nach fehlgeschlagener Migration (/PF4420/) |
| M7 | **erledigt** (siehe oben). Dynamische App-Verknüpfungen (/PF6470/) und Termin verschieben in **Heute** **erledigt in M8**. Bekannte Lücken: Stoppuhr-Benachrichtigung ohne Aktivitätsname; der Tausch-Dialog bietet 14 Tage ab dem ersten bearbeitbaren Tag der angezeigten Woche; Zeitfenster der Ersteinrichtung werden einzeln gespeichert – eine Änderung, die mit einem noch nicht gespeicherten Nachbarfenster überlappt, wird ohne Hinweis verworfen; Technik-Check-Folge nur über die Aktion „Erledigt" (nicht für Sätze aus der App, dort Dialog) |
| M8 | **erledigt** (siehe oben): Widget (RemoteViews statt Glance), Tempo-Variante, eigene Übungen/Stufen, Wellen-Hinweis. Bekannte Lücken: Widget-Kacheln „Heute: Radfahren/Schwimmen" 4×3 (Wunsch in /PF6490/), Ziehen & Ablegen beim Sortieren, Kurzbeschreibung/Technikhinweise eigener Stufen, Wiederherstellungsmodus (/PF4420/), alles ohne Geräteprüfung (Widget, Töne, Verknüpfungen) |
| QS | Detekt, ktlint, Lint-Regel `ForbiddenMethodCall` (/PF2100/, /PF2080/), Kover-Abdeckung, Instrumentierungstests (`MigrationTestHelper` sobald v2), Optimistisches UI-Update (/PF3040/ – derzeit direkt über Room-Flow, ohne Rollback-Logik, keine allgemeine Snackbar „Konnte nicht speichern") |

### Abweichungen vom Pflichtenheft / Annahmen

1. **compileSdk/targetSdk = 35** statt 36 (installiertes SDK; /PF2020/ „Beim Bau prüfen"). Beim allerersten Build hat AGP automatisch build-tools 34.0.0 nach `D:\Android\Sdk` installiert (AGP-8.7-Standard); seitdem ist `buildToolsVersion = "35.0.0"` gesetzt.
2. **Testframeworks:** JUnit 5 + AssertK nur in `:core:domain` (wie /PF2120/); in den Android-Modulen JUnit 4 (Robolectric/Compose-Test ohne zusätzliches JUnit-5-Android-Plugin). Turbine noch nicht eingebunden.
3. **Versionen:** AGP 8.7.3, Kotlin 2.0.21 (K2, Compose-Compiler-Plugin), KSP 2.0.21-1.0.28, Compose-BOM 2024.10.01, Room 2.6.1, Hilt 2.52, Navigation 2.8.3, Lifecycle 2.8.7, Coroutines 1.9.0, kotlinx-serialization 1.7.3, Robolectric 4.13. WorkManager 2.9.1 seit M6; Vico und Glance nicht eingebunden (Diagramme mit Compose-Canvas, siehe 28).
4. **Startstufe Ziehen = „Rudern unter dem Tisch"** (Seed), obwohl `ladder.pull.variant` standardmäßig PULLUP ist – ohne Ersteinrichtung („Klimmzugstange vorhanden?", /PF5570/) ist Rudern die sichere Wahl. Push startet auf „Boden", Kniebeugen auf „Kniebeugen".
5. **Max-Test-fähig** sind `push`, `pull`, `squat` (gtg_capable) und `bss` (density_capable) – deckt /LF170/ ab. `squat` ist nicht dichteblock-fähig (Dichteblock-Auswahl nur bss/push/pull, /PF5040/).
6. **Tagestypfarben:** `make_plan.py` lag nicht vor → Werte aus /PF6020/; „kontrastreich" und alle Dunkel-Varianten selbst gewählt. Textfarbe auf dem Band wird je Farbe (Schwarz/Weiß) mit höherem Kontrast gewählt (Test ≥ 4,5 : 1).
7. **Aufzählungen** werden als TEXT-Spalten gespeichert und im Repository gemappt (statt Room-`TypeConverter`); unbekannte Werte → Fallback (/PF4020/).
8. **Fremdschlüssel:** `exercise.current_stage_id` → `exercise_stage` ist `DEFERRABLE` + `SET NULL` (zyklischer Bezug); `day_item_status`/`day_adjustment` haben **keinen** FK auf `training_day` (Status darf vor der Tageszeile existieren). `training_day.effective_type` ist nullable (NULL = pausiert).
9. **Sonderregel Drücken** (Boden, Max < 5 → Tisch/Wand) wird unterdrückt, wenn „Stufe runter" (/LE730/) auf „aus" steht (Annahme).
10. **Gradle-Build-Cache deaktiviert** (`org.gradle.caching=false`): unter Windows hatte ein Dateisperr-Abbruch einen defekten Cache-Eintrag hinterlassen (lokaler Cache `~/.gradle/caches/build-cache-1` wurde gelöscht).
12. Der Smoke-Test prüft „Satz abhaken" nur, wenn das Systemdatum ein Tag mit verteilten Sätzen ist (am 14.11.2026, Samstag/schwer, ausgeführt); die Abhaklogik selbst ist datumsunabhängig per Domain-/Room-Tests abgedeckt.
11. Kein git-Repository vorhanden; `.gitignore` liegt bei.

**Ergänzungen M3/M4:**

13. **Aktionen auf Erinnerungen älter als 12 h** (/PF5350/ „öffnen nur die App"): Ab API 31 dürfen Aktions-Receiver keine Activity starten (Trampoline-Verbot). Stattdessen wird nichts gebucht und die Benachrichtigung durch einen Hinweis „älter als 12 Stunden – zum Öffnen tippen" mit Content-Intent ersetzt.
14. ~~Ersteinrichtung minimal~~ – **behoben (M7)**: 8 Schritte nach /PF6340/ (siehe 49). Ursprünglich (MVP-Schnitt /PF9040/): Schritte Hinweis/Datenschutz → Programmstart → Klimmzugstange → Berechtigungen. Wochenplan, Boxtermine, Zeitfenster und Startstufen/Max-Tests sind über die bestehenden Screens erreichbar, aber noch keine Assistentenschritte (M7). Erster Start leitet zwingend in die Ersteinrichtung (Überspringen möglich).
15. **Dichteblock-Status** „FINISHED" (/PF5470/, /PF5480/) wird als `COMPLETED` gespeichert (gemeinsame `SessionStatus`-Aufzählung /PF4030/). Ein vorbereiteter, noch nicht gestarteter Block wird nicht gespeichert (erst „Starten" legt die Zeile an).
16. **Satz-Erinnerung „Später"**: Ist der Zeitpunkt in einer Ruhe-/Sperrzeit, wird auf deren Ende verschoben (nicht zwingend in ein Zeitfenster; /PF5350/ spricht nur von Ruhe-/Sperrzeit). Erinnerungen werden danach wieder nur in Fenstern geplant.
17. **„Normal"-Deload-Modus /LE958/**: Erinnerungsziel = nicht reduziertes Ziel (Faktor 100 %); ein gleichzeitig aktiver reduzierter Modus (M5) wird dabei noch nicht berücksichtigt.
18. **Timer-Benachrichtigung „Stopp"** öffnet die App (Bestätigung im Ablauf, /PF6430/); die Leiste bietet Pause/Weiter, Abbruch nur im Ablauf mit Dialog (/PF6080/).
19. **Niedersprung-Grundlagenwochen** (/PF5530/): „erledigter Trainingsblock" = `day_item_status DONE` oder abgeschlossene Einheit; ein verteilter Satz zählt ebenfalls.
20. **Ersatzübung** (/PF5040/): Dichteblock-Ersatz bewertet die letzte Ausführung **im Dichteblock**; Schock-Ersatz nur zwischen `jump_squat`/`explosive_pushup` (Niedersprung nie automatisch).
22. **Timer-Benachrichtigungstexte** (/PF6430/, Anhang C): Titel generisch je Art („Dichteblock", „Pause · Leitern"), Text „Läuft"/„Pausiert" mit Countdown-Chronometer – ohne Übungsname und ohne Satzanzahl („Dichteblock · BSS", „Noch 11:42 · 6 Sätze"). Pausenende/Blockende ebenfalls generisch („Pause vorbei – Weiter mit dem nächsten Schritt", „Dichteblock fertig") statt „Weiter mit Sprosse 3 · Drücken" bzw. „14 gültige Sätze – Vorwoche 12".
23. **Tageswechsel-Nachholen** (/PF5910/): übersprungene Tage werden höchstens **31 Tage** rückwirkend angelegt (Spezifikation: alle).
24. ~~Kette schwerer Tag endet in Heute~~ – **behoben (M6)**: nach BSS „Tageszusammenfassung" (`DaySummaryRoute`), zusätzlich „Zur Tagesübersicht".
25. **Abweichung 4 angepasst:** „Überspringen" der Ersteinrichtung setzt `ladder.pull.variant` passend zur aktuellen Ziehen-Stufe (Seed Rudern → ROW, oberste Sprosse 5), damit Leitern und verteilte Sätze dieselbe Stufe nutzen. Mit Ersteinrichtung bestimmt „Klimmzugstange vorhanden?" Variante und Startstufe.
26. ~~Receiver umgehen die Pipeline~~ – **behoben (M5)**: Receiver, Worker, App-Start und Vordergrund rufen `PlanCoordinator.run()` (Reconciler → Cache → Warnungen → Alarme).
21. Die Plattform kennt die Activity-Klasse nicht; Benachrichtigungen öffnen die App über `getLaunchIntentForPackage` mit Extra `de.martin.trainingsplan.OPEN` (gtg/timer). `MainActivity` ist `singleTop`.

**Ergänzungen M5/M6:**

27. **Entfallene Blöcke** (/PF5800/, /PF4160/ `DROPPED`) werden nicht als `day_item_status` gespeichert, sondern aus „geplantes minus effektives Programm" abgeleitet (`DayProgram.dropped`); so bleiben Rückgängig/Rücknahme konsistent. Bereits erledigte entfallene Blöcke behalten DONE (zählen als „zusätzlich"). GtG-Übungen werden nie DROPPED.
28. **Diagramme** mit eigenem Compose-Canvas statt Vico (/PF6300/) – keine weitere Bibliothek nötig; Achsen Min/Max + erstes/letztes Datum, Tipp zeigt den Datenpunkt.
29. **Vorschlag übernehmen** (Modus „nur Vorschlag", /LE981/, /LE175/) legt eine **manuelle** Anpassung an und markiert die Vorschlagszeilen `undone` (sonst würde der Abgleich den Modus zurücksetzen). Ablehnen = `undone`.
30. **Fremdeinheiten ausgeschaltet** (/LE970/): Absenkungen werden dann ebenfalls zurückgenommen (superseded); Daten bleiben.
31. (RUNNING jetzt über die Stoppuhr, **M7**) **Status beim Erfassen**: Beginn in der Zukunft (bzw. Datum > heute ohne Uhrzeit) → PLANNED, sonst DONE; RUNNING nur über die (noch fehlende) Stoppuhr.
32. **Wiedereinstieg** wird nur für Nutzer-Pausen angeboten, die höchstens 14 Tage vor heute endeten (Annahme); befristete Pausen enden automatisch über ihr Enddatum.
33. **Warnungen** werden für Woche/Heute live ausgewertet (auch für Zukunftswochen); `warning_event` speichert Lebenszyklus/Status der laufenden Woche (Pipeline) und Nutzerentscheidungen (Verstanden/Nicht mehr zeigen). Pausentage zählen bei NO_REST_DAY als Ruhetag; ist die ganze Woche (teilweise) pausiert, entfällt NO_REST_DAY.
34. **Export/Import generisch** über die Tabellenspalten (camelCase), Wahrheitswerte als 0/1 (/PF4020/); LOGS_ONLY/RANGE liefern zusätzlich die Stammdaten Übungen, Stufen, Aktivitätsarten, feste Termine (für Verweise beim Zusammenführen). CSV: Gelenkwerte stehen in `notiz`, Pausen-Ende in `notiz`.
35. **Backup-Erinnerung**: Anker ist der letzte Export bzw. (noch nie exportiert) der erste Worker-Lauf; Intervall 7/30 Tage; Zeitpunkt der letzten Erinnerung im internen Schlüssel `backup.lastReminderAt`.
36. **WorkManager** neu eingebunden (Auftrag), Download aus Google Maven nötig; `ACCESS_NETWORK_STATE` aus dem zusammengeführten Manifest entfernt. Worker erhält Abhängigkeiten über `PlatformEntryPoint` (kein hilt-work).
37. **Belastungsabgleich**: Block-Volumen „senken" = min(Tagesfaktor, 50 %) (keine Multiplikation, analog /PF5630/). Die Hinweiskarte verschwindet, sobald die Ersatzübung keinen Konflikt mehr hat; Zurücksetzen dann über „Tagestyp ändern"/nächsten Tag (Lücke).
38. **Kalender** im Verlauf beginnt immer mit Montag (unabhängig von /LE080/); Listenansicht lädt je 60 Tage nach (kein Paging-3).

### Build-Befehle

```powershell
$env:JAVA_HOME = 'D:\Tools\jdk-17.0.21+9'
$env:ANDROID_HOME = 'D:\Android\Sdk'
cd D:\Documents\Programmierung\Trainingsplan-App
.\gradlew.bat assembleDebug          # APK: app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat test                   # alle JVM-/Robolectric-Tests
.\gradlew.bat :core:domain:test      # nur Fachlogik (schnell)
.\check.ps1                          # test + assembleDebug
.\gradlew.bat assembleDebug test assembleRelease --offline   # vollständige Prüfung (M8)
```
Release-Signatur: siehe „Release-Signatur einrichten" im Abschnitt M8.
Bei „Could not delete …" (Windows-Dateisperre): `.\gradlew.bat --stop`, dann `clean`.

### Modul- und Paketübersicht

```
build-logic/                         Convention-Plugins (JvmLibrary, AndroidLibrary, AppConfig: SDK-Versionen)
core/domain  de.martin.trainingsplan.domain
  model/        Enums.kt (DayType REST<LIGHT<MEDIUM<HEAVY …), Models.kt (Exercise, Stage, MaxTest, GtgSet, TrainingDay, DayAdjustment, Pause …)
  time/         AppClock, WeekCalc                      (testFixtures: FakeClock)
  plan/         WeekPlanResolver, DayTypeResolver, DeloadCalculator, VolumeFactors, DayProgramBuilder, PlanContext
  gtg/          SetSizeCalculator, GtgTarget, MinGapPolicy, AvailabilityCalculator, GtgReminderPlanner
  time/         + Intervals.kt (TimeInterval, ZonedIntervals)
  model/        + ReminderModels.kt, SessionModels.kt
  ladder/ density/ shock/  LadderEngine, DensityEngine, ShockEngine/DepthJumpUnlock/FallbackExercisePolicy
  usecase/      + ReminderUseCases, OnboardingUseCases, SessionUseCases
  progression/  ProgressionPolicy, StageSuggestion
  settings/     SettingKey (+Typen), SettingsCatalog, Settings, SettingEnums
  repo/         Repository-Schnittstellen
  usecase/      PlanUseCases, TrainingUseCases, DomainEvents (DomainEventBus)
  activity/ adjust/ pause/ warning/ stats/ transfer/   ActivityLoad+LoadConflictDetector, AdjustmentReconciler, PausePolicy, WarningEngine, Stats (Completion/Summaries/Series), CsvCodec+Formate
  usecase/      + ActivityUseCases, PauseUseCases, WarningUseCases, StatsUseCases, DataUseCases
  M7: hint/HintScheduler (+ReminderInterruption), gtg/TechCheckPolicy, stats/DensityProgress, transfer/ImportRules (JsonMigrator, ImportEnums),
      usecase/M7UseCases (Swap, DeloadShift, MoveAppointment, Stopwatch, Followup, TechCheck, ShockLiveCounter, ResetSettingsGroup,
      HintPlanning, MorningHint, WeeklyReviewSummary), OnboardingUseCases (+OnboardingStageUseCase)
  M8: diag/ErrorLog, widget/WidgetSnapshot, density/TempoCycle, hint/WaveHint (WaveHintPolicy, WaveHintUseCase),
      activity/RecentActivityTypes, usecase/ExerciseCatalogUseCases (ExerciseCatalogUseCase + ExerciseCatalogRepository)
core/data    de.martin.trainingsplan.data
  M8: db/PreMigrationBackup, repo/ExerciseCatalogRepositoryImpl, ExerciseDao (+ Schreibzugriffe Übungen/Stufen)
  db/           TrainingDatabase (v1, 37 Tabellen), DatabaseFactory (Seed-Callback), entity/, dao/ (+ M5M6Daos)
  repo/         + M5M6Repositories (Aktivitäten, Warnungen, Selbsteinschätzung), DataTransferRepositoryImpl (Export/Import/Löschen)
  repo/         *RepositoryImpl, Mappers
  seed/         SeedData
  di/           DatabaseModule, RepositoryModule (Hilt)
  schemas/      Room-Schema-Export (v1)
core/platform de.martin.trainingsplan.platform
  SystemAppClock, PlanCoordinator, ReliabilityStatus (ReliabilityChecker)
  di/       PlatformModule (@ApplicationScope), PlatformEntryPoint (Receiver/Dienst)
  alarm/    AlarmCoordinator, Receivers.kt (AlarmReceiver, SystemEventReceiver)
  notify/   NotificationChannels (+AppIntents, PlatformText), ReminderNotifier, NotificationActionReceiver
  timer/    TimerController, WorkoutTimerService, SignalPlayer       (Widget: TODO M8)
  work/     DailyMaintenanceWorker (WorkManager)   notify/ + BackupNotifier, HintNotifier (M7)
  res/      strings_platform.xml, drawable/ic_stat_training.xml
  M8: diag/CrashReporter, widget/TodayWidget (TodayWidgetProvider, WidgetUpdater), shortcut/ActivityShortcuts, timer/TempoSignal,
      res/layout/widget_today.xml, res/xml/widget_today_info.xml, res/values/strings_platform_m8.xml
app          de.martin.trainingsplan
  M8: feature/exercises/ExerciseEdit (CatalogEditViewModel, Bearbeiten-Modus), reliability (Fehlerprotokoll-Karte),
      today (Wellen-Hinweis, Termin verschieben), density (Tempo-Phase), MainActivity (quickactivity-Ziel), res/values/strings_m8.xml
  MainActivity (+MainViewModel), TrainingsplanApp (@HiltAndroidApp)
  ui/theme (DayColors, Theme), ui/components (Common, Texts/TextResolver), ui/nav (Routes, AppNavHost)
  feature/today, week (Week + WeekEdit), gtg, exercises, maxtest, settings, history (Platzhalter), placeholder,
          onboarding, reliability, tables (Termine, Zeitfenster/Ruhezeiten), session (gemeinsame Bausteine),
          shock, ladder, bss, density; M5/M6: activity (Erfassen, Aktivitätsarten), pause, history (Verlauf, Tagesdetail,
          Diagramme), review (Wochen-/Zwischenauswertung, Tageszusammenfassung), data, help; today/TodayM5Components; ui/nav: Timer-Leiste; res/xml/shortcuts.xml; res/values/strings_m3m4.xml
          M7: activity/StopwatchScreen, gtg/TechCheck (Dialog + TechCheckState), ui/components/Help (HelpTopic, HelpButton), onboarding (8 Schritte),
          res/values/strings_m7.xml
  res/values/strings*.xml (UI, Inhalte, Einstellungen), res/raw/keep.xml (Shrinker-Schutz für dynamische Strings)
```

### Wo Folge-Agenten ansetzen

- **Neue Fachlogik** immer in `:core:domain` als reine Klasse + JUnit-5-Test mit `FakeClock`; Pakete/Platzhalter (`_Todo.kt`) existieren bereits. Für Use-Case-Tests `core/domain/src/test/.../usecase/FakeRepositories.kt` (`TestEnv`) erweitern.
- **Tagesprogramm/Tagestyp**: Alles läuft über `PlanContext` (`ObservePlanContextUseCase`). Auto-Anpassungen (M5) nur als `day_adjustment`-Zeilen anlegen – `DayTypeResolver` wertet sie schon aus. Pausen/reduzierter Modus wirken bereits über `PlanContext.reducedPct` und den Resolver.
- **Neue DAOs** in `TrainingDatabase` ergänzen (Entities aller Tabellen existieren schon in `db/entity/SessionEntities.kt`). Schemaänderung ⇒ `VERSION` + Migration + neues Schema-JSON (/PF4410/).
- **Einstellungen**: Werte immer über `Settings[SettingsCatalog.xxx]` lesen und über `SettingsRepository.setAny` schreiben (validiert). UI-Bezeichnung: String `setting_<key klein, . → _>`; Enum-Optionen: `opt_<enumklasse>_<wert>` (Release-Build behält Enum-Namen per ProGuard-Regel).
- **Reconcile-Pipeline**: `platform/PlanCoordinator.run()` (Reconciler → Cache/Erledigungsgrad → Warnungen → Alarme). Jeder Schreib-Use-Case sendet ein `DomainEvent`; Receiver/Worker rufen `run()` direkt. Neue automatische Anpassungen nur über `AdjustmentReconciler` (Schlüssel date/cause/trigger_ref).
- **Hinweise (M7)**: neue Hinweisart = neuer `HintEvent`-Typ in `domain/hint/HintScheduler` (deterministischer Zeitpunkt) + Zustellung in `AlarmCoordinator.onHintFired` + Text in `HintNotifier`; es bleibt bei **einem** Alarm `REQ_HINT`, Doppelzustellung verhindert `reminder_log`. Sprungziele aus Benachrichtigungen als `ziel:referenz` (`AppIntents.target`, `routeForOpen` in `AppNavHost`).
- **M8 (umgesetzt)**: Pipeline-Schritte 5/6 in `PlanCoordinator.run()` = `WidgetUpdater.updateAll()` + `ActivityShortcuts.publish()`; jeder Schritt läuft über `step()` und protokolliert Fehler ins `ErrorLog`. Neue Widget-Inhalte zuerst in `domain/widget/WidgetSnapshot` (rein, testbar), dann in `WidgetUpdater.render`. Schreibzugriffe auf Übungen/Stufen nur über `ExerciseCatalogUseCase`. Ab DB v2: Migration in `DatabaseFactory` registrieren – die Kopie davor erledigt `PreMigrationBackup` automatisch; Wiederherstellungsmodus ergänzen.
- **Hilfe-„?"**: `HelpButton(HelpTopic.X)` in die `AppTopBar`-Aktionen; neue Abschnitte als `HelpTopic`-Eintrag mit Titel/Text-Ressource.
- **Platzhalter ersetzen**: `ui/nav/Routes.kt` (`PlaceholderKind`) + `AppNavHost.kt`; Heute verlinkt Ruhetag/Fremdeinheit/Pause bereits dorthin.
- **Smoke-Test** `app/src/test/.../AppSmokeTest.kt` bei neuen Screens erweitern (Robolectric-Bildschirm `w411dp-h891dp`; Elemente in Lazy-Listen vorher scrollen).
