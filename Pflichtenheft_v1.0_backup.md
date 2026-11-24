# Pflichtenheft – Trainingsplan-App „Dreckige Methode der Sowjets"

| Feld | Inhalt |
|---|---|
| Dokument | Pflichtenheft (technische Umsetzung – WIE) |
| Produkt | Android-App zur Umsetzung eines Körpergewichts-Trainingsplans zu Hause |
| Auftraggeber / Nutzer | Martin (Einzelnutzer) |
| Grundlage | Lastenheft v1.3 vom 14.11.2026 (`Lastenheft.md`) |
| Version / Stand | 1.0 / 14.11.2026 |
| Zielgruppe des Dokuments | Auftraggeber (Abnahme der Entscheidungen) und Claude Code (Umsetzung) |

## 1. Einleitung

### 1.1 Zweck

Dieses Pflichtenheft legt fest, **wie** die Anforderungen des Lastenhefts v1.3 technisch umgesetzt werden. Es ist die verbindliche Arbeitsgrundlage für den Bau der App. Wo das Lastenheft Wahlfreiheit lässt oder Punkte als offen markiert, trifft dieses Dokument eine **Entscheidung**. Jede Entscheidung ist mit „**Entscheidung:**" gekennzeichnet und kann vom Auftraggeber widerrufen werden; die Folgen eines Widerrufs sind dann in diesem Dokument nachzuziehen.

### 1.2 Geltungsbereich

- Eine native Android-App (Smartphone, Hochformat optimiert) für **einen** Nutzer.
- Vollständig lokal und offline: kein Konto, kein Server, keine Synchronisation, keine Werbung, kein Tracking, keine Analyse- oder Absturzberichtsdienste, keine Supplement- oder Produktempfehlungen.
- Das im Quellvideo beworbene „weiße Protokoll" ist Werbung und **kein Bestandteil** der App; es erscheint weder als Funktion noch als Text.
- Nicht enthalten: Health-Connect- oder Fitness-App-Import (Lastenheft /OP230/ gestrichen), Wearables (/OP160/), Mehrbenutzerfähigkeit.

### 1.3 Konventionen

| Konvention | Bedeutung |
|---|---|
| `/PFnnnn/` | Pflichtenheft-Anforderung. Jede ist als Tabellenzeile `\| /PFnnnn/ \| Festlegung \| LH: … \|` definiert; die letzte Spalte nennt die erfüllten Lastenheft-IDs. Erläuterungen unter einer Tabelle konkretisieren die Zeilen darüber. |
| Nummernkreise | PF2xxx Technik · PF3xxx Architektur · PF4xxx Daten · PF5xxx Fachlogik · PF6xxx Bedienoberfläche · PF7xxx Einstellungen (PF7nnn ↔ /LEnnn/, 1:1) · PF8xxx Qualitätssicherung · PF9xxx Projektplan |
| **Entscheidung:** | Vom Auftragnehmer getroffene Festlegung, widerrufbar durch den Auftraggeber |
| **Annahme (fachlich):** | Default für einen fachlichen Punkt, den der Auftraggeber bestätigen oder ändern muss (siehe Kap. 11) |
| **Beim Bau prüfen:** | Android-versionsabhängiges Detail; vor der Umsetzung gegen die aktuelle Android-Dokumentation verifizieren |
| Bezeichner | Tabellen, Spalten, Pakete, Klassen und Einstellungsschlüssel sind englisch/ASCII; Prosa und Oberflächentexte deutsch |
| Muss/Soll/Wunsch | Priorität wird aus dem Lastenheft übernommen; eine PF-Anforderung erbt die höchste Priorität der Lastenheft-IDs, die sie erfüllt |

### 1.4 Dokumentenhistorie

| Version | Datum | Änderung |
|---|---|---|
| 1.0 | 14.11.2026 | Erstfassung auf Basis Lastenheft v1.3 |

### 1.5 Bezug zum Lastenheft

Grundlage ist ausschließlich `Lastenheft.md` in Version 1.3. Die Dateien `Lastenheft_v1.x_backup.md` sind überholt und nicht maßgeblich. Kapitel 10 enthält die vollständige Rückverfolgbarkeit aller IDs /LZ/, /LF/, /LD/, /LQ/, /LB/ und /LE/; Kapitel 11 behandelt alle /OP/-Punkte.

---

## 2. Technologie- und Architekturentscheidungen

### 2.1 Plattform, Sprache, Werkzeuge

| ID | Festlegung | LH |
|---|---|---|
| /PF2010/ | **Entscheidung:** Native Android-App in **Kotlin** (aktuelle stabile Kotlin-2.x-Version mit K2-Compiler, fixiert im Versionskatalog). Begründung: offizielle Erstsprache für Android, Coroutines/Flow für Hintergrund- und Zeitlogik, beste Unterstützung durch Jetpack. Verworfen: Flutter/React Native (zusätzliche Laufzeitschicht, schwächerer Zugriff auf AlarmManager, Foreground-Service, Glance-Widget), Java (mehr Boilerplate, keine Coroutines). | LH: /LZ310/, /LZ330/ |
| /PF2020/ | **Entscheidung (löst /OP010/):** `minSdk = 26` (Android 8.0), `targetSdk = compileSdk = 36` (Android 16). Begründung minSdk 26: Benachrichtigungskanäle und `java.time` nativ vorhanden (kein Desugaring), Adaptive Icons, deckt praktisch alle 2026 genutzten Geräte ab. Begründung targetSdk 36: aktuelles Verhalten (Edge-to-Edge, vorhersagbares Zurück) wird von Anfang an berücksichtigt, keine Altlasten bei späterer Store-Veröffentlichung. **Beim Bau prüfen:** Ist bei Projektstart bereits eine neuere stabile API verfügbar, wird targetSdk auf diese gesetzt. | LH: /LZ310/ |
| /PF2030/ | **Entscheidung (Formfaktoren, /OP010/):** Optimiert für Smartphones im Hochformat. Querformat und Tablets werden **unterstützt, aber nicht gesondert gestaltet**: Layouts sind responsiv (Compose, `WindowSizeClass`), Bildschirmdrehung verliert keine Eingaben. Keine Ausrichtungssperre (Android 16 ignoriert sie auf großen Bildschirmen ohnehin). Timer-Screens zeigen im Querformat Restzeit und Zähler nebeneinander. | LH: /LZ310/, /LZ320/, /LB230/ |
| /PF2040/ | **Entscheidung:** UI mit **Jetpack Compose + Material 3** (Compose-BOM, aktuelle stabile Version). Begründung: deklarativer Zustand passt zu Timern/Zählern, Dynamic Type und Dark Mode eingebaut, gute Testbarkeit (Compose UI Test). Verworfen: XML-Views (mehr Code, schwerer testbar). | LH: /LQ060/, /LQ070/, /LE885/ |
| /PF2050/ | **Entscheidung:** Architekturmuster **MVVM mit unidirektionalem Datenfluss (UDF)** und drei Schichten (UI → Domäne → Daten). ViewModels halten einen unveränderlichen `UiState` als `StateFlow` und nehmen Nutzeraktionen als Methodenaufrufe entgegen. Die Domäne ist reines Kotlin ohne Android-Abhängigkeit und wird per Unit-Test geprüft. Verworfen: MVI-Framework (zusätzliche Bibliothek ohne Mehrwert für eine Einzelnutzer-App), „Clean Architecture" mit je einem Use-Case pro Aktion für triviale CRUD-Vorgänge (nur für Fachlogik verwendet). | LH: /LZ050/, /LQ080/ |
| /PF2060/ | **Entscheidung:** Persistenz mit **Room (SQLite)**, eine Datenbankdatei `trainingsplan.db` im app-internen Speicher, WAL-Modus. Alle Produktdaten **und alle Einstellungen** liegen in dieser Datenbank (Einstellungen als typisierte Schlüssel-Wert-Tabelle `app_setting` plus strukturierte Tabellen für Listen). Begründung: Ein JSON-Import (Wiederherstellung inkl. Einstellungen) läuft in **einer** Transaktion und ist damit atomar (/LQ130/); eine Datei für Backup; SQL-Abfragen für Auswertungen; geprüfte Migrationen. Mengengerüst < 50 000 Einträge ist für SQLite unkritisch (Abfragen mit Index < 10 ms). Verworfen: DataStore für Einstellungen (zweiter Speicher, keine gemeinsame Transaktion mit dem Import), Realm/ObjectBox (Fremdformat, weniger verbreitet). | LH: /LF480/, /LQ080/, /LD150/, /LZ050/, /LZ350/ |
| /PF2070/ | **Entscheidung:** Room-Schema wird exportiert (`room.schemaDirectory`), jede Schemaänderung erhöht die Version und bringt eine **explizite Migration** mit (AutoMigration nur für reine Spaltenergänzungen). `fallbackToDestructiveMigration` ist verboten. Jede Migration hat einen Instrumentierungstest mit `MigrationTestHelper`. | LH: /LQ080/, /LQ140/ |
| /PF2080/ | **Entscheidung:** Zeitlogik ausschließlich mit `java.time`. Zugriff auf „jetzt" nur über die Schnittstelle `AppClock` (`now(): Instant`, `zone(): ZoneId`, `today(): LocalDate`, `elapsedRealtime(): Long`), in Tests ersetzt durch `FakeClock`. Direkte Aufrufe von `System.currentTimeMillis()`, `LocalDate.now()` o. ä. außerhalb von `SystemAppClock` sind verboten (Lint-Regel/Detekt-Regel `ForbiddenMethodCall`). | LH: /LQ160/, /LQ010/ |
| /PF2090/ | **Entscheidung:** Dependency Injection mit **Hilt** (KSP). Begründung: Standard für Jetpack (ViewModel, WorkManager, BroadcastReceiver, Service), geringe Einarbeitung. Verworfen: Koin (Laufzeit-Fehler statt Compile-Zeit), manuelle DI (bei > 40 Abhängigkeiten unübersichtlich). | LH: /LZ050/ |
| /PF2100/ | **Entscheidung:** Build mit **Gradle (Kotlin DSL)**, **Versionskatalog** `gradle/libs.versions.toml`, Convention-Plugins in `build-logic/` für gemeinsame Android-/Kotlin-Einstellungen. Alle Bibliotheksversionen nur im Katalog. Release-Build mit R8 (Minify + Ressourcen-Shrinking). Statische Analyse: Android Lint (Warnungen als Fehler für Kategorien *Correctness*, *Security*), **Detekt** und **ktlint** im CI-Schritt `./gradlew check`. | LH: /LQ080/ |
| /PF2110/ | **Entscheidung (Bibliotheken):** `kotlinx-serialization-json` (Export/Import), `kotlinx-coroutines`, `androidx.navigation:navigation-compose` (typsichere Routen), `androidx.lifecycle` (ViewModel, `collectAsStateWithLifecycle`), `androidx.work` (WorkManager), `androidx.glance:glance-appwidget` (Widget, Wunsch), **Vico** (Compose-Diagramme, Apache 2.0) für Fortschrittskurven, `android.graphics.pdf.PdfDocument` (Plattform-API) für den PDF-Export. CSV wird mit eigenem RFC-4180-Schreiber/-Leser umgesetzt (keine Bibliothek). Keine Bibliothek mit Netzwerk-, Analyse- oder Werbefunktion. | LH: /LZ070/, /LF476/, /LF482/, /LF488/, /LQ090/ |
| /PF2120/ | **Entscheidung (Testwerkzeuge):** JVM-Unit-Tests mit **JUnit 5** + **AssertK** (Domäne, reines Kotlin), **Turbine** für Flows, **kotlinx-coroutines-test** (`runTest`, `TestDispatcher`), **Robolectric** für BroadcastReceiver, Notification-Builder und AlarmManager-Shadow, **Room-In-Memory-DB** für DAO-Tests, **Compose UI Test** + **Espresso** (Instrumentierung), `MigrationTestHelper`, **UI Automator** für Benachrichtigungsaktionen. Alle zeitabhängigen Tests laufen mit `FakeClock` (Kap. 8). | LH: /LQ010/, /LQ020/, /LQ160/ |
| /PF2130/ | **Entscheidung:** Die App deklariert **keine** `INTERNET`-Berechtigung und keine Netzwerkbibliothek. Ein Build-Test (`ManifestPermissionTest`) prüft das zusammengeführte Manifest und schlägt fehl, sobald `android.permission.INTERNET` oder `ACCESS_NETWORK_STATE` auftaucht (auch durch Bibliotheken). Damit ist technisch ausgeschlossen, dass Daten das Gerät verlassen, außer über vom Nutzer ausgelöste Export-Dateien. | LH: /LQ090/, /LQ100/, /LZ250/, /LZ330/, /LF480/ |
| /PF2140/ | **Entscheidung:** `android:allowBackup="false"` und `dataExtractionRules`, die Cloud-Backup und Gerätetransfer ausschließen. Datensicherung ausschließlich über Export/Backup in eine vom Nutzer gewählte Datei (Storage Access Framework). Alternative (vom Auftraggeber wählbar): Gerätetransfer erlauben, Cloud-Backup weiterhin ausschließen. | LH: /LZ250/, /LZ350/, /LQ090/ |
| /PF2150/ | **Entscheidung:** Lokalisierung über Android-Ressourcen (`values/strings.xml` = Deutsch als Standard, `values-en/` vorbereitet). Kein hart codierter UI-Text im Code (Lint-Regel `HardcodedText`, Detekt-Regel). Pluralformen über `plurals`. Sprachwahl in der App über die Per-App-Language-API (`AppCompatDelegate.setApplicationLocales`, `locales_config.xml`). Fachbegriffe stehen in einer Glossar-Ressource. | LH: /LQ150/, /LE880/ |
| /PF2160/ | Die App enthält **keine** Inhalte zu Supplementen, Produkten oder dem im Video beworbenen „weißen Protokoll"; Ernährung/Schlaf erscheinen nur als statische Texte (Kap. 6). Code-Review-Checkliste enthält diesen Punkt. | LH: /LZ210/ |
| /PF2170/ | Fachlicher Funktionsumfang ist auf Körpergewicht und Haushaltsgegenstände begrenzt: Datenmodell kennt keine Gewichte/Zusatzlasten; Fremdeinheiten werden nur als Belastung erfasst, nicht geplant; keine Ausdauer-/Konditionspläne; keine automatische Wiederholungserkennung über Sensoren; die Selbsteinschätzung erzeugt keine Diagnosen (Hinweistexte sind als „keine medizinische Beratung" gekennzeichnet). | LH: /LZ220/, /LZ230/, /LZ240/, /LZ260/, /LZ270/ |

### 2.2 Hintergrundarbeit, Erinnerungen und Timer

| ID | Festlegung | LH |
|---|---|---|
| /PF2210/ | **Entscheidung (Erinnerungen):** Alle zeitgenauen Ereignisse (Satz-Erinnerungen, Morgen-Hinweis, Wochenauswertung, Max-Test-Erinnerung, Fremdeinheit-Nachfrage, Tageswechsel) laufen über **AlarmManager** mit `setExactAndAllowWhileIdle(RTC_WAKEUP, …)`. Je Ereignistyp existiert **genau ein** gestellter Alarm (eigener `requestCode`), der immer auf das **nächste** Ereignis dieses Typs zeigt („Next-Alarm-Prinzip"). Nach jedem Auslösen und nach jeder relevanten Datenänderung wird der nächste Zeitpunkt neu berechnet. Begründung: exakt, Doze-fest, keine Alarm-Flut, Zustand jederzeit aus der DB rekonstruierbar. Verworfen: WorkManager für Erinnerungen (Ausführungszeit nicht garantiert, Abweichungen > 15 min möglich, verletzt /LQ010/). | LH: /LZ030/, /LZ340/, /LQ010/, /LQ110/ |
| /PF2220/ | **Entscheidung (Berechtigung exakte Alarme):** Manifest deklariert `USE_EXACT_ALARM` (API ≥ 33, bei Installation gewährt) und `SCHEDULE_EXACT_ALARM` mit `android:maxSdkVersion="32"`. Vor jedem Stellen wird `AlarmManager.canScheduleExactAlarms()` geprüft; ist es `false`, wird `setAndAllowWhileIdle` (inexakt) verwendet und in **Heute** ein Zuverlässigkeits-Banner angezeigt. Bei Wechsel der Berechtigung (`ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`) wird neu geplant. **Beim Bau prüfen:** Gewährungsverhalten von `USE_EXACT_ALARM`/`SCHEDULE_EXACT_ALARM` auf der aktuellen Android-Version; `USE_EXACT_ALARM` ist bei Sideload unproblematisch, bei Play-Veröffentlichung richtlinienpflichtig (siehe /PF2610/). | LH: /LQ010/, /LZ340/ |
| /PF2230/ | **Entscheidung (laufende Timer):** Während ein Timer läuft (Dichteblock, Leiter-Pause, Schock-Pause, Stoppuhr für Fremdeinheiten; der Max-Test hat keinen Timer), läuft ein **Vordergrunddienst** `WorkoutTimerService` vom Typ **`specialUse`** (Unterart-Property `workout_interval_timer`) mit dauerhafter Benachrichtigung (Restzeit als Countdown-Chronometer, Aktionen Pause/Fortsetzen/Stopp). Der Dienst hält ein `PARTIAL_WAKE_LOCK` mit Timeout (Restdauer + 10 s), erzeugt Signale (Ton/Vibration, Vorwarnung, Tempo-Signal) selbst und beendet sich bei Timerende. Begründung Typwahl: `shortService` ist auf ca. 3 Minuten begrenzt (zu kurz für 15-Minuten-Dichteblock), `health` erfordert Sensor-/Aktivitätsberechtigungen, `mediaPlayback` wäre zweckfremd. **Beim Bau prüfen:** zulässige FGS-Typen und Start-Einschränkungen der aktuellen Android-Version. | LH: /LQ020/, /LB220/, /LB310/, /LB320/, /LZ040/ |
| /PF2240/ | **Entscheidung (Timer-Absicherung):** Zusätzlich zum Dienst wird für jedes Timer-Ende ≥ 20 s ein Alarm per `AlarmManager.setAlarmClock(…)` gestellt (Doze-befreit, höchste Priorität). Löst er aus und der Dienst lebt noch, wird er ignoriert; ist der Prozess getötet worden, erzeugt der Empfänger das Ende-Signal und eine Benachrichtigung. Timer-Zustand wird bei jedem Start/Pause/Fortsetzen sofort in `timer_state` gespeichert. | LH: /LQ010/, /LQ020/ |
| /PF2250/ | **Entscheidung (Zeitbasis Timer):** Laufzeit wird mit `elapsedRealtime` gemessen (monoton, unabhängig von Uhrzeitänderungen); gespeichert werden zusätzlich die **Wanduhr-Endzeit** (`ends_at` als Instant) und der Boot-Zähler (`Settings.Global.BOOT_COUNT`). Nach einem Neustart (Boot-Zähler geändert) gilt die Wanduhr-Endzeit: ist sie vorbei, wird der Timer als „beendet (während Neustart)" markiert und eine Benachrichtigung erzeugt; liegt sie in der Zukunft, wird der Timer beim nächsten Öffnen der App mit der Restzeit `ends_at − now` angeboten (Fortsetzen/Beenden), nicht automatisch gestartet. | LH: /LQ020/, /LQ160/, /LZ340/ |
| /PF2260/ | **Entscheidung (WorkManager):** WorkManager nur für nicht zeitkritische Aufgaben: täglicher Wartungsjob (`DailyMaintenanceWorker`, ~03:00, Bedingung „Gerät inaktiv" nicht gesetzt): Prüfung Backup-Erinnerung (/LE920/), Bereinigung `reminder_log` > 90 Tage, Neuberechnung Cache-Werte (Erledigungsgrade), Sicherheitsnetz „alle Alarme neu stellen". | LH: /LF486/, /LE920/, /LQ110/ |
| /PF2270/ | **Entscheidung (Wiederherstellung):** Ein `SystemEventReceiver` empfängt `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`, `DATE_CHANGED` (nur als Zusatzsignal) und `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` und ruft `AlarmCoordinator.rescheduleAll(reason)` auf. Zusätzlich bei jedem App-Start (`Application.onCreate` → Prozessstart) und bei Rückkehr in den Vordergrund. Kein Vordergrunddienst wird beim Booten gestartet. `LOCKED_BOOT_COMPLETED` wird nicht genutzt (DB liegt im credential-geschützten Speicher; Erinnerungen setzen nach dem ersten Entsperren ein). | LH: /LZ340/, /LQ010/, /LQ160/ |

### 2.3 Berechtigungen und Verhalten bei Ablehnung (löst /OP020/)

| ID | Festlegung | LH |
|---|---|---|
| /PF2310/ | **Entscheidung:** Manifest-Berechtigungen (vollständige Liste): `POST_NOTIFICATIONS` (Laufzeit, API ≥ 33), `USE_EXACT_ALARM` (API ≥ 33), `SCHEDULE_EXACT_ALARM` (maxSdk 32), `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` (API ≥ 34), `WAKE_LOCK`, `VIBRATE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. Keine weiteren (kein Internet, kein Speicherzugriff – Export/Import über Storage Access Framework, keine Kamera, keine Sensoren, kein Standort). | LH: /LQ090/, /LZ340/, /LQ010/ |
| /PF2320/ | Berechtigungen werden **im Kontext** angefragt: in der Ersteinrichtung (Schritt „Erinnerungen", /LB140/) und sonst beim ersten Einschalten einer Funktion, die sie braucht. Vorab erklärt ein Satz den Zweck. | LH: /LB140/, /LF506/ |
| /PF2330/ | **Verhalten bei Ablehnung:** (a) *Benachrichtigungen abgelehnt:* App bleibt voll nutzbar; Erinnerungen und Timer-Signale werden nicht angezeigt, Timer-Signale (Ton/Vibration) laufen im Vordergrund weiter; **Heute** zeigt ein dauerhaftes, wegklickbares Banner „Erinnerungen sind aus – Benachrichtigungen erlauben" mit Sprung in die System-Einstellung. (b) *Exakte Alarme nicht erlaubt:* inexakte Alarme + Banner „Erinnerungen können sich verspäten". (c) *Akku-Ausnahme abgelehnt:* keine Funktionseinschränkung, nur Hinweis im Diagnose-Screen. Es gibt keine wiederholten Nachfragen; der Status ist jederzeit in **Einstellungen → Zuverlässigkeit** sichtbar. | LH: /LQ010/, /LZ100/ |

### 2.4 Akku-Optimierung, Doze und Herstellerspezifika (löst /OP030/)

| ID | Festlegung | LH |
|---|---|---|
| /PF2410/ | **Entscheidung:** Die App fragt **einmalig** in der Ersteinrichtung (und jederzeit über **Einstellungen → Zuverlässigkeit**) per `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` nach Ausnahme von der Akku-Optimierung, mit Erklärung „damit Satz-Erinnerungen pünktlich kommen". Begründung: Exakte Alarme sind zwar Doze-fest, viele Hersteller (Xiaomi/MIUI-HyperOS, Huawei, Oppo/OnePlus/Realme, Samsung „Ungenutzte Apps in Standby") beenden Apps aber zusätzlich. Bei Sideload (/PF2610/) gibt es dafür keine Richtlinienbeschränkung. | LH: /LQ010/, /LZ340/ |
| /PF2420/ | Screen **Zuverlässigkeit** (unter Einstellungen) zeigt Ampelstatus für: Benachrichtigungen erlaubt, exakte Alarme erlaubt, Akku-Optimierung ausgenommen, Kanal „Satz-Erinnerungen" nicht stummgeschaltet, Hersteller erkannt (`Build.MANUFACTURER`) mit statischem, geräteherstellerspezifischem Hilfetext (z. B. „Samsung: Akku → Hintergrundnutzungslimits → App zu ‚Nie im Standby' hinzufügen"). Texte liegen offline in der App, kein Link ins Internet. | LH: /LQ010/, /LQ100/ |
| /PF2430/ | **Selbstdiagnose:** Jede ausgelöste Erinnerung protokolliert geplanten und tatsächlichen Zeitpunkt in `reminder_log`. Der Zuverlässigkeits-Screen zeigt die Verspätung der letzten 7 Tage (Median, Maximum, Anzahl > 5 min). Ab einer Verspätung > 5 min in mehr als 10 % der Fälle zeigt **Heute** einen Hinweis mit Sprung zum Zuverlässigkeits-Screen. | LH: /LQ010/ |
| /PF2440/ | Akku-Budget: Im Hintergrund ohne laufenden Timer existieren nur einzelne Alarme (≤ ca. 20 Weckvorgänge pro Tag) und ein täglicher Worker; kein Polling, keine dauerhaften Dienste, keine Sensoren. Wake-Locks nur während laufender Timer mit Timeout. | LH: /LQ110/ |

### 2.5 Widget (/OP190/)

| ID | Festlegung | LH |
|---|---|---|
| /PF2510/ | **Entscheidung (Machbarkeit /OP190/):** Ein Startbildschirm-Widget ist mit **Jetpack Glance** machbar, einschließlich **Abhaken direkt im Widget** (`actionRunCallback` → `ActionCallback` schreibt einen Satz in die DB und aktualisiert Widget und Erinnerungsplanung). Umfang: Größe 3×2 (anpassbar bis 4×3): Tagestyp (Farbe + Text), je aktiver Übung „erledigt/Ziel" und eine Taste „+1 Satz"; bei Ruhetag/Pause nur Status. Aktualisierung bei jeder relevanten Datenänderung (`GlanceAppWidget.updateAll`) und beim Tageswechsel; kein periodisches Aktualisieren (`updatePeriodMillis = 0`). Priorität Wunsch → Umsetzung nach MVP (Meilenstein M6). | LH: /LZ130/, /LB350/ |
| /PF2520/ | Bis das Widget existiert, wird /LQ040/ (≤ 2 Tipps aus Benachrichtigung **oder Startbildschirm**) über (a) die Aktion „Erledigt" in der Satz-Erinnerung (1 Tipp) und (b) eine **App-Verknüpfung** (statischer Shortcut „Satz abhaken" → öffnet **Verteilte Sätze**, dort 1 Tipp = 2 Tipps) erfüllt. | LH: /LQ040/ |

### 2.6 Verteilung (/OP200/)

| ID | Festlegung | LH |
|---|---|---|
| /PF2610/ | **Empfehlung/Entscheidung (/OP200/, Auftraggeber kann widersprechen):** Erste Version wird **per signierter Release-APK selbst installiert** (Sideload über USB/`adb install` oder Datei). Begründung: (1) Einzelnutzer, kein Store-Nutzen; (2) keine Play-Richtlinienprüfung für `USE_EXACT_ALARM`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` und FGS-Typ `specialUse`; (3) kein Entwicklerkonto, keine Datenschutzerklärung im Store nötig; (4) schnellere Iteration. Nachteil: keine automatischen Updates – Updates werden über dieselbe signierte APK installiert (Daten bleiben erhalten). | LH: /LZ250/, /LZ350/ |
| /PF2620/ | Signatur: ein eigener Release-Keystore, **außerhalb** des Projektordners gesichert (zwei Kopien, Passwort im Passwortmanager des Auftraggebers). Verlust des Schlüssels verhindert Updates ohne Neuinstallation (Datenübernahme dann nur per Export/Import). `versionCode` steigt mit jedem Build monoton. | LH: /LQ080/ |
| /PF2630/ | Spätere Store-Veröffentlichung bleibt möglich; dafür nötig: `USE_EXACT_ALARM` durch `SCHEDULE_EXACT_ALARM` ersetzen (Nutzer muss zustimmen), FGS-Begründung, Datenschutzerklärung. Kein Code-Pfad darf das ausschließen. | LH: /LZ250/ |

---

## 3. Systemarchitektur

### 3.1 Module und Schichten

| ID | Festlegung | LH |
|---|---|---|
| /PF3010/ | **Entscheidung:** Gradle-Module: `:app` (Application, Navigation, alle Feature-Screens, ViewModels, Theme), `:core:domain` (reines Kotlin/JVM: Modell, Fachregeln, Planer, Use Cases, Repository-Schnittstellen, `AppClock`), `:core:data` (Room-Datenbank, DAOs, Entities, Repository-Implementierungen, Export/Import, Seed-Daten), `:core:platform` (Benachrichtigungen, AlarmManager, Timer-Dienst, Receiver, WorkManager, Signalausgabe, Widget, PDF-Rendering). Abhängigkeiten nur in Pfeilrichtung: `app → domain, data, platform`; `data → domain`; `platform → domain`. `:core:domain` hat keine Android-Abhängigkeit. Verworfen: ein Modul (Fachlogik-Tests bräuchten Android-Klassen), Feature-Module je Screen (Overhead für Einzelprojekt). | LH: /LZ050/, /LQ080/ |
| /PF3020/ | Paketstruktur (Basis `de.martin.trainingsplan`, ASCII): siehe Abschnitt 3.2. | LH: /LZ050/ |

### 3.2 Paketstruktur

```
:core:domain   de.martin.trainingsplan.domain
  model/        DayType, Movement, Exercise, Stage, TrainingDay, GtgSet, LadderSession, DensityBlock,
                ShockSession, BssSession, MaxTest, ActivityTemplate, ActivityEntry, Pause, DayAdjustment, ...
  time/         AppClock, WeekCalc (Wochenbeginn, Programmwoche), LocalTimeRange, ZonedIntervals
  plan/         WeekPlanResolver, DayTypeResolver, DayProgramBuilder, DeloadCalculator, VolumeFactors
  gtg/          SetSizeCalculator, GtgReminderPlanner, AvailabilityCalculator, TechniqueCheckPolicy
  ladder/       LadderEngine (Zustandsautomat), LadderRestPolicy
  density/      DensityEngine, DensityComparison
  shock/        ShockEngine, DepthJumpUnlock
  progression/  ProgressionPolicy, StageSuggestion
  adjust/       AdjustmentReconciler (Absenkung/Anhebung), SwapService
  pause/        PauseService, ReentryPolicy
  warning/      WarningEngine, WarningRule (je Regel eine Klasse)
  activity/     LoadProfile, LoadConflictDetector
  stats/        CompletionCalculator, WeeklyReview, ProgressSeries
  settings/     SettingKey<T>, SettingsCatalog (alle Schlüssel, Defaults, Validierung, Gruppen)
  repo/         Repository-Schnittstellen
  usecase/      Use Cases mit Fachlogik (z. B. LogGtgSetUseCase, ReportActivityTodayUseCase)

:core:data     de.martin.trainingsplan.data
  db/           TrainingDatabase, entity/, dao/, migration/, converter/
  repo/         *RepositoryImpl
  seed/         SeedData (Übungen, Stufen, Aktivitätsarten, Wochenplan, Boxen, Zeitfenster)
  io/           JsonExporter, JsonImporter, JsonMigrator, CsvExporter, CsvImporter, ImportValidator

:core:platform de.martin.trainingsplan.platform
  alarm/        AlarmCoordinator, AlarmReceiver, SystemEventReceiver
  notify/       NotificationChannels, NotificationFactory, NotificationActionReceiver
  timer/        WorkoutTimerService, TimerController, SignalPlayer
  work/         DailyMaintenanceWorker
  widget/       TodayWidget (Glance), WidgetActions
  pdf/          WeekPdfRenderer

:app           de.martin.trainingsplan
  ui/theme, ui/components, ui/nav
  feature/today, week, gtg, shock, ladder, bss, density, maxtest, restday, history,
          exercises, settings, help, onboarding, activity, activitytypes, pause, reliability
```

### 3.3 Komponentendiagramm

```mermaid
flowchart TB
  subgraph APP[":app – UI"]
    NAV[NavHost / Bottom-Navigation]
    VM[ViewModels - UiState StateFlow]
    SCR[Compose Screens]
  end
  subgraph DOM[":core:domain – reines Kotlin"]
    UC[Use Cases]
    PLAN[WeekPlanResolver / DayTypeResolver / DayProgramBuilder]
    GTG[GtgReminderPlanner]
    ENG[Ladder- / Density- / Shock-Engine]
    WARN[WarningEngine]
    ADJ[AdjustmentReconciler]
    REPOI[Repository-Interfaces]
    CLK[AppClock]
  end
  subgraph DATA[":core:data"]
    DB[(Room trainingsplan.db)]
    REPO[Repository-Implementierungen]
    IO[JSON/CSV Export-Import]
  end
  subgraph PLAT[":core:platform"]
    AC[AlarmCoordinator]
    AR[AlarmReceiver / SystemEventReceiver]
    NF[NotificationFactory + ActionReceiver]
    TS[WorkoutTimerService FGS]
    WM[DailyMaintenanceWorker]
    WG[Glance-Widget]
  end
  SCR --> VM --> UC
  UC --> PLAN & GTG & ENG & WARN & ADJ
  UC --> REPOI
  REPO -.implementiert.-> REPOI
  REPO --> DB
  IO --> DB
  UC -->|DomainEvent| AC
  AC --> GTG
  AR --> AC
  AR --> NF
  NF -->|Aktion erledigt/später/auslassen| UC
  TS --> UC
  VM --> TS
  WM --> AC
  WG --> UC
```

### 3.4 Datenfluss und Zustandsverwaltung

| ID | Festlegung | LH |
|---|---|---|
| /PF3030/ | **Lesefluss:** DAO liefert `Flow<…>` → Repository mappt Entities auf Domänenmodelle → Use Case kombiniert (`combine`) mit Einstellungen und `AppClock` → ViewModel bildet `UiState` (`stateIn(viewModelScope, WhileSubscribed(5_000), initial)`) → Screen rendert. Kein Screen liest direkt aus DAOs. | LH: /LZ050/, /LQ030/ |
| /PF3040/ | **Schreibfluss:** Screen ruft ViewModel-Methode → ViewModel aktualisiert `UiState` **optimistisch sofort** (für Tipp-Zähler und Abhaken) → Use Case schreibt in **einer** Room-Transaktion → Use Case sendet ein `DomainEvent` (z. B. `GtgSetLogged`, `ActivityChanged`, `PlanChanged`, `SettingsChanged`, `PauseChanged`) an den `DomainEventBus` (`MutableSharedFlow`, App-Scope). | LH: /LQ030/, /LQ080/ |
| /PF3050/ | **Folgeverarbeitung („Reconcile-Pipeline"):** Ein App-weiter `PlanCoordinator` (Singleton, Coroutine im `ApplicationScope`) reagiert auf `DomainEvent`s in fester Reihenfolge: (1) `AdjustmentReconciler` (automatische Absenkung/Anhebung, Kap. 5.9), (2) `TrainingDay`-Cache (Tagestyp effektiv, Erledigungsgrad) aktualisieren, (3) `WarningEngine` neu auswerten (aktuelle Woche ± 1 Tag), (4) `AlarmCoordinator.rescheduleAll()`, (5) Widget aktualisieren. Schritte sind idempotent; mehrere Ereignisse innerhalb 300 ms werden zusammengefasst (`debounce`), Benachrichtigungsaktionen umgehen das Debounce (sofortige Neuplanung). Die Pipeline läuft auch aus Receivern (über `goAsync()` + `EntryPoint`). | LH: /LF110/, /LF526/, /LF162/, /LQ010/ |
| /PF3060/ | **Zustand laufender Einheiten:** Geführte Abläufe (Leiter, Dichteblock, Schock, Split Squats, Max-Test) speichern jeden Schritt sofort in der DB (Session-Status `RUNNING`). ViewModels stellen den Zustand nach Prozess-Tod aus der DB wieder her (nicht aus `SavedStateHandle`); `SavedStateHandle` hält nur Navigationsargumente und nicht gespeicherte Formular-Eingaben (z. B. Fremdeinheit-Formular). Beim Öffnen von **Heute** wird eine laufende Einheit als Leiste „Einheit fortsetzen" angezeigt. | LH: /LQ080/, /LB230/, /LB220/ |
| /PF3070/ | **Fehlerbehandlung:** DB-Schreibfehler werden als Snackbar „Konnte nicht speichern – erneut versuchen" gezeigt; der optimistische Zustand wird zurückgerollt. Unerwartete Ausnahmen werden in eine lokale Datei `logs/crash.txt` (max. 256 KB, rotierend) geschrieben; kein Versand. Der Nutzer kann die Datei im Zuverlässigkeits-Screen exportieren. | LH: /LQ080/, /LQ090/ |

---

## 4. Domänenmodell und Datenbankschema

### 4.1 Konventionen

| ID | Festlegung | LH |
|---|---|---|
| /PF4010/ | **Schlüssel:** Alle Tabellen mit Nutzerdaten haben `id TEXT PRIMARY KEY` mit **UUID v4** (Ausnahmen: `training_day`, `day_item_status`, `week_override`, `week_review`, `app_setting` mit fachlichem Schlüssel). Begründung: stabile IDs über Export/Import und Zusammenführen ohne Neuzuordnung (/PF4520/). Seed-Datensätze haben feste, lesbare IDs (z. B. `ex-push`, `act-cycling`, `appt-boxing`). | LH: /LD160/, /LF484/ |
| /PF4020/ | **Typen:** Kalenderdatum `TEXT` ISO `yyyy-MM-dd` (lokales Datum des Trainingstags); Zeitpunkt `INTEGER` Epoch-Millisekunden UTC, ergänzt um `zone_id TEXT` (IANA) bei allen Ereignissen, deren lokale Uhrzeit fachlich relevant ist; Uhrzeit ohne Datum `INTEGER` Minuten seit Mitternacht (0–1439); Wochentag `INTEGER` ISO 1 = Mo … 7 = So; Wochentagsmenge `INTEGER` Bitmaske (Bit 0 = Mo … Bit 6 = So); Aufzählungen `TEXT` mit stabilen englischen Konstanten (Room-`TypeConverter`, unbekannte Werte beim Lesen → Fehler im Import, Fallback im Betrieb); Wahrheitswerte `INTEGER` 0/1. Alle Tabellen mit Nutzerdaten haben `created_at` und `updated_at`. | LH: /LQ160/, /LD160/ |
| /PF4030/ | **Aufzählungen (Domäne):** `DayType = REST(0) < LIGHT(1) < MEDIUM(2) < HEAVY(3)`; `Movement = PUSH, PULL, LEGS, PLYO`; `Intensity = LIGHT, MEDIUM, HARD`; `LoadLevel = NONE(0), LIGHT(1), MEDIUM(2), HIGH(3)`; `LoadArea = LEGS, PUSH, PULL_SHOULDERS, CORE, ENDURANCE`; `SessionStatus = RUNNING, COMPLETED, ABORTED`. Anzeige-Texte kommen ausschließlich aus Ressourcen. | LH: /LF010/, /LF512/ |
| /PF4040/ | **Integrität:** Fremdschlüssel mit `ON DELETE CASCADE` für Kind-Tabellen (Sätze einer Einheit), `ON DELETE RESTRICT` für Stammdaten mit Protokollbezug (Übung, Stufe, Aktivitätsart) – solche Stammdaten werden statt gelöscht **deaktiviert** (`active = 0`), wenn Protokolle darauf verweisen. Fremdschlüssel-Spalten sind indiziert. | LH: /LQ080/, /LF510/ |
| /PF4050/ | **Mengengerüst:** ≤ 50 000 Zeilen in Protokolltabellen. Alle Listen- und Verlaufsabfragen nutzen Indizes auf `date` bzw. `(exercise_id, date)`; Verlauf lädt seitenweise (Paging 3, 60 Tage je Seite). Ziel: jede UI-Abfrage < 50 ms auf Referenzgerät mit 50 000 Einträgen (Kap. 8). | LH: /LQ030/ |

### 4.2 Tabellen

Notation: `PK` Primärschlüssel, `FK→` Fremdschlüssel, `UQ` eindeutig, `IX` Index, `?` darf NULL sein.

| ID | Tabelle(n) und Felder | LH |
|---|---|---|
| /PF4110/ | **`user_profile`** (genau eine Zeile, `id = 'profile'`): `display_name TEXT?`, `program_start_date TEXT` (/LE090/), `onboarding_completed_at INTEGER?`, `disclaimer_accepted_at INTEGER?`, `created_at`, `updated_at`. Sprache: Einstellung /LE880/. „Wochen Grundlagenarbeit" wird **berechnet** (/PF5530/), nicht gespeichert. Keine Kontaktdaten. | LH: /LD010/ |
| /PF4120/ | **`week_template`**: `id PK`, `valid_from TEXT UQ`, `created_at`, `updated_at`. **`week_template_day`**: `template_id FK→week_template`, `day_of_week INTEGER (1–7)`, `day_type TEXT`, `shock_exercise_id TEXT? FK→exercise` (nur bei HEAVY), `density_mode TEXT` (`NONE`, `FIXED`, `ALTERNATE`), `density_exercise_id TEXT? FK→exercise`, `density_alt_exercise_id TEXT? FK→exercise` (zweite Übung bei `ALTERNATE`); `PK(template_id, day_of_week)`. Gültig ist für ein Datum die Vorlage mit größtem `valid_from ≤ Datum`. | LH: /LD020/, /LF010/, /LF030/ |
| /PF4130/ | **`fixed_appointment`**: `id PK`, `name TEXT`, `active INTEGER`, `days_mask INTEGER`, `start_min INTEGER`, `end_min INTEGER` (> `start_min`; Termine über Mitternacht nicht unterstützt), `buffer_before_min INTEGER`, `buffer_after_min INTEGER`, `sort_order INTEGER`. Seed: `appt-boxing` „Boxen", Mi+Fr, 19:00–20:30, 120/0 Min. **`appointment_exception`**: `id PK`, `appointment_id FK→fixed_appointment`, `date TEXT` (ursprüngliches Datum), `kind TEXT` (`SUSPENDED`, `MOVED`), `new_date TEXT?`, `new_start_min INTEGER?`, `new_end_min INTEGER?`, `reason TEXT?`; `UQ(appointment_id, date)`. | LH: /LD030/, /LF120/, /LF160/ |
| /PF4140/ | **`exercise`**: `id PK`, `builtin_key TEXT? UQ` (z. B. `push`, `pull`, `squat`, `bss`, `jump_squat`, `explosive_pushup`, `depth_jump`), `name TEXT`, `movement TEXT`, `current_stage_id TEXT? FK→exercise_stage`, `active INTEGER`, `gtg_capable INTEGER`, `gtg_enabled INTEGER` (/LE310/), `density_capable INTEGER`, `set_size_override INTEGER?` (/LE260/, NULL = berechnet), `set_size_override_at INTEGER?`, `sort_order INTEGER`, `is_builtin INTEGER`. **`exercise_stage`**: `id PK`, `exercise_id FK→exercise`, `order_index INTEGER` (0 = leichteste), `name TEXT`, `short_description TEXT`, `technique_notes TEXT`, `unilateral INTEGER` (je Seite zu zählen), `builtin_key TEXT? UQ`, `active INTEGER`; `UQ(exercise_id, order_index)`. Eingebaute Texte stehen als Ressourcen-Schlüssel (`@string/…`-Name) in der Spalte, damit sie übersetzbar bleiben; vom Nutzer angelegte Texte als Klartext (Präfix-Regel `res:`). | LH: /LD040/, /LF400/, /LF414/ |
| /PF4150/ | **`max_test`**: `id PK`, `exercise_id FK`, `stage_id FK`, `date TEXT`, `performed_at INTEGER`, `zone_id TEXT`, `clean_reps INTEGER (0–500)`, `percent_used INTEGER`, `rounding_used TEXT`, `computed_set_size INTEGER`, `reason TEXT` (`ONBOARDING`, `AFTER_DELOAD`, `MANUAL`, `STAGE_CHANGE`, `REENTRY`), `input_mode TEXT` (`COUNTER`, `NUMBER`), `request_id TEXT? FK→max_test_request`; `IX(exercise_id, performed_at)`. **`max_test_request`**: `id PK`, `exercise_id FK`, `reason TEXT`, `created_date TEXT`, `fulfilled_by_test_id TEXT?`, `dismissed_at INTEGER?`, `last_reminded_at INTEGER?`; offen = weder erfüllt noch verworfen. | LH: /LD050/, /LF170/, /LF200/ |
| /PF4160/ | **`training_day`**: `date TEXT PK`, `week_start TEXT IX`, `planned_type TEXT` (Momentaufnahme aus der Vorlage beim Anlegen), `effective_type TEXT` (Cache aus /PF5110/), `is_deload INTEGER`, `paused INTEGER`, `volume_factor_pct INTEGER` (Cache), `note TEXT?` (/LF478/), `completion REAL?` (0–1, NULL bei Pause/Ruhe; Cache aus /PF5860/), `updated_at`. Zeile wird angelegt, sobald der Tag erstmals „heute" ist oder etwas für ihn gespeichert wird; zukünftige Tage ohne Daten werden berechnet. **`day_item_status`**: `date TEXT`, `item_key TEXT` (`GTG:<exerciseId>`, `SHOCK`, `LADDER`, `BSS`, `DENSITY`, `TECH_CHECK`), `status TEXT` (`OPEN`, `DONE`, `SKIPPED_TODAY`, `DROPPED`), `snoozed_until INTEGER?`, `override_exercise_id TEXT?` (Übung ersetzt, /PF5740/), `volume_pct INTEGER?` (Block-Volumen gesenkt, /PF5740/), `updated_at`; `PK(date, item_key)`. | LH: /LD060/, /LF280/, /LF550/, /LF558/ |
| /PF4170/ | **`gtg_set`**: `id PK`, `date TEXT`, `performed_at INTEGER`, `zone_id TEXT`, `exercise_id FK`, `stage_id FK`, `planned_reps INTEGER`, `actual_reps INTEGER`, `below_min_gap INTEGER` (früher als Mindestabstand), `tc_slow INTEGER?`, `tc_hip_sag INTEGER?`, `tc_breath_hold INTEGER?` (Technik-Check, NULL = nicht gefragt), `rir INTEGER? (0–5)`, `source TEXT` (`APP`, `NOTIFICATION`, `WIDGET`, `SHORTCUT`, `IMPORT`); `IX(date, exercise_id)`, `IX(exercise_id, performed_at)`. Rückgängig = Zeile löschen (innerhalb des Tages). | LH: /LD070/, /LF250/ |
| /PF4180/ | **`ladder_session`**: `id PK`, `date TEXT IX`, `started_at`, `ended_at?`, `zone_id`, `order_mode TEXT` (`ALTERNATE`, `PUSH_THEN_PULL`), `status TEXT`, `rir INTEGER?`. **`ladder_movement`**: `id PK`, `session_id FK`, `movement TEXT` (`PUSH`, `PULL`), `exercise_id FK`, `stage_id FK`, `pull_variant TEXT?` (`PULLUP`, `ROW`), `top_rung_planned INTEGER`, `ladders_planned INTEGER`. **`ladder`**: `id PK`, `movement_id FK`, `ladder_index INTEGER (1…)`, `top_rung_target INTEGER`, `status TEXT` (`OPEN`, `RUNNING`, `DONE`, `ENDED_EARLY`). **`ladder_rung`**: `id PK`, `ladder_id FK`, `rung INTEGER`, `reps_target INTEGER`, `reps_done INTEGER`, `completed_at INTEGER`. **`ladder_reduction`**: `id PK`, `movement_id FK`, `ladder_index INTEGER`, `at_rung INTEGER`, `old_top INTEGER`, `new_top INTEGER`, `applied_to_rest INTEGER`, `created_at`. Abgeleitet (nicht gespeichert): Wdh. je Leiter, Summe je Bewegung, tatsächlich höchste Sprosse. | LH: /LD080/, /LF320/, /LF350/, /LF355/ |
| /PF4190/ | **`density_block`**: `id PK`, `date TEXT IX`, `exercise_id FK`, `stage_id FK`, `set_size INTEGER`, `per_side INTEGER` (Satzgröße gilt je Bein), `duration_planned_s INTEGER`, `duration_actual_s INTEGER?`, `started_at?`, `ended_at?`, `zone_id`, `status TEXT`, `tempo_enabled INTEGER`, `valid_sets INTEGER` (Cache), `prev_block_id TEXT?` und `prev_valid_sets INTEGER?` (Momentaufnahme des Vergleichswerts beim Start), `rir INTEGER?`. **`density_set`**: `id PK`, `block_id FK`, `idx INTEGER`, `elapsed_ms INTEGER` (seit Blockstart, ohne Pausen), `at INTEGER`, `counts INTEGER` (1 = zählt), `after_end INTEGER`. | LH: /LD090/, /LF362/, /LF366/, /LF368/ |
| /PF4200/ | **`shock_session`**: `id PK`, `date TEXT IX`, `exercise_id FK`, `stage_id FK`, `easing TEXT?` (`NONE`, `SOFA`, `BENCH`; /LE650/), `sets_planned INTEGER`, `reps_target INTEGER`, `rest_s INTEGER`, `started_at`, `ended_at?`, `zone_id`, `status TEXT`. **`shock_set`**: `id PK`, `session_id FK`, `idx INTEGER`, `reps INTEGER`, `ended_by TEXT` (`EXPLOSIVENESS_LOST`, `TARGET_REACHED`, `MANUAL`), `rest_actual_s INTEGER?` (Pause vor diesem Satz), `completed_at`. | LH: /LD100/, /LF384/, /LF386/ |
| /PF4210/ | **`bss_session`**: `id PK`, `date TEXT IX`, `stage_id FK`, `sets_planned INTEGER` (je Seite), `reps_target INTEGER?`, `rir INTEGER?`, `status TEXT`, `started_at`, `ended_at?`. **`bss_set`**: `id PK`, `session_id FK`, `side TEXT` (`LEFT`, `RIGHT`), `idx INTEGER`, `reps INTEGER`, `completed_at`; `UQ(session_id, side, idx)`. | LH: /LD110/, /LF040/ |
| /PF4220/ | **`self_assessment`**: `id PK`, `date TEXT IX`, `recorded_at`, `context TEXT` (`REST_DAY`, `WEEKLY_REVIEW`, `DAILY`, `AFTER_SESSION`), `elbows INTEGER? (1–5)`, `chest INTEGER?`, `shoulders INTEGER?`, `rir INTEGER? (0–5)`, `ref_type TEXT?` (`LADDER`, `DENSITY`, `GTG`, `SHOCK`, `BSS`), `ref_id TEXT?`, `note TEXT?`. **`week_review`**: `week_start TEXT PK`, `completed_at INTEGER?`, `note TEXT?`. | LH: /LD120/, /LF430/, /LF432/, /LF474/ |
| /PF4230/ | **`warning_event`**: `id PK`, `type TEXT` (`CONSECUTIVE_HEAVY`, `SHOCK_LIMIT`, `NO_REST_DAY`, `HEAVY_ON_APPOINTMENT_DAY`, `ZERO_RIR`, `LOAD_CONFLICT`, `JOINT_HIGH`, `WAVE_FLATTENING`, `HARD_ACTIVITY_RECOVERY`, `EARLY_SET`), `date TEXT`, `week_start TEXT`, `dedupe_key TEXT UQ`, `context_json TEXT`, `status TEXT` (`OPEN`, `ACKNOWLEDGED`, `IGNORED`, `RESOLVED`), `created_at`, `resolved_at?`. | LH: /LD130/, /LF464/ |
| /PF4240/ | **`progression_change`**: `id PK`, `exercise_id FK`, `old_stage_id TEXT?`, `new_stage_id FK`, `date TEXT`, `changed_at`, `reason TEXT` (`MANUAL`, `SUGGESTION_UP`, `SUGGESTION_DOWN`, `ONBOARDING`, `IMPORT`), `note TEXT?`. | LH: /LD140/, /LF408/ |
| /PF4250/ | **Einstellungen:** **`app_setting`**: `key TEXT PK`, `value TEXT` (JSON-kodierter Wert), `updated_at`. Fehlender Schlüssel = Default aus `SettingsCatalog`. Listenwertige Einstellungen in eigenen Tabellen: **`reminder_window`** (`id PK`, `day_scope TEXT` = `ALL`, `WEEKDAY`, `WEEKEND`, `MON`…`SUN`, `start_min`, `end_min`, `label TEXT?`, `sort_order`), **`quiet_period`** (`id PK`, `kind TEXT` = `NIGHT`, `CUSTOM`, `days_mask INTEGER`, `start_min`, `end_min` – darf über Mitternacht gehen, `label TEXT?`), sowie `fixed_appointment` (/PF4130/), `activity_template` (/PF4310/), `week_template_day` (/PF4120/), `exercise.gtg_enabled`/`set_size_override`/`current_stage_id` (/PF4140/). Zuordnung jeder /LE/-ID zu Speicherort und Schlüssel: Kap. 7. | LH: /LD150/, /LZ080/ |
| /PF4260/ | **Exportdatei** ist keine Tabelle; Format siehe /PF4510/–/PF4540/. Zeitpunkt des letzten Exports in `app_setting` `backup.lastExportAt`. | LH: /LD160/ |
| /PF4310/ | **`activity_template`**: `id PK`, `builtin_key TEXT? UQ`, `name TEXT`, `icon_key TEXT` (aus fester Symbolliste), `color_argb INTEGER`, `load_legs`, `load_push`, `load_pull_shoulders`, `load_core`, `load_endurance` (je `TEXT` LoadLevel), `typical_duration_min INTEGER (5–480)`, `default_intensity TEXT`, `buffer_before_min INTEGER (0–300)`, `buffer_after_min INTEGER (0–180)`, `lowering_steps INTEGER (0–2)`, `active INTEGER`, `sort_order INTEGER`. Seed siehe /PF5710/. | LH: /LD170/, /LF510/, /LF512/ |
| /PF4320/ | **`activity_entry`**: `id PK`, `template_id FK→activity_template`, `date TEXT IX`, `start_at INTEGER?` (NULL = Uhrzeit unbekannt), `zone_id TEXT`, `duration_min INTEGER?`, `intensity TEXT`, `effort INTEGER? (1–10)`, `distance_m INTEGER?`, `note TEXT?`, `status TEXT` (`PLANNED`, `RUNNING`, `DONE`, `NOT_HAPPENED`), `source TEXT` (`MANUAL`, `QUICK_ACTION`, `STOPWATCH`, `DUPLICATE`, `IMPORT`), `followup_state TEXT` (`NONE`, `PENDING`, `ASKED`, `ANSWERED`); `IX(status, start_at)`. Kein Wiederholungsmuster. | LH: /LD180/, /LF514/, /LF516/, /LF518/, /LF544/ |
| /PF4330/ | **`pause`**: `id PK`, `kind TEXT` (`PAUSE`, `REDUCED`), `start_date TEXT`, `end_date TEXT?` (NULL = unbefristet; inklusive), `started_at INTEGER`, `reason_category TEXT` (`ILLNESS`, `VACATION`, `OTHER`), `reason TEXT?`, `volume_factor_pct INTEGER?` (nur `REDUCED`), `counters_mode TEXT` (`PAUSE`, `CONTINUE`; Momentaufnahme von /LE991/ beim Anlegen), `origin TEXT` (`USER`, `REENTRY`), `reentry_decision TEXT?` (`ACCEPTED`, `ADJUSTED`, `DECLINED`), `reentry_of TEXT?` (Pause, aus der dieser reduzierte Modus hervorging). Zeiträume gleicher Art dürfen sich nicht überlappen (Prüfung im Use Case). | LH: /LD190/, /LF552/, /LF556/ |
| /PF4340/ | **`day_adjustment`**: `id PK`, `date TEXT IX`, `original_type TEXT`, `new_type TEXT`, `cause TEXT` (`AUTO_ACTIVITY`, `AUTO_APPOINTMENT_CANCEL`, `MANUAL`, `SWAP`, `PAUSE`), `trigger_ref TEXT?` (ID der auslösenden Fremdeinheit bzw. Termin-Ausnahme), `swap_group_id TEXT?`, `mode TEXT` (`APPLIED`, `SUGGESTED`), `undone INTEGER`, `undone_at INTEGER?`, `superseded INTEGER` (automatisch zurückgenommen, weil Auslöser entfiel), `created_at`. `UQ(date, cause, trigger_ref)` für automatische Anpassungen. | LH: /LD200/, /LF526/, /LF162/, /LF550/ |
| /PF4350/ | **`week_override`**: `week_start TEXT PK`, `deload TEXT` (`FORCE_ON`, `FORCE_OFF`), `created_at`. | LH: /LF426/ |
| /PF4360/ | **`timer_state`** (höchstens eine Zeile je `kind`): `id PK`, `kind TEXT` (`DENSITY`, `LADDER_REST`, `SHOCK_REST`, `STOPWATCH`), `ref_id TEXT` (Session/Fremdeinheit), `started_at INTEGER`, `started_elapsed INTEGER`, `boot_count INTEGER`, `duration_ms INTEGER?` (NULL = Stoppuhr), `ends_at INTEGER?`, `paused_elapsed INTEGER?`, `paused_total_ms INTEGER`, `state TEXT` (`RUNNING`, `PAUSED`, `FINISHED`, `CANCELLED`). | LH: /LQ020/, /LB220/ |
| /PF4370/ | **`reminder_log`**: `id PK`, `kind TEXT`, `planned_at INTEGER`, `fired_at INTEGER`, `exercise_ids TEXT?`, `action TEXT?` (`DONE`, `SNOOZE`, `SKIP_TODAY`), `action_at INTEGER?`. Aufbewahrung 90 Tage, nicht im Export. | LH: /LQ010/ |

### 4.3 ER-Diagramm

```mermaid
erDiagram
  week_template ||--|{ week_template_day : hat
  exercise ||--|{ exercise_stage : stufen
  exercise ||--o{ max_test : getestet
  exercise ||--o{ max_test_request : offen
  exercise ||--o{ progression_change : wechsel
  exercise ||--o{ gtg_set : saetze
  training_day ||--o{ day_item_status : bloecke
  training_day ||--o{ day_adjustment : anpassungen
  ladder_session ||--|{ ladder_movement : bewegungen
  ladder_movement ||--|{ ladder : leitern
  ladder ||--o{ ladder_rung : sprossen
  ladder_movement ||--o{ ladder_reduction : reduktionen
  density_block ||--o{ density_set : saetze
  shock_session ||--o{ shock_set : saetze
  bss_session ||--o{ bss_set : saetze
  fixed_appointment ||--o{ appointment_exception : ausnahmen
  activity_template ||--o{ activity_entry : eintraege
  pause ||--o{ day_adjustment : bewirkt
  activity_entry ||--o{ day_adjustment : loest_aus
  appointment_exception ||--o{ day_adjustment : loest_aus

  exercise {
    string id PK
    string builtin_key
    string movement
    string current_stage_id FK
    int gtg_enabled
    int set_size_override
  }
  exercise_stage {
    string id PK
    string exercise_id FK
    int order_index
    int unilateral
  }
  max_test {
    string id PK
    string exercise_id FK
    string stage_id FK
    string date
    int clean_reps
    int computed_set_size
    string reason
  }
  training_day {
    string date PK
    string planned_type
    string effective_type
    int is_deload
    float completion
  }
  gtg_set {
    string id PK
    string date
    string exercise_id FK
    int planned_reps
    int actual_reps
  }
  ladder_session {
    string id PK
    string date
    string status
  }
  density_block {
    string id PK
    string date
    string exercise_id FK
    int set_size
    int valid_sets
  }
  shock_session {
    string id PK
    string date
    string exercise_id FK
  }
  activity_entry {
    string id PK
    string template_id FK
    string date
    int start_at
    string intensity
    string status
  }
  day_adjustment {
    string id PK
    string date
    string original_type
    string new_type
    string cause
    string trigger_ref
    int undone
  }
  pause {
    string id PK
    string kind
    string start_date
    string end_date
  }
```

### 4.4 Versionierung und Migration

| ID | Festlegung | LH |
|---|---|---|
| /PF4410/ | DB-Version beginnt bei 1. Jede Änderung: Version +1, Migration in `data/db/migration/Migration_n_m.kt`, Schema-JSON in `core/data/schemas/` eingecheckt, Test `MigrationTest` migriert von **jeder** Vorversion bis zur aktuellen und prüft Datenerhalt an Beispieldaten. | LH: /LQ080/, /LQ140/ |
| /PF4420/ | Vor jeder Migration (beim ersten Start nach Update, erkannt an `PRAGMA user_version`) wird automatisch eine Kopie `trainingsplan.db.v<alt>.bak` im app-internen Speicher abgelegt (eine Kopie, die vorherige wird ersetzt). Schlägt die Migration fehl, startet die App im Modus „Wiederherstellung" mit Angebot Export der Sicherungskopie als Datei. | LH: /LQ080/ |
| /PF4430/ | Seed-Daten (Übungen, Stufen, Aktivitätsarten, Wochenplan, Boxen, Zeitfenster) werden beim Anlegen der DB (`RoomDatabase.Callback.onCreate`) in einer Transaktion eingefügt. Neue eingebaute Stufen in späteren Versionen werden per Migration ergänzt (Abgleich über `builtin_key`), ohne Nutzeränderungen zu überschreiben. | LH: /LF400/, /LF510/ |

### 4.5 Export- und Importformat (löst /OP150/ technisch)

| ID | Festlegung | LH |
|---|---|---|
| /PF4510/ | **JSON-Export (vollständig):** Datei `trainingsplan-export-YYYYMMDD-HHmm.json`, UTF-8. Wurzelobjekt: `format` = `"trainingsplan-app-export"` (Pflicht, Erkennung fremder Dateien), `formatVersion` (Ganzzahl, Start 1), `schemaVersion` (DB-Version), `appVersion`, `exportedAt` (ISO-Instant), `zoneId`, `scope` (`FULL`, `RANGE`, `LOGS_ONLY`; /LE915/), `range` (`{from, to}` oder `null`), `settings` (Objekt Schlüssel → Wert, alle `app_setting`-Zeilen inkl. Defaults ausgeschrieben), `tables` (Objekt Tabellenname → Array von Zeilen, Spaltennamen in camelCase, Werte gemäß /PF4020/). Enthaltene Tabellen: alle aus 4.2 außer `timer_state` und `reminder_log`. | LH: /LF482/, /LD160/, /LF540/ |
| /PF4520/ | **JSON-Import:** (1) Datei vollständig einlesen (max. 50 MB), (2) `format` prüfen – sonst Abbruch „keine Export-Datei dieser App", (3) `formatVersion` > unterstützt → Abbruch „mit neuerer App-Version erstellt"; < aktuell → In-Memory-Migration über `JsonMigrator`-Kette (v1→v2→…), (4) Validierung aller Zeilen (Pflichtfelder, Typen, Wertebereiche, Aufzählungen, Fremdschlüssel innerhalb der Datei), (5) Zusammenfassung anzeigen (Anzahl je Tabelle, Zeitraum) und **Bestätigung** einholen, (6) automatische Sicherung des aktuellen Bestands als `pre-import-<zeit>.json` (app-intern, letzte 3 behalten), (7) Schreiben in **einer** Transaktion, (8) `rescheduleAll`. Bei Fehler in (1)–(4) oder (7) bleibt der Bestand unverändert; Fehlermeldung nennt Tabelle, Zeile, Feld. | LH: /LF484/, /LQ130/, /LQ140/, /LQ080/ |
| /PF4530/ | **Importregeln (Dubletten):** `scope = FULL` → **Ersetzen**: alle Nutzertabellen werden geleert und aus der Datei befüllt, Einstellungen vollständig übernommen. `scope = RANGE`/`LOGS_ONLY` und CSV → **Zusammenführen**: Datensätze mit bereits vorhandener `id` werden **übersprungen** (vorhandener Datensatz gewinnt), neue werden eingefügt; Einstellungen werden nicht verändert; Stammdaten-Verweise (Übung, Stufe, Aktivitätsart), die lokal fehlen, werden aus der Datei übernommen, falls enthalten, sonst wird die Zeile mit Meldung verworfen. Ergebnisbericht: eingefügt / übersprungen / verworfen je Tabelle. | LH: /LF484/, /LQ130/ |
| /PF4540/ | **CSV-Export:** Eine Datei `trainingsplan-protokoll-YYYYMMDD.csv` im **Langformat** (eine Zeile je Ereignis), UTF-8 mit BOM, Trennzeichen `;`, Feldbegrenzer `"` (RFC 4180), Dezimaltrennzeichen `,`, Datum `yyyy-MM-dd`, Uhrzeit `HH:mm:ss` (lokal, Spalte `zeitzone`). Erste Zeile Kommentar `# trainingsplan-app-csv;formatVersion=1`, zweite Zeile Spaltenköpfe. Spalten in fester Reihenfolge: `typ;id;eltern_id;datum;uhrzeit;zeitzone;uebung;stufe;bewegung;leiter_nr;sprosse;satz_nr;seite;wdh_geplant;wdh_ist;zaehlt;dauer_s;satzgroesse;reserve;tagestyp;deload;aktivitaet;intensitaet;anstrengung;strecke_km;status;notiz`. Werte von `typ`: `TAG`, `MAX_TEST`, `SATZ_VERTEILT`, `LEITER_SPROSSE`, `LEITER_REDUKTION`, `DICHTEBLOCK`, `DICHTEBLOCK_SATZ`, `SCHOCK_SATZ`, `BSS_SATZ`, `SELBSTEINSCHAETZUNG`, `FREMDEINHEIT`, `STUFENWECHSEL`, `TAGESANPASSUNG`, `PAUSE`. Nicht belegte Spalten bleiben leer. | LH: /LF482/, /LF540/, /LD160/ |
| /PF4550/ | **CSV-Import:** Nur Protokolltypen (`SATZ_VERTEILT`, `MAX_TEST`, `FREMDEINHEIT`, `DICHTEBLOCK`/`_SATZ`, `LEITER_SPROSSE`, `SCHOCK_SATZ`, `BSS_SATZ`, `SELBSTEINSCHAETZUNG`, `TAG` nur `notiz`). Erkennung über Kommentarzeile oder exakte Spaltenköpfe. Akzeptiert `,` und `.` als Dezimaltrennzeichen. Übung/Stufe/Aktivität werden über Namen oder `id` aufgelöst; nicht auflösbar → Zeile verworfen. Zeilen mit vorhandener `id` → übersprungen; Zeilen ohne `id` → Dublettenprüfung über natürlichen Schlüssel (`typ`, `datum`, `uhrzeit`, `uebung`, `satz_nr`/`sprosse`). Ablauf wie /PF4520/ (Validierung vor Schreiben, eine Transaktion, Bericht). | LH: /LF484/, /LQ130/ |

---

## 5. Fachlogik

Alle Regeln dieses Kapitels liegen in `:core:domain` als reine Funktionen bzw. Klassen ohne Android-Abhängigkeit und erhalten „jetzt" ausschließlich über `AppClock` (/PF2080/). Pseudocode ist Kotlin-nah; `roundHalfUp(x)` rundet kaufmännisch auf eine ganze Zahl.

### 5.1 Woche, Wochenplan und Tagesprogramm

| ID | Festlegung | LH |
|---|---|---|
| /PF5010/ | **Woche:** `weekStart(d) = d.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))` mit `firstDayOfWeek` aus /LE080/. Angezeigte Wochennummer: bei Montag ISO-Kalenderwoche, sonst `WeekFields.of(firstDayOfWeek, 4)`. **Programmwoche** (1-basiert): `(weekStart(d) − weekStart(programStart)) / 7 + 1` mit `programStart` aus /LE090/. **Gezählte Woche** (für Deload und Grundlagenarbeit): jede Programmwoche, außer wenn /LE991/ = „pausieren" und an ≥ 4 ihrer 7 Tage eine Pause (`kind = PAUSE`) aktiv ist (**Annahme (fachlich)**, /OP260/). Wird /LE080/ geändert, gelten die neuen Wochengrenzen rückwirkend für alle Berechnungen; die App zeigt den Hinweis „Deload-Rhythmus kann sich um bis zu 6 Tage verschieben". | LH: /LE080/, /LE090/, /LQ160/, /LF552/ |
| /PF5020/ | **Vorlagenauflösung:** Der geplante Tagestyp eines Datums ist `template(d).day(d.dayOfWeek).dayType`, wobei `template(d)` die Vorlage mit größtem `valid_from ≤ d` ist. Für vergangene Tage mit `training_day`-Zeile gilt deren `planned_type` (Momentaufnahme). Seed: eine Vorlage mit `valid_from = programStart` und Mo HEAVY, Di MEDIUM, Mi LIGHT, Do REST, Fr LIGHT, Sa HEAVY, So MEDIUM. **Speichern einer Änderung** fragt „gilt ab: sofort / ab nächster Woche" (Vorauswahl /LE095/): „sofort" → `valid_from = heute` (bestehende Vorlage mit gleichem Datum wird ersetzt; `planned_type` von heute wird aktualisiert, frühere Tage bleiben); „nächste Woche" → `valid_from = weekStart(heute) + 7`. | LH: /LF010/, /LF020/, /LF030/, /LZ010/, /LE095/, /LE010/, /LE020/, /LE030/, /LE040/, /LE050/, /LE060/, /LE070/ |
| /PF5030/ | **Tagesprogramm (`DayProgramBuilder`)** erzeugt aus effektivem Tagestyp (/PF5110/), Datum, Einstellungen und Volumenfaktor (/PF5630/) eine **geordnete** Blockliste: HEAVY → `[GTG, SHOCK, LADDER, BSS]`; MEDIUM → `[GTG, DENSITY]`; LIGHT → `[GTG, TECH_CHECK]`; REST → `[REST_INFO, INTERIM_REVIEW, JOINT_CHECK]`. `GTG` nur, wenn /LE335/ den Tagestyp einschließt und mindestens eine Übung aktiv ist. `SHOCK` entfällt, wenn für den Tag „keine" Schock-Übung gesetzt ist. Blöcke mit Status `DROPPED` (/PF4160/) werden als „entfallen" eingeklappt angezeigt und bleiben manuell startbar (/LF558/). BSS-Abschluss: Vorgabe 3 Sätze je Bein, Ziel „1–3 Wdh. in Reserve", jede Seite einzeln abhakbar. | LH: /LF040/, /LF050/, /LF060/, /LF070/, /LF100/, /LF558/ |
| /PF5040/ | **Schock- und Dichteblock-Übung des Tages:** Schock-Übung aus `week_template_day.shock_exercise_id` (Seed Mo `jump_squat`, Sa `explosive_pushup`). Dichteblock: `density_mode = FIXED` → `density_exercise_id` (Seed Di `bss`); `ALTERNATE` → bei gerader gezählter Programmwoche (0-basiert) `density_exercise_id`, sonst `density_alt_exercise_id` (Seed So `push` / `pull`; Start mit Liegestützen – **Annahme (fachlich)** /OP110/); ist /LE530/ aus, immer `density_exercise_id`. Die Ziehen-Übung verwendet die aktuelle Stufe von `pull` (Rudern oder Klimmzüge). Erhält ein Tag durch Anhebung/Tausch einen Typ, für den die Vorlage dieses Wochentags keine Übung kennt, gilt: Schock = die von `jump_squat`/`explosive_pushup` am längsten nicht ausgeführte; Dichteblock = die von `bss`/`push`/`pull` am längsten nicht im Dichteblock trainierte (**Annahme (fachlich)** /OP270/). Vor Start ist die Übung in beiden Fällen änderbar. | LH: /LF080/, /LF090/, /LE520/, /LE530/, /LE620/ |
| /PF5050/ | **Tag tauschen/verschieben (/LF110/):** Aktion „Tag tauschen" wählt zwei Daten (Abstand ≤ 7 Tage, beide ≥ heute). Es entstehen zwei `day_adjustment`-Zeilen `cause = SWAP` mit gemeinsamer `swap_group_id`; Schock-/Dichteblock-Konfiguration wandert mit dem Tagestyp. „Auf morgen verschieben" = Tausch heute ↔ morgen. Rückgängig nimmt beide Zeilen zurück. Warnungen werden sofort neu berechnet (/PF3050/) und im Bestätigungs-Snackbar genannt. | LH: /LF110/ |
| /PF5060/ | **Manuelle Tagesanpassung:** Der Nutzer kann für jedes Datum ≥ heute den Tagestyp setzen (inkl. Ruhe) – `day_adjustment cause = MANUAL` – und einzelne Blöcke/Übungen auf „auslassen" setzen (`day_item_status = SKIPPED_TODAY`). Keine Begründung, keine Sperre. Der ursprünglich geplante Typ bleibt sichtbar („geplant: schwer"). Rückgängig jederzeit am selben Tag. Für vergangene Tage nur Notiz und Nachtragen von Protokollen. | LH: /LF550/, /LZ100/ |

### 5.2 Effektiver Tagestyp

| ID | Festlegung | LH |
|---|---|---|
| /PF5110/ | **`DayTypeResolver`** berechnet den effektiven Tagestyp nach folgender Vorrangregel (höchste zuerst): (1) aktive Pause → Status „pausiert"; (2) jüngste aktive manuelle Anpassung (`MANUAL`/`SWAP`); (3) automatische Absenkung (`AUTO_ACTIVITY`); (4) automatische Anhebung (`AUTO_APPOINTMENT_CANCEL`), nur wenn keine Absenkung aktiv; (5) geplanter Typ. „Aktiv" = `undone = 0 ∧ superseded = 0 ∧ mode = APPLIED`. | LH: /LF526/, /LF162/, /LF550/, /LF552/, /LD200/ |

```kotlin
fun resolve(date: LocalDate): EffectiveDay {
  val planned = plannedType(date)
  if (pauses.activeOn(date, PauseKind.PAUSE)) return EffectiveDay(planned, type = null, paused = true)
  val active = adjustments(date).filter { !it.undone && !it.superseded && it.mode == APPLIED }
  active.filter { it.cause in setOf(MANUAL, SWAP) }.maxByOrNull { it.createdAt }
    ?.let { return EffectiveDay(planned, it.newType, source = it.cause) }
  val lowering = active.filter { it.cause == AUTO_ACTIVITY }
  if (lowering.isNotEmpty()) return EffectiveDay(planned, lowering.minOf { it.newType }, source = AUTO_ACTIVITY)
  val raising = active.filter { it.cause == AUTO_APPOINTMENT_CANCEL }
  if (raising.isNotEmpty()) return EffectiveDay(planned, raising.maxOf { it.newType }, source = AUTO_APPOINTMENT_CANCEL)
  return EffectiveDay(planned, planned, source = PLAN)
}
```

| ID | Festlegung | LH |
|---|---|---|
| /PF5120/ | Alle nachgelagerten Regeln (Tagesprogramm, Erinnerungen, Warnungen, Schock-Zählung, Erledigungsgrad, Wochenauswertung) verwenden **ausschließlich** den effektiven Tagestyp. Deload-Rhythmus und Grundlagenwochen hängen **nicht** vom Tagestyp ab, sondern nur von gezählten Wochen (/PF5010/). | LH: /LF528/, /LF558/ |

### 5.3 Max-Test und Satzgröße

| ID | Festlegung | LH |
|---|---|---|
| /PF5210/ | **Satzgröße:** `p` = /LE210/ (30–80), `max` = saubere Wdh. des jüngsten Max-Tests der aktuellen Stufe (sonst der jüngste überhaupt). `raw = max · p`; abrunden `raw / 100`, kaufmännisch `(raw + 50) / 100`, aufrunden `(raw + 99) / 100` (Ganzzahlarithmetik, /LE220/); Ergebnis `max(result, minSetSize)` mit `minSetSize` = /LE230/. Beispiele (50 %, abrunden): Max 15 → 7; Max 9 → 4; Max 1 → 1. Ohne Max-Test: Satzgröße = /LE230/ und offener Max-Test-Hinweis. | LH: /LF180/, /LZ020/, /LE210/, /LE220/, /LE230/ |
| /PF5220/ | **Manuelle Überschreibung:** `exercise.set_size_override` (1–100) hat Vorrang; Anzeige mit Symbol „manuell" und Aktion „auf berechnet zurücksetzen" (setzt NULL). Ein neuer Max-Test hebt die Überschreibung **nicht** auf, zeigt aber „berechnet wären N". | LH: /LF190/, /LE260/ |
| /PF5230/ | **Max-Test-Ablauf:** Übung + aktuelle Stufe anzeigen, Hinweis „nur saubere Wiederholungen zählen – bei der ersten unsauberen aufhören", Eingabe per großem Tipp-Zähler (+1 je Tipp, −1-Taste) oder Zahlenfeld. Speichern erzeugt `max_test` mit berechneter Satzgröße und erfüllt offene `max_test_request` der Übung. Danach Progressions-Vorschlag (/PF5560/). Max-Tests gibt es für jede `gtg_capable`- und jede `density_capable`-Übung. | LH: /LF170/, /LF220/, /LB080/ |
| /PF5240/ | **Max-Test nach Deload:** Beim ersten Tageswechsel nach einer Deload-Woche (/PF5610/) und wenn /LE240/ ein ist, wird je aktiver GtG-Übung und je Übung, die in der gültigen Vorlage als Dichteblock-Übung vorkommt, ein `max_test_request` (`AFTER_DELOAD`) angelegt. Bis zur Erfüllung gilt die bisherige Satzgröße; **Heute** zeigt eine Karte „Max-Test offen: Liegestütze, Rudern". Ist eine Anforderung nach /LE270/ Tagen noch offen, kommt eine Hinweis-Benachrichtigung (danach alle /LE270/ Tage erneut, höchstens 3-mal). | LH: /LF200/, /LF424/, /LZ020/, /LE240/, /LE270/, /LB340/ |
| /PF5250/ | **Max-Test jederzeit / bei Stufenwechsel:** Aus Max-Test-Screen und Übungsdetail manuell startbar (`MANUAL`). Bei Stufenwechsel und /LE250/ ein: `max_test_request (STAGE_CHANGE)` und Dialog „Jetzt Max-Test für die neue Stufe?" (Jetzt / Später). Bis dahin bleibt die alte Satzgröße. | LH: /LF210/, /LE250/ |

### 5.4 Verteilte Sätze (Grease the Groove)

| ID | Festlegung | LH |
|---|---|---|
| /PF5310/ | **Satzziel je Übung und Tag:** `n = max(1, roundHalfUp(S · f))`, `m = min(n, max(1, roundHalfUp(M · f)))` mit `S` = /LE320/ (5–12), `M` = /LE325/, `f` = Volumenfaktor des Tages für „Satzanzahl verteilt" (/PF5630/). Gilt nur an Tagestypen gemäß /LE335/, für Übungen mit `gtg_enabled` (/LE310/; Seed: `push`, `pull` an, `squat` aus). Ruhetag: keine verteilten Sätze. „Tag erfüllt" für eine Übung bei ≥ `m` Sätzen. | LH: /LF230/, /LF240/, /LE310/, /LE320/, /LE325/, /LE335/ |
| /PF5320/ | **Abhaken:** Ein Tipp legt `gtg_set` mit `planned_reps = actual_reps = Satzgröße` an (bei /LE350/ = „immer" vorher Zahlendialog mit Satzgröße vorbelegt). Langer Druck → Wdh. abweichend eingeben. Rückgängig: Snackbar 5 s und in der Satzliste je Satz „löschen". Liegt der Satz < /LE330/ nach dem letzten Satz derselben Übung, wird `below_min_gap = 1` gesetzt und der Hinweis „Weniger als 15 Min seit dem letzten Satz – gezählt. Lieber kurz warten, damit der Satz sauber bleibt." gezeigt (Zahl aus Einstellung). Ist `n` erreicht, entfallen weitere Erinnerungen für die Übung (/PF5340/), weitere Sätze bleiben abhakbar. Faustregel-Hinweis (/LF310/) erscheint im GtG-Screen dauerhaft als Fußzeile und im ersten Erinnerungstext des Tages. | LH: /LF250/, /LF260/, /LF290/, /LF310/, /LE330/, /LE350/ |
| /PF5330/ | **Verfügbare Zeit (`AvailabilityCalculator`)** für Datum `d` und Zeitpunkt `now` – siehe Pseudocode unten. Zeitfenster aus `reminder_window` (Auswahl nach Modus /LE942/: gleich für alle Tage / Werktag–Wochenende / je Wochentag), abzüglich Nachtruhe (/LE944/) und weiterer Ruhezeiten (/LE946/), abzüglich Sperrintervalle fester Fremdtermine (`[Beginn − Puffer vor, Ende + Puffer nach]`, nach Ausnahmen) und flexibler Fremdeinheiten (`[Beginn − Puffer vor, Beginn + Dauer + Puffer nach]` je Vorlage, für `PLANNED`, `RUNNING` und noch nicht abgelaufene `DONE`; `RUNNING` ohne Ende: Ende = `now` + typische Dauer, Neuberechnung beim Stopp; Einträge ohne Uhrzeit sperren nichts). Nur Zeit ab `now` zählt, wodurch nachgetragene Einheiten nur ihren noch ausstehenden Teil sperren. | LH: /LF270/, /LF130/, /LF522/, /LZ030/, /LE942/, /LE944/, /LE946/, /LE140/, /LE150/, /LE976/ |

```kotlin
fun available(d: LocalDate, now: Instant, zone: ZoneId): List<Interval> {
  val windows   = windowsFor(d).map { it.toInterval(d, zone) }            // LocalTime → ZonedDateTime → Instant
  val quiet     = quietPeriodsCovering(d, zone)                          // inkl. Nachtruhe vom Vortag über Mitternacht
  val blocked   = fixedAppointmentOccurrences(d).map { it.blockInterval() } +
                  activityEntries(d, statuses = setOf(PLANNED, RUNNING, DONE)).mapNotNull { it.blockInterval(now) }
  return (windows - quiet - blocked).clipStart(now)                      // Intervall-Differenz, sortiert, disjunkt
}
```

| ID | Festlegung | LH |
|---|---|---|
| /PF5340/ | **Erinnerungsplanung (`GtgReminderPlanner`)**, Strategie nach /LE948/. Für jede Übung `e` mit offenem Rest `r = n − done(e) > 0` und Status nicht `SKIPPED_TODAY`/`DROPPED`: `earliest = max(now, letzterSatz(e) + gap, letzteErinnerung(e) + gap, snoozedUntil(e))` mit `gap` = /LE330/. **gleichmäßig:** Gesamtlänge `T` der verfügbaren Zeit ab `earliest`; `k = min(r, floor(T / gap) + 1)`; Zeitpunkte bei `(i + 0,5) · T / k` (i = 0…k−1) auf der verketteten verfügbaren Zeitachse, auf 5 Min gerundet, Mindestabstand `gap` erzwungen (zu späte Punkte entfallen). **feste Uhrzeiten:** je Zeitfenster Erinnerungen bei Fensterbeginn + j · gap (j = 0, 1, …) innerhalb des Fensters, Fenster reihum, bis `r` verteilt; Punkte in Ruhe-/Sperrzeiten oder vor `earliest` entfallen. **nur Hinweis morgens:** keine Satz-Erinnerungen, nur Morgen-Hinweis. Erinnerungen verschiedener Übungen, die ≤ 10 Min auseinanderliegen, werden auf den späteren Zeitpunkt zusammengelegt (ein Alarm, je Übung eine Benachrichtigung in einer Gruppe). Passen nicht alle `r` Sätze, zeigt **Heute** „noch 3 Sätze ohne Erinnerung – Zeitfenster zu knapp". Es wird nur der **früheste** Zeitpunkt als Alarm gestellt (/PF2210/); nach jedem Auslösen/jeder Änderung Neuplanung. | LH: /LF270/, /LF290/, /LZ030/, /LE948/, /LE940/, /LQ010/ |
| /PF5350/ | **Aktionen der Satz-Erinnerung:** „Erledigt" → `gtg_set` (Quelle `NOTIFICATION`, Zeit = Tipp-Zeitpunkt, Datum = heutiges lokales Datum), Benachrichtigung wird durch kurze Bestätigung ersetzt (bei < Mindestabstand mit Hinweistext), ggf. Technik-Check-Folge (/PF5360/). „Später" → `snoozed_until = now + /LE964/`; fällt der Zeitpunkt in Ruhe-/Sperrzeit, auf den nächsten verfügbaren Zeitpunkt verschoben. „Heute auslassen" → `day_item_status = SKIPPED_TODAY` für diese Übung, keine weiteren Erinnerungen heute. Aktionen auf Erinnerungen älter als 12 h öffnen nur die App. Jede Aktion wird in `reminder_log` vermerkt. | LH: /LF280/, /LB300/, /LE964/, /LQ040/ |
| /PF5360/ | **Technik-Check:** Gefragt nach jedem k-ten Satz (/LE340/: aus / jeder / jeder n-te) und an leichten Tagen zusätzlich einmal je Übung (Block `TECH_CHECK`, erster Satz ab dem zweiten). Drei Ja/Nein-Fragen: „Letzte Wiederholung langsam?", „Hüfte durchgehangen?", „Luft angehalten oder gepresst?" plus optional Reserve 0–5 (/LF430/). Wird eine Frage bejaht → Vorschlag „Satzgröße um 1 senken" (Wert /LE345/), ein Tipp übernimmt als manuelle Überschreibung (/PF5220/). Aus der Benachrichtigung heraus: Folge-Benachrichtigung mit „Technik ok" / „Auffällig" (öffnet Dialog). | LH: /LF300/, /LF060/, /LE340/, /LE345/ |
| /PF5370/ | **Deload und Erinnerungen (/LE958/):** „reduziert" → Planung mit deload-reduziertem `n`; „normal" → Erinnerungen für das nicht reduzierte Ziel, Anzeige zeigt dennoch das reduzierte Ziel; „aus" → keine Satz-Erinnerungen in Deload-Wochen. Satz-Erinnerungen global aus: /LE940/. | LH: /LE958/, /LE940/ |

### 5.5 Leitern (schwerer Tag)

| ID | Festlegung | LH |
|---|---|---|
| /PF5410/ | **Ablaufplan:** Bewegungen `PUSH` (Übung `push`, aktuelle Stufe, oberste Sprosse /LE410/) und `PULL` (Variante /LE415/; Klimmzüge → Stufe „Klimmzüge" von `pull`, Rudern → Stufe „Rudern unter dem Tisch"; oberste Sprosse /LE420/). Anzahl Leitern `L = max(1, roundHalfUp(/LE425/ · f))` je Bewegung (`f` Faktor „Anzahl Leitern", /PF5630/). Reihenfolge /LE430/: `ALTERNATE` → Drücken 1, Ziehen 1, Drücken 2, …; `PUSH_THEN_PULL` → Drücken 1…L, dann Ziehen 1…L. Jede Leiter: Sprossen 1 … `top` mit `reps_target = Sprossennummer`. | LH: /LF320/, /LF330/, /LF340/, /LE410/, /LE415/, /LE420/, /LE425/, /LE430/ |
| /PF5420/ | **Pausenformel (wachsende Pause):** Nach Sprosse `r` einer Leiter mit oberster Sprosse `T`: `pause(r) = min(G + Z · r, P_top)` für `r < T`, `pause(T) = P_top`. `G` = Grundwert, `Z` = Zuwachs je Sprosse (/LE440/, Standard 3 s und 3 s), `P_top` = /LE450/ (35 s). Nach der letzten Sprosse der gesamten Einheit keine Pause. **Beispiel** Leiter 1–5: 1 Wdh. → 6 s → 2 Wdh. → 9 s → 3 Wdh. → 12 s → 4 Wdh. → 15 s → 5 Wdh. → 35 s → nächste Leiter. Bei /LE455/ ein startet die Pause automatisch mit „Sprosse erledigt", sonst per Taste. Pausenende: Signal nach /LE962/. | LH: /LF345/, /LE440/, /LE450/, /LE455/, /LE962/ |
| /PF5430/ | **Zustandsautomat `LadderEngine`:** `READY → RUNG(m, i, r) → [Sprosse erledigt] → REST(pause) → RUNG(nächste) … → SESSION_DONE → RIR_PROMPT → COMPLETED`; jederzeit `ABORT` (mit Bestätigung, Status `ABORTED`, bisherige Sprossen bleiben). Jede erledigte Sprosse wird sofort als `ladder_rung` gespeichert; „weniger geschafft" erlaubt Eingabe `reps_done < reps_target`. **„Oberste Sprosse reduzieren"** (jederzeit): `newTop = max(1, currentTop − 1)`, `ladder_reduction` wird gespeichert. Ist die laufende Sprosse `r > newTop`, wird nach den tatsächlich sauberen Wdh. gefragt (Vorbelegung `r − 1`), die Leiter endet (`ENDED_EARLY`), es folgt die Pause `P_top`. Sonst läuft die Leiter bis `newTop`. Übernahme für die restlichen Leitern **derselben Bewegung** gemäß /LE460/ (immer / nie / fragen: Dialog „Für die restlichen Leitern übernehmen?"). Mehrfache Reduktion bis 1 möglich. | LH: /LF350/, /LF355/, /LE460/, /LB050/ |
| /PF5440/ | **Vorwochenvergleich Leiter:** Referenz = jüngste `COMPLETED`-Leitersitzung vor `weekStart(heute)`. Angezeigt je Bewegung: Summe Wdh., Leitern, oberste tatsächlich geschaffte Sprosse, Datum. Weicht Stufe oder Ziehen-Variante ab: „andere Stufe – kein direkter Vergleich". Wurde an diesem Tag noch keine Schock-Einheit gemacht, obwohl geplant, zeigt der Leiter-Start den Hinweis „Schockmethode zuerst – sie braucht Frische" (nicht blockierend). | LH: /LF355/, /LF380/ |

### 5.6 Dichteblock (mittlerer Tag)

| ID | Festlegung | LH |
|---|---|---|
| /PF5460/ | **Parameter:** Dauer `D = max(1, roundHalfUp(/LE510/ · f))` Minuten (`f` Faktor „Dichteblock-Dauer"); Satzgröße nach /LE525/: `bss` fest 5 je Bein (`per_side = 1`; ein Tipp = je Bein ein Satz), sonst „aus Max-Test" = Satzgröße nach /PF5210/ bzw. Überschreibung; Pausen frei. Satzgröße ist vor Start änderbar und dann für den Block fest. | LH: /LF360/, /LF362/, /LE510/, /LE525/ |
| /PF5470/ | **Zustandsautomat `DensityEngine`:** `IDLE → RUNNING ⇄ PAUSED → FINISHED`, `RUNNING/PAUSED → ABORTED` (Bestätigung). In `RUNNING` erzeugt jeder Tipp auf die Zählfläche einen `density_set` (`counts = 1`). Rückgängig: Snackbar 5 s für den letzten Satz; in der Satzliste je Satz Umschalter „zählt nicht" (`counts = 0`, bleibt sichtbar). In `PAUSED` werden Tipps ignoriert (Hinweis „Timer pausiert"). Bis 10 s nach Ende werden Tipps als `after_end = 1, counts = 0` gespeichert (umschaltbar). Vorwarnung /LE550/ vor Ende, Ende-Signal /LE962/. `valid_sets = count(counts = 1)`. | LH: /LF360/, /LF364/, /LF366/, /LE550/, /LB070/ |
| /PF5480/ | **Vorwochenvergleich:** Referenz = jüngster `FINISHED`-Block derselben Übung mit Datum < heute. Vergleichbar nur bei gleicher Stufe, Satzgröße, `per_side`, geplanter Dauer und Tempo-Einstellung; dann Anzeige „Vorwoche: 12 Sätze · 5 Wdh. · 15 Min" und live „+2". Sonst Hinweis „Satzgröße/Übung/Dauer geändert – kein direkter Vergleich". Abschaltbar /LE560/. Vergleichswert wird beim Start in `prev_block_id`/`prev_valid_sets` festgehalten. | LH: /LF368/, /LE560/ |
| /PF5490/ | **Fortschrittstest (Monatsauswertung):** Je Dichteblock-Übung Vergleich des ersten und letzten vergleichbaren Blocks der letzten 28 Tage: „Von 12 auf 16 Sätze in denselben 15 Minuten – stärker geworden." Anzeige im Verlauf und in der Wochenauswertung jeder vierten gezählten Woche. **Tempo-Variante** (/LE540/, Wunsch): Der Timer-Dienst gibt zyklisch Signale „runter" (Start), „unten" (nach `down` s), „hoch" (nach weiteren `pause` s); Zyklus = `down + pause + 1` s. | LH: /LF369/, /LF371/, /LE540/ |

### 5.7 Schockmethode

| ID | Festlegung | LH |
|---|---|---|
| /PF5510/ | **Ablauf:** Sätze `s = max(1, roundHalfUp(Sätze /LE630/ · f))` (`f` Faktor „Schock-Sätze"), Ziel-Wdh. aus /LE630/, Pause /LE635/. Je Satz großer Wiederholungszähler (+1 je Tipp) und die große Taste „Explosivität lässt nach – Satz beenden" (speichert gezählte Wdh., `EXPLOSIVENESS_LOST`). Bei Erreichen des Ziels endet der Satz automatisch (`TARGET_REACHED`). Danach startet der Pausentimer automatisch. Technikhinweis je Übung sichtbar (Jumpsquats: weich landen, Knie über den Zehenspitzen; explosive Liegestütze: Hände heben kurz ab, Erleichterung /LE650/; Niedersprung: Stufenhöhe /LE645/). Dauerziel ca. 5 Minuten; Hinweistext „kein Konditionstraining – wenige Wiederholungen, volle Pause". | LH: /LF384/, /LF386/, /LF388/, /LF392/, /LE630/, /LE635/, /LE645/, /LE650/, /LB040/ |
| /PF5520/ | **Reihenfolge und Wochenzählung:** Im Tagesprogramm steht `SHOCK` vor `LADDER` (/PF5030/). Wurde heute bereits eine Leitersitzung begonnen, zeigt der Schock-Start „Leitern wurden heute schon begonnen – Schockmethode gehört an den Anfang" (nicht blockierend). Wochenzahl = abgeschlossene Schock-Einheiten (≥ 1 Satz) der Woche + geplante, nicht entfallene `SHOCK`-Blöcke der restlichen Tage. Überschreitung von /LE610/ → Warnung (/PF5670/). Bei drei oder mehr schweren Tagen bleibt die Schockmethode an allen geplant, es wird nur gewarnt (**Annahme (fachlich)** /OP070/). | LH: /LF380/, /LF382/, /LE610/ |
| /PF5530/ | **Grundlagenwochen und Niedersprung-Freischaltung:** `grundlagenWochen` = Anzahl gezählter (/PF5010/), vollständig vergangener Programmwochen mit mindestens einem erledigten Trainingsblock oder verteilten Satz. Niedersprung ist auswählbar, sobald `grundlagenWochen ≥ /LE640/`. Bis dahin ist er in der Auswahl gesperrt dargestellt mit Fortschritt „4 von 6 Wochen Grundlagenarbeit". Manuelle Freischaltung über Dialog mit Warntext und Bestätigung; gespeichert als `shock.depthJump.manualUnlockAt`. | LH: /LF390/, /LE640/, /LD010/ |
| /PF5540/ | **Schock-Übungsbibliothek (Seed):** `jump_squat` „Jumpsquats", `explosive_pushup` „Explosive Liegestütze" (Erleichterung Sofa/Bank über /LE650/), `depth_jump` „Niedersprung" (gesperrt per /PF5530/). Bewegung `PLYO`, je eine Stufe. | LH: /LF388/, /LE620/ |

### 5.8 Progressions-Bibliothek

| ID | Festlegung | LH |
|---|---|---|
| /PF5560/ | **Stufenmodell:** Jede Übung hat geordnete Stufen (`order_index` 0 = leichteste). „Stufe hoch/runter" setzt `current_stage_id` auf die Nachbarstufe, schreibt `progression_change` mit Datum und Grund und löst /PF5250/ aus. **Vorschläge nach jedem Max-Test:** `max ≥ /LE720/` und nicht letzte Stufe → „Stufe hoch?"; `max < /LE730/` und nicht erste Stufe → „Stufe runter?"; Sonderregel Drücken: aktuelle Stufe „Boden" und `max < 5` → Vorschlag „Tisch" oder „Wand" mit Text „Je aufrechter, desto leichter. Verringere die Höhe mit den Wochen." Vorschläge sind Karten mit „Übernehmen"/„Nein danke", nie automatisch. „aus" bei /LE720/ bzw. /LE730/ unterdrückt den Vorschlag. | LH: /LF408/, /LF410/, /LF412/, /LE710/, /LE720/, /LE730/ |
| /PF5570/ | **Standardbestand (Seed, Reihenfolge leicht → schwer):** **Drücken `push`** „Liegestütze": Wand → Tisch → Boden → Füße erhöht → 2-Sek.-Pause unten → enge Liegestütze → versetzte Hände → Tempo 3-2 (3 Sek. runter, 2 Sek. Pause). **Ziehen `pull`** „Rudern/Klimmzüge": Rudern unter dem Tisch (Hinweis: Tisch vorher auf Stabilität prüfen; Körper gerade wie im Unterarmstütz; Brust Richtung Tischkante) → Klimmzüge (Brust Richtung Stange); Zwischenstufen ergänzbar. **Beine `squat`** „Kniebeugen": Kniebeugen → Bulgarian Split Squats. **`bss`** „Bulgarian Split Squats" (eigene Übung für Dichteblock und Abschluss, einseitig; Hinweis: hinterer Fuß auf Stuhl/Sofa, hinteres Knie fast am Boden, bei Gleichgewichtsproblemen Hand an der Wand). Plyometrie siehe /PF5540/. Technikhinweise je Stufe (z. B. Liegestütze: Körper in gerader Linie, Brust fast bis zum Boden, oben Arme durchstrecken) als Ressourcen. Startstufe aus Ersteinrichtung (Vorbelegung: `push` Boden, `pull` gemäß Frage „Klimmzugstange vorhanden?", `squat` Kniebeugen). | LH: /LF400/, /LF402/, /LF404/, /LF406/, /LF504/ |
| /PF5580/ | **Eigene Übungen/Stufen (Wunsch):** Anlegen, Umbenennen, Sortieren (Ziehen & Ablegen) von Übungen und Stufen; eingebaute Einträge sind umbenennbar und deaktivierbar, aber nicht löschbar; eigene Einträge löschbar, solange keine Protokolle darauf verweisen, sonst nur deaktivierbar (/PF4040/). | LH: /LF414/, /LE750/ |

### 5.9 Deload und Volumenfaktoren

| ID | Festlegung | LH |
|---|---|---|
| /PF5610/ | **Deload-Berechnung (`DeloadCalculator`)**, deterministisch ab Programmstart, siehe Pseudocode. Mit `N` = /LE810/ (3–8 oder aus). Beispiel N = 4: Wochen 1–3 normal, 4 Deload, 5–7 normal, 8 Deload. | LH: /LF420/, /LZ060/, /LE810/ |

```kotlin
fun deloadWeeks(until: LocalDate): Map<LocalDate, Boolean> {
  var c = 0                                       // gezählte Wochen seit letztem Deload
  return weeksFrom(weekStart(programStart), until).associateWith { w ->
    val o = overrides[w]
    when {
      o == FORCE_ON                 -> { c = 0; true }
      o == FORCE_OFF                -> { c++; false }
      !isCountedWeek(w)             -> false      // Pause-Regel /PF5010/
      n != null && c >= n - 1       -> { c = 0; true }
      else                          -> { c++; false }
    }
  }
}
```

| ID | Festlegung | LH |
|---|---|---|
| /PF5620/ | **Deload vorziehen/verschieben:** „Deload vorziehen" setzt `week_override FORCE_ON` für die laufende oder nächste Woche; „Deload verschieben" setzt `FORCE_OFF` für die berechnete Deload-Woche – durch die Regel `c ≥ n − 1` wird automatisch die Folgewoche Deload. Beide Aktionen sind rückgängig zu machen (Override löschen). | LH: /LF426/ |
| /PF5630/ | **Volumenfaktor `f` je Tag und Größe:** `f_deload` = /LE820/ / 100 in Deload-Wochen für die in /LE825/ aktivierten Größen (Satzanzahl verteilt, Anzahl Leitern, Dichteblock-Dauer, Schock-Sätze), sonst 1. `f_reduced` = Faktor eines aktiven reduzierten Modus (`pause.kind = REDUCED`) für **alle** Größen inkl. BSS-Sätze, sonst 1. `f = min(f_deload, f_reduced)` (keine Multiplikation – **Annahme (fachlich)**). Zusätzlich ein Tages-Override je Block aus dem Belastungsabgleich (/PF5740/). Satzgrößen werden durch `f` **nicht** verändert. | LH: /LF422/, /LF420/, /LF556/, /LE820/, /LE825/ |
| /PF5640/ | Deload-Woche wird in **Heute** und **Woche** mit Kennzeichen „Deload" und Hinweis „Technik sauber halten, halbes Volumen" angezeigt; `training_day.is_deload` wird gesetzt. | LH: /LF420/, /LB010/, /LB020/ |

### 5.10 Selbsteinschätzung und Warnungen

| ID | Festlegung | LH |
|---|---|---|
| /PF5660/ | **Reserve-Abfrage (RIR 0–5):** nach Abschluss von Leitern, Dichteblock, Schock, BSS (je Sitzung, gespeichert in der Sitzung und als `self_assessment AFTER_SESSION`) und optional im Technik-Check der verteilten Sätze; abschaltbar /LE855/. **Gelenk-/Ermüdungsabfrage** (Ellbogen, Brust, Schultern, je 1–5, 1 = frisch, 5 = dauermüde) zu den Zeitpunkten nach /LE865/; Ruhetag-Screen und Wochenauswertung enthalten sie standardmäßig. Liegt ein Wert ≥ /LE860/, erscheint eine Vorschlagskarte mit drei Ein-Tipp-Aktionen: „Volumen senken" (reduzierter Modus /LE997/ für 7 Tage), „Stufe zurück" (öffnet Übungsauswahl), „Deload vorziehen" (/PF5620/). Nichts geschieht automatisch. | LH: /LF430/, /LF432/, /LF434/, /LE855/, /LE860/, /LE865/ |
| /PF5670/ | **Warnregeln (`WarningEngine`)** – ausgewertet für die laufende Woche, den letzten Tag der Vorwoche und den ersten Tag der Folgewoche, auf Basis effektiver Tagestypen (/PF5120/) inkl. geplanter Zukunftstage: **CONSECUTIVE_HEAVY** (/LE830/): `hard(d) ∧ hard(d+1)` für benachbarte Tage, auch So → Mo bzw. über jede Wochengrenze; `hard(d) = effectiveType(d) = HEAVY ∨ (/LE982/ ∧ ∃ Fremdeinheit an d mit Intensität HARD, Status ≠ NOT_HAPPENED)`. **SHOCK_LIMIT** (/LE835/): Wochenzahl Schock (/PF5520/) > /LE610/. **NO_REST_DAY** (/LE840/): kein Tag der Woche mit `rest(d)`; `rest(d) = (effectiveType = REST ∨ pausiert) ∧ ¬∃ Fremdeinheit an d mit Intensität ≥ /LE984/` („nie" → Fremdeinheiten verhindern Ruhetag nie). **HEAVY_ON_APPOINTMENT_DAY** (/LE845/): HEAVY oder SHOCK-Block an einem Tag mit stattfindendem festen Fremdtermin. **ZERO_RIR** (/LE850/): eine gespeicherte Reserve = 0. Intensität 1–10 wird abgebildet: 1–3 LIGHT, 4–6 MEDIUM, 7–10 HARD. | LH: /LF440/, /LF450/, /LF460/, /LF150/, /LF462/, /LF528/, /LE830/, /LE835/, /LE840/, /LE845/, /LE850/, /LE982/, /LE984/ |
| /PF5680/ | **Warnungs-Lebenszyklus:** Jede Warnung hat einen `dedupe_key` (z. B. `CONSECUTIVE_HEAVY:2026-11-15`). Neu erkannte Warnung → `OPEN`; „Verstanden" → `ACKNOWLEDGED` (weiter sichtbar, ohne Hervorhebung); „Nicht mehr zeigen" → `IGNORED`; Bedingung entfallen → `RESOLVED`. Warnungen **blockieren nie** (kein Speichern wird verhindert). Während einer Pause werden für Pausentage keine Warnungen erzeugt, außer /LE998/ ist ein. Jede Regel ist einzeln abschaltbar (Einstellung aus → keine neuen Warnungen, offene → `RESOLVED`). | LH: /LF464/, /LD130/, /LE998/, /LZ100/ |
| /PF5690/ | **Wellen-Hinweis (Wunsch):** Wurden in den letzten 14 Tagen an ≥ 3 mittleren/leichten Tagen mehr als 125 % des GtG-Ziels oder zusätzliche Blöcke (Leiter/Schock an Nicht-schwer-Tagen) erledigt → Hinweis „Nicht jeden Tag wie einen schweren Tag behandeln – die Wellen sind Absicht" (höchstens einmal je 14 Tage). | LH: /LF466/ |

### 5.11 Flexible Fremdeinheiten und Fremdtermine

| ID | Festlegung | LH |
|---|---|---|
| /PF5710/ | **Seed Aktivitätsarten** (Belastung Beine / Drücken / Ziehen-Schultern / Rumpf / Ausdauer; typische Dauer 45 Min; Standard-Intensität mittel; Puffer 60/0 Min; Absenkung): **Schwimmen** Beine LIGHT, Drücken LIGHT, Ziehen-Schultern MEDIUM, Rumpf LIGHT, Ausdauer MEDIUM, Absenkung 1; **Radfahren** Beine MEDIUM, Ausdauer MEDIUM, Rest NONE, Absenkung 1; **Laufen** Beine MEDIUM, Rumpf LIGHT, Ausdauer HIGH, Absenkung 1; **Wandern/Spazieren** Beine LIGHT, Ausdauer LIGHT, Absenkung 0; **Sonstiges** alle LIGHT, Absenkung 1. **Entscheidung:** zusätzlich **„Boxen (Zusatzeinheit)"** (Drücken HIGH, Ziehen-Schultern MEDIUM, Rumpf MEDIUM, Ausdauer HIGH, Absenkung 1) für einmalige Boxeinheiten außerhalb des festen Rhythmus. Die Lastenheft-Angaben „mittel–hoch" werden über die Intensitätsstufe abgebildet (/PF5720/): Radfahren hart → Beine hoch; Schwimmen hart → Ziehen/Schultern hoch. | LH: /LF510/, /LF512/, /LF546/, /LE972/, /LE974/, /LE975/, /LE985/ |
| /PF5720/ | **Wirksame Belastung** je Eintrag und Bereich: `eff = clamp(profil + Δ, NONE, HIGH)` mit Δ = −1 (leicht), 0 (mittel), +1 (hart); ein Bereich mit Profil NONE bleibt NONE. | LH: /LF512/, /LF518/, /LE977/ |
| /PF5730/ | **Erfassen/Einplanen:** Spontan: Art wählen, Datum/Uhrzeit = jetzt, Dauer = typische Dauer, Intensität = Standard (alle änderbar), Status `DONE` wenn Beginn + Dauer ≤ jetzt, sonst `RUNNING`/`PLANNED`; nachträglich für vergangene Tage möglich. Im Voraus: Datum + Uhrzeit in der Zukunft → `PLANNED`; verschieben (Datum/Uhrzeit ändern), „erledigt", „nicht stattgefunden", löschen. Strecke nur bei /LE994/ ein. Mehrere Einträge je Tag erlaubt. „Letzte duplizieren" kopiert Art, Dauer, Intensität, Strecke mit Zeitpunkt jetzt. **Stoppuhr:** Start legt Eintrag `RUNNING` mit `start_at = jetzt` an und startet den Timer-Dienst (`STOPWATCH`); Stopp setzt Dauer, Status `DONE`, öffnet das Formular zur Bestätigung. | LH: /LF514/, /LF516/, /LF518/, /LF520/, /LF544/, /LZ090/, /LE992/, /LE994/ |
| /PF5740/ | **Belastungsabgleich (`LoadConflictDetector`):** Bedarf je Block: SHOCK Jumpsquats/Niedersprung → Beine HIGH, explosive Liegestütze → Drücken HIGH; LADDER → Drücken HIGH, Ziehen-Schultern HIGH; BSS → Beine HIGH; DENSITY → Bereich der Übung HIGH; GTG → kein Konflikt. Konflikt, wenn eine Fremdeinheit am selben Tag oder am Vortag (Status ≠ NOT_HAPPENED) in einem Bereich `eff = HIGH` hat, den ein Block des Tages mit HIGH beansprucht. Anzeige als Hinweiskarte am Block (abschaltbar /LE980/) mit Aktionen „Übung ersetzen" (Auswahl einer Übung ohne Konflikt; gespeichert in `day_item_status.override_exercise_id`), „Volumen senken" (Block-Faktor 50 % für diesen Tag, `day_item_status.volume_pct`), „Einheit verschieben" (öffnet Tauschdialog /PF5050/). Entscheidung trifft der Nutzer. | LH: /LF524/, /LE980/ |
| /PF5750/ | **Nachfrage nach geplanter Einheit:** Für `PLANNED`-Einträge mit Uhrzeit wird zu `Beginn + Dauer + /LE978/` eine Benachrichtigung „Hat Schwimmen stattgefunden?" gestellt (einmalig; `followup_state`): „Ja" → `DONE` (Formular für Dauer/Intensität per Tipp auf Benachrichtigung), „Nicht stattgefunden" → `NOT_HAPPENED` (entfernt aus Belastung, nimmt Absenkung zurück). Kein Klick → Eintrag bleibt `PLANNED` und gilt in Auswertungen als stattgefunden; ab dem Folgetag wird er in **Heute** als „unbestätigt" gezeigt. | LH: /LF542/, /LE978/, /LF527/ |
| /PF5760/ | **Weitere Fremdeinheit-Regeln:** Erholungshinweis beim Speichern einer harten Einheit an einem Ruhetag oder in einer Deload-Woche (/LE988/). **Keine Gesamtbelastungsgrenze:** Es existiert bewusst keine Regel, die aus der Summe von Training und Fremdeinheiten warnt oder sperrt. Fremdtermin-Tage zeigen in **Heute** den Hinweis „Sätze tagsüber erledigen – Schultern und Arme für den Abend schonen" (/LE170/). Fremdtermin-Ausnahmen: „für dieses Datum aussetzen" bzw. „verschieben" (neues Datum/Uhrzeit) aus **Woche** oder **Heute**. Fremdeinheiten aus Deload-Wochen zählen in der Wochenübersicht der Fremdbelastung nur bei /LE990/ ein. Funktion insgesamt abschaltbar (/LE970/: blendet Erfassung, Schnellaktion und Anzeigen aus; Daten bleiben). | LH: /LF532/, /LF530/, /LF140/, /LF160/, /LF120/, /LE988/, /LE990/, /LE170/, /LE970/, /LE110/, /LE120/, /LE130/, /LE160/ |

### 5.12 Automatische Tagestyp-Absenkung und -Anhebung

| ID | Festlegung | LH |
|---|---|---|
| /PF5770/ | **`AdjustmentReconciler`** läuft in der Pipeline (/PF3050/) für alle betroffenen Daten `d ≥ heute` (vergangene Tage werden nie automatisch geändert). Er gleicht die Menge der automatischen `day_adjustment`-Zeilen mit den aktuellen Fakten ab: fehlende anlegen, solche ohne gültigen Auslöser auf `superseded = 1` setzen. Rückgängig gemachte Zeilen (`undone = 1`) werden für denselben Auslöser nicht neu angelegt. | LH: /LF526/, /LF527/, /LF162/ |
| /PF5780/ | **Absenkung (`AUTO_ACTIVITY`)** – Modus /LE981/ (automatisch → `APPLIED`, nur Vorschlag → `SUGGESTED` mit Banner „Tagestyp auf mittel senken?", nichts → keine Zeilen). Auslöser: jeder Fremdeinheit-Eintrag an `d` mit Status `PLANNED`/`RUNNING`/`DONE`; wurde er vor dem Tag `d` angelegt (im Voraus geplant), nur wenn /LE987/ ein. Je Auslöser eine Zeile mit `steps = template.lowering_steps` (/LE985/), `newType = max(planned − steps, floor)` mit `floor` = /LE986/; keine Zeile, wenn `steps = 0` oder `planned ≤ floor` (Absenkung hebt nie an; Ruhetage bleiben unberührt). Mehrere Einheiten am Tag: wirksam ist die stärkste Absenkung (Minimum der `newType`, keine Addition – **Annahme (fachlich)**). Auslöser gelöscht oder `NOT_HAPPENED` → `superseded`, Banner „Absenkung zurückgenommen". Feste Fremdtermine senken nie ab. Banner: „Tagestyp heute von schwer auf mittel gesenkt wegen Radfahren" + „Rückgängig" (ein Tipp: alle aktiven Absenkungszeilen des Tages `undone = 1`). | LH: /LF526/, /LF527/, /LB370/, /LE981/, /LE985/, /LE986/, /LE987/ |
| /PF5790/ | **Anhebung (`AUTO_APPOINTMENT_CANCEL`)** – Modus /LE175/. Auslöser: `appointment_exception` (`SUSPENDED` oder `MOVED`) eines aktiven festen Termins für das ursprüngliche Datum `d`. Keine Anhebung, wenn (a) an `d` eine flexible Fremdeinheit mit Status `PLANNED`/`RUNNING`/`DONE` existiert, (b) an `d` ein anderer fester Termin weiterhin stattfindet, (c) `planned = REST` (Ruhetage werden nicht angehoben – **Annahme (fachlich)**). `newType = min(planned + /LE176/, /LE177/)`; keine Zeile, wenn `newType ≤ planned`. Termin wiedereingesetzt (Ausnahme gelöscht) oder später Fremdeinheit eingetragen → `superseded`. Inhalte des neuen Typs nach /PF5040/. Banner „Boxen fällt aus – Mittwoch von leicht auf mittel angehoben" + „Rückgängig". Der verschobene Termin am Zieldatum senkt nicht ab, löst aber ggf. /LF150/-Warnung aus. | LH: /LF162/, /LF160/, /LE175/, /LE176/, /LE177/ |
| /PF5800/ | **Wechselwirkungen:** Entfallene Blöcke (z. B. SHOCK und LADDER bei schwer → mittel) erhalten `DROPPED` und werden weder verschoben noch nachgeholt; bereits erledigte Blöcke bleiben gespeichert und zählen in Auswertungen als „zusätzlich". Schock-Wochenzählung, Warnregeln und Erledigungsgrad verwenden den angepassten Typ. Eine manuelle Anpassung (/PF5060/) übersteuert automatische Zeilen, ohne sie zu löschen. | LH: /LF558/, /LF528/, /LF530/ |

### 5.13 Pausenmodus, Wiedereinstieg, reduzierter Modus

| ID | Festlegung | LH |
|---|---|---|
| /PF5810/ | **Pause starten** (/LB380/): „ab sofort" (`start_date = heute`), Zeitraum oder unbefristet; Grund-Kategorie + optional Freitext; `counters_mode` = /LE991/. Wirkung ab sofort: keine Satz-Erinnerungen, kein Morgen-Hinweis, keine Max-Test-Erinnerungen, keine Warnungen (außer /LE998/), Erledigungsgrad der Pausentage = „pausiert" (keine Wertung). Bereits heute Erledigtes bleibt gespeichert. Die Wochenauswertung erscheint nur, wenn mindestens ein Tag der Woche nicht pausiert war. | LH: /LF552/, /LB380/, /LE991/, /LE998/ |
| /PF5820/ | **Pause beenden:** setzt `end_date = gestern` (heute ist wieder Trainingstag); endet die Pause am Starttag, wird sie gelöscht. Befristete Pausen enden automatisch. Pausenlänge `L = end_date − start_date + 1`. **Wiedereinstieg-Vorschlag** (/LE993/), Staffelung /LE995/ (Standard): `L ≤ 3` → kein Vorschlag; `4 ≤ L ≤ 10` → reduzierter Modus 75 % für 7 Tage; `L > 10` → reduzierter Modus 50 % für 7 Tage + `max_test_request (REENTRY)` je GtG-/Dichteblock-Übung. Dialog: Übernehmen / Anpassen (Faktor, Dauer) / Ablehnen; Entscheidung in `pause.reentry_decision`. Dauer 7 Tage = **Annahme (fachlich)** /OP260/. | LH: /LF554/, /LE993/, /LE995/ |
| /PF5830/ | **Reduzierter Modus:** `pause.kind = REDUCED` mit Faktor (Vorbelegung /LE997/, Schritte 25–100 %), Zeitraum oder unbefristet; wirkt über /PF5630/ auf alle Volumengrößen, ohne den Wochenplan zu ändern. Gleichzeitig kann höchstens ein reduzierter Modus aktiv sein; eine Pause hat Vorrang. | LH: /LF556/, /LE997/ |
| /PF5840/ | **Verpasste Tage ohne Pause (/OP120/):** Nicht trainierte Tage werden nicht verschoben oder nachgeholt; sie erscheinen im Verlauf mit ihrem Erledigungsgrad. Deload-Rhythmus und Grundlagenwochen laufen weiter (**Annahme (fachlich)**). | LH: /LF558/, /LF552/ |

### 5.14 Auswertungen

| ID | Festlegung | LH |
|---|---|---|
| /PF5860/ | **Erledigungsgrad eines Tages (`CompletionCalculator`):** Elemente = Blöcke des effektiven Programms ohne `DROPPED` und ohne `TECH_CHECK`/Ruhetag-Inhalte. GtG je Übung `min(1, done / m)`; Sitzungsblöcke 1 bei `COMPLETED`, 0,5 bei `ABORTED` mit ≥ 1 Satz, sonst 0; `SKIPPED_TODAY` zählt 0, wird aber als „ausgelassen" beschriftet. Erledigungsgrad = Mittelwert, angezeigt als Prozent und Ring. Ruhetag und Pausentag → kein Wert. Cache in `training_day.completion`, aktualisiert durch die Pipeline. | LH: /LF470/, /LD060/, /LF100/ |
| /PF5870/ | **Wochenauswertung** zum Zeitpunkt /LE870/ (Benachrichtigung + Screen) über alle 7 Tage: je Tag geplanter/effektiver Typ, Erledigungsgrad, Anpassungen; Summen GtG-Sätze je Übung; Leiter-Wdh. je Bewegung und Dichteblock-Sätze je Übung jeweils mit Vorwoche; Schock-Einheiten; BSS-Sätze; Max-Tests; Fremdeinheiten (Anzahl, Dauer, Belastungsbereiche, Vorwoche); Warnungen; Gelenk-Skala-Eingabe; Notizfeld (`week_review`). **Zwischenauswertung am Ruhetag:** gleiche Inhalte für `weekStart … gestern`. Auswertung Fr–So wird durch die Gesamtauswertung abgedeckt (**Annahme (fachlich)** /OP080/). | LH: /LF474/, /LF070/, /LF536/, /LE870/, /LB090/ |
| /PF5880/ | **Verlaufsreihen je Übung:** Max (Stufenlinie, Stufenwechsel als Markierung), Satzgröße, Progressionsstufe, verteilte Sätze je Tag, Leiter-Wdh. je Sitzung, Dichteblock-Sätze je Block, Schock-Sätze je Sitzung. Zeitraum wählbar (4 Wochen, 3 Monate, 1 Jahr, alles). **Statistik je Aktivitätsart:** Einheiten, Gesamtdauer, optional Strecke je Woche/Monat. | LH: /LF472/, /LF476/, /LZ070/, /LF538/ |
| /PF5890/ | **Tagesnotiz:** Freitextfeld „Wie fühlte es sich an?" je Tag (max. 2000 Zeichen), in **Heute**, Tagesdetail im Verlauf und Wochenauswertung; sofort gespeichert (Debounce 500 ms). | LH: /LF478/ |

### 5.15 Randfälle

| ID | Festlegung | LH |
|---|---|---|
| /PF5910/ | **Tageswechsel:** Ein Alarm `DAY_ROLLOVER` um 00:00:30 lokaler Zeit (bzw. erstem gültigen Zeitpunkt danach) legt die `training_day`-Zeile des neuen Tages an, erzeugt Max-Test-Anforderungen nach Deload (/PF5240/), beendet abgelaufene befristete Pausen, führt den Reconciler aus und plant alle Alarme neu. Fehlt der Alarm (Gerät aus), erledigt der nächste App-Start bzw. `BOOT_COMPLETED` dasselbe für alle übersprungenen Tage (idempotent). Eine über Mitternacht laufende Einheit gehört zum Datum ihres Starts. Ein Satz wird dem lokalen Datum seines Zeitpunkts zugeordnet. | LH: /LQ160/, /LZ340/ |
| /PF5920/ | **Sommer-/Winterzeit:** Zeitfenster, Ruhezeiten, Termine sind lokale Uhrzeiten und werden je Datum über `ZonedDateTime.of(date, time, zone)` aufgelöst: nicht existierende Uhrzeit (Frühjahr) → um die Lückenlänge nach vorn verschoben; doppelte Uhrzeit (Herbst) → frühere Abweichung. Dauern und Abstände werden auf `Instant`-Basis gerechnet (ein 15-Min-Abstand bleibt 15 echte Minuten). Tests für beide Umstellungstage (Kap. 8). | LH: /LQ160/ |
| /PF5930/ | **Zeitzonenwechsel (Reisen):** „Heute" ist das lokale Datum der aktuellen Gerätezone. Gespeicherte Ereignisse behalten ihre `zone_id` und werden in ihrer Zone angezeigt. Nach `TIMEZONE_CHANGED` werden Fenster/Ruhezeiten in der neuen Zone neu interpretiert und alle Alarme neu gestellt. Ein Datum kann dadurch kürzer/länger sein oder doppelt erlebt werden; Sätze werden dem lokalen Datum zum Zeitpunkt des Abhakens zugeordnet. Manuelle Uhrzeitänderung (`TIME_SET`): Neuplanung; laufende Timer unberührt (/PF2250/). | LH: /LQ160/ |
| /PF5940/ | **Neustart:** Alle Alarme werden nach `BOOT_COMPLETED` neu gestellt (/PF2270/); während der Ausschaltzeit verpasste Erinnerungen werden nicht nachgeholt, nur die nächste fällige wird gestellt. Laufende Timer: /PF2250/. Laufende Einheiten bleiben `RUNNING` und werden in **Heute** zum Fortsetzen angeboten. | LH: /LZ340/, /LQ010/, /LQ020/ |
| /PF5950/ | **App getötet:** Nach Wischen aus „Letzte Apps" bleiben Alarme bestehen; Timer-Dienst endet ggf., Ende-Signal kommt über /PF2240/. Nach „Stopp erzwingen" (oder aggressivem Herstellerverhalten) löscht Android alle Alarme – beim nächsten Start werden sie neu gestellt und **Heute** zeigt „Erinnerungen waren unterbrochen" (erkannt über Lücke im `reminder_log`). Jeder Eingabeschritt ist bereits gespeichert (/PF3060/). | LH: /LQ080/, /LQ010/ |
| /PF5960/ | **Weitere Randfälle:** Benachrichtigungsaktion nach Mitternacht für eine Erinnerung vom Vortag → Satz zählt für das aktuelle Datum; Import während laufendem Timer → erst nach Timerende möglich; Änderung von Einstellungen (z. B. Satzziel) wirkt sofort auf den Rest des Tages; Löschen einer Aktivitätsart mit Einträgen → nur Deaktivieren; Wechsel der Wochenbeginn-Einstellung → /PF5010/; zwei Erinnerungen derselben Übung kollidieren nie (Next-Alarm-Prinzip). | LH: /LQ160/, /LQ080/ |

---

## 6. UI-Umsetzung

### 6.1 Gestaltungsgrundsätze

| ID | Festlegung | LH |
|---|---|---|
| /PF6010/ | **Theme:** Material 3, helles und dunkles Farbschema, Auswahl nach /LE885/ (System/hell/dunkel); kein Dynamic Color für Tagestypfarben (feste Semantikfarben), Dynamic Color optional für neutrale Flächen. Edge-to-Edge mit korrekten Insets. Kontrast Text/Hintergrund ≥ 4,5 : 1 (große Ziffern ≥ 3 : 1) in beiden Schemata, geprüft per Test (/PF8150/). | LH: /LQ070/, /LE885/ |
| /PF6020/ | **Tagestypfarben** als Design-Tokens `dayHeavy`, `dayMedium`, `dayLight`, `dayRest` mit drei Paletten (/LE900/): *Standard (wie PDF)* rot `#D32F2F`, orange `#F57C00`, grün `#388E3C`, grau-blau `#607D8B`; *farbenblind-freundlich* (Okabe-Ito) `#D55E00`, `#E69F00`, `#009E73`, `#56B4E9`; *kontrastreich* (dunklere Töne für helles Schema). Dunkles Schema verwendet aufgehellte Varianten derselben Farben. **Beim Bau prüfen:** exakte Farbwerte aus `make_plan.py` übernehmen, falls sie abweichen. Tagestyp wird **immer zusätzlich als Text** („SCHWER") und Symbol angezeigt. | LH: /LE900/, /LQ120/, /LB010/ |
| /PF6030/ | **Große Bedienelemente:** Hauptaktionen mindestens 96 dp hoch (Standard-Material-Element 48 dp → doppelt), Tipp-Zähler mindestens 1/3 der Bildschirmhöhe; bei /LE890/ = aus 64 dp. Timer-Ziffern ≥ 96 sp (skalieren mit Systemschrift, aber begrenzt auf Bildschirmbreite, `autoSize`), Zähler ≥ 120 sp. Alle Texte in `sp`, Layouts ohne feste Höhen für Text, damit die System-Schriftgröße bis 200 % funktioniert. | LH: /LQ060/, /LQ070/, /LE890/, /LZ320/ |
| /PF6040/ | **Einhändigkeit:** Häufige Aktionen (Abhaken, Zähler, Timer-Start/Stopp/Pause, Sprosse erledigt, Sprosse reduzieren, Satz beenden) liegen in einer **Aktionszone im unteren Drittel**; Zählflächen nehmen das untere Drittel bis zur Hälfte ein. Sekundäraktionen auf der Seite der Händigkeit /LE895/ (rechts: rechtsbündig, links: gespiegelt). Bestätigungsdialoge haben die bestätigende Taste unten. | LH: /LQ050/, /LE895/, /LZ310/ |
| /PF6050/ | **Barrierefreiheit:** Jedes Bedienelement hat `contentDescription`/semantische Beschriftung (z. B. „Satz Liegestütze abhaken, 3 von 8 erledigt"); Zähler und Timer melden Änderungen über `liveRegion = Polite` (Timer nur jede volle Minute und in den letzten 10 s); Tagestyp als Text; Fokusreihenfolge folgt der Leserichtung; Mindest-Tippfläche 48 dp. | LH: /LQ120/, /LQ070/ |
| /PF6060/ | **Reaktionszeit:** Abhaken und Zähler aktualisieren die Anzeige synchron im UI-Thread aus dem optimistischen Zustand (/PF3040/); Haptik-Feedback (`HapticFeedbackType.LongPress` bzw. kurzer Klick) bei jedem Zähler-Tipp. Kaltstart bis **Heute**: Baseline-Profile, keine blockierenden Initialisierungen im `Application.onCreate` (Seed nur beim ersten Start, Alarmplanung asynchron), Startbildschirm über `SplashScreen`-API bis erster `UiState` vorliegt. | LH: /LQ030/ |
| /PF6070/ | **Bildschirm an:** Während Timer- und Zähl-Screens (Dichteblock, Leiter, Schock, Max-Test, Stoppuhr) `FLAG_KEEP_SCREEN_ON` gemäß /LE960/ (Stoppuhr: /LE992/); beim Verlassen entfernt. | LH: /LB240/, /LE960/, /LE992/ |
| /PF6080/ | **Eingaben gehen nicht verloren:** System-Zurück und Navigation verlassen Screens ohne Datenverlust (alles ist bereits gespeichert bzw. Formularzustand in `SavedStateHandle`). Abbrechen einer laufenden Einheit nur über „Einheit abbrechen" mit Bestätigungsdialog; Zurück aus einer laufenden Einheit führt zu **Heute**, die Einheit läuft weiter (Leiste „Einheit läuft"). | LH: /LB230/ |

### 6.2 Navigationsgraph

| ID | Festlegung | LH |
|---|---|---|
| /PF6110/ | **Hauptnavigation:** `NavigationBar` unten mit genau fünf Zielen: Heute, Woche, Verlauf, Übungen, Einstellungen. Jedes Ziel hat einen eigenen Back-Stack. Weitere Screens sind Unterziele (siehe Diagramm). Typsichere Routen (`@Serializable`-Routenobjekte). | LH: /LB200/ |
| /PF6120/ | **Direkteinstieg aus Heute:** Tipp auf einen Block öffnet den geführten Ablauf. Am schweren Tag ist der Ablauf verkettet: Schock → (Abschluss) „Weiter zu Leitern" → Leitern → „Weiter zu Split Squats" → BSS → Tageszusammenfassung. Jeder Schritt einzeln überspringbar. | LH: /LB210/, /LF040/ |
| /PF6130/ | **Laufende Timer bleiben sichtbar:** Über der `NavigationBar` liegt bei laufendem Timer eine Leiste (Typ, Restzeit, Pause/Weiter, Tipp → zurück zum Ablauf); außerhalb der App die dauerhafte Benachrichtigung (/PF6430/). | LH: /LB220/ |

```mermaid
flowchart LR
  subgraph BOTTOM[Hauptnavigation]
    TODAY[Heute]
    WEEK[Woche]
    HIST[Verlauf]
    EXER[Übungen]
    SET[Einstellungen]
  end
  TODAY --> GTG[Verteilte Sätze]
  TODAY --> SHOCK[Schockmethode] --> LADDER[Leitern] --> BSS[Bulgarian Split Squats] --> SUM[Tageszusammenfassung]
  TODAY --> DENS[Dichteblock]
  TODAY --> MAX[Max-Test]
  TODAY --> REST[Ruhetag / Auswertung]
  TODAY --> ACT[Fremdeinheit erfassen/planen]
  TODAY --> PAUSE[Pause und Anpassung]
  WEEK --> WEDIT[Wochenplan bearbeiten]
  WEEK --> ACT
  WEEK --> APPT[Fremdtermin-Ausnahme]
  WEEK --> REVIEW[Wochenauswertung]
  HIST --> DAYD[Tagesdetail]
  HIST --> CHART[Diagramme je Übung]
  HIST --> ACTSTAT[Statistik Fremdeinheiten]
  EXER --> EXD[Übungsdetail / Stufen] --> MAX
  SET --> SGROUP[Einstellungsgruppe]
  SET --> ACTTYPES[Aktivitätsarten verwalten]
  SET --> DATA[Daten: Export/Import/Backup/PDF/Löschen]
  SET --> REL[Zuverlässigkeit]
  SET --> HELP[Hilfe / Glossar]
  SET --> PAUSE
  START((Erster Start)) --> ONB[Ersteinrichtung] --> TODAY
```

### 6.3 Screens

Jeder Screen hat ein ViewModel `XxxViewModel` mit `UiState` als versiegelter Klasse `Loading | Content(...) | Error(message)`; gemeinsame Zustände sind nicht erneut aufgeführt.

| ID | Screen und Spezifikation | LH |
|---|---|---|
| /PF6210/ | **Heute** (`feature/today`): Kopf: Datum, Wochentag, Tagestyp als farbiges Band mit Text, Kennzeichen „Deload", „angepasst" (mit ursprünglichem Typ) oder „Pause". Darunter in Reihenfolge: Banner (Anpassung mit „Rückgängig", Pause mit „Pause beenden", Zuverlässigkeit, offene Max-Tests), Fremdtermin-Hinweis (/LE170/), Fremdeinheiten des Tages (Art, Uhrzeit, Dauer, Intensität, Belastungshinweis), Blockliste (GtG mit Satz-Kästchen je Übung „3/8" und Ein-Tipp-Abhaken, dann Blöcke mit Status), „nächste Erinnerung um 11:45", Warnkarten, Notizfeld. Untere Aktionszone: Schnellaktion „Heute: Fremdeinheit" (Kacheln der aktiven Aktivitätsarten, horizontal scrollbar) und Taste „Training pausieren". Zustände: *Trainingstag*, *Ruhetag* (Blöcke ersetzt durch Ruhetag-Karte → /PF6290/), *Pause* (nur Pausenbanner, Notiz, Fremdeinheiten), *laufende Einheit* (Leiste „fortsetzen"). | LH: /LB010/, /LF100/, /LF534/, /LF140/, /LF524/, /LZ010/ |
| /PF6220/ | **Woche** (`feature/week`): Wochennummer, Zeitraum, Deload-Markierung; sieben Zeilen je Tag: Tagestyp (Farbe + Text, ggf. geplant → effektiv), feste Termine (mit „aussetzen/verschieben"), flexible Fremdeinheiten (Symbol, Uhrzeit, Dauer, Intensität), Erledigungsgrad-Ring, Warnsymbol. Wochenwechsel per Wischen. Warnliste der Woche. Wochenübersicht Fremdbelastung (Anzahl, Dauer, Bereiche, Vorwoche). Aktionen: „Bearbeiten" (Belegung, Schock-/Dichteblock-Übung je Tag, „gilt ab"), „Tag tauschen", „Deload vorziehen/verschieben", Schnellaktion „Heute: Fremdeinheit", „Fremdeinheit planen". | LH: /LB020/, /LF030/, /LF110/, /LF426/, /LF534/, /LF536/, /LB370/ |
| /PF6230/ | **Verteilte Sätze** (`feature/gtg`): je aktiver Übung eine große Abhak-Fläche (≥ 1/3 Höhe bei 2 Übungen geteilt) mit Übung, Stufe, Satzgröße (Kennzeichen „manuell"), „5 / 8 Sätze", Zeit des letzten Satzes und Countdown „Mindestabstand erreicht in 07:12" (danach „bereit"). Satzliste des Tages mit Rückgängig. Fußzeile Faustregel. Aktionen: „Heute auslassen" je Übung, Technik-Check manuell. | LH: /LB030/, /LF250/, /LF260/, /LF310/ |
| /PF6240/ | **Schockmethode** (`feature/shock`): Übung + Technikhinweis (ausklappbar), „Satz 2 von 5", Wiederholungszähler (Tippfläche), große Taste „Explosivität lässt nach – Satz beenden", Pausentimer 60–120 s mit Restzeit groß, Satzliste. Hinweis „kein Konditionstraining". Zustände: *bereit*, *Satz läuft*, *Pause*, *fertig* (RIR-Abfrage). | LH: /LB040/, /LF384/, /LF386/, /LF392/ |
| /PF6250/ | **Leitern** (`feature/ladder`): Bewegung (Drücken/Ziehen) + Stufe, groß „Leiter 2 von 5 · Sprosse 3 von 5", Fortschrittsbalken über alle Sprossen der Einheit, Taste „Sprosse erledigt (3 Wdh.)" (untere Zone), wachsender Pausentimer mit Restzeit, Taste „Oberste Sprosse reduzieren" (untere Zone, mit Bestätigungsdialog nach /LE460/), Umschalter Reihenfolge Drücken/Ziehen vor Start, Vorwochenvergleich (Summe, oberste Sprosse) eingeklappt. | LH: /LB050/, /LF320/, /LF345/, /LF350/, /LF355/ |
| /PF6260/ | **Bulgarian Split Squats** (`feature/bss`): zwei Spalten Links/Rechts mit je 3 Kästchen (Anzahl aus Planung), Tipp = Satz mit Ziel-Wdh., langer Druck = Wdh. eingeben; Reserve-Abfrage am Ende; Technikhinweis. | LH: /LB060/, /LF040/ |
| /PF6270/ | **Dichteblock** (`feature/density`): Restzeit riesig oben, Start/Pause/Abbruch, riesige Tippfläche (≥ 1/2 Höhe) als Satzzähler mit Anzeige der gültigen Sätze, Satzgröße, Vorwochenwert und Differenz; Satzliste (Zeitstempel, Umschalter „zählt nicht") als ausklappbares Blatt; Rückgängig-Snackbar. Zustände: *bereit* (Übung/Satzgröße änderbar), *läuft*, *pausiert*, *Ende* (Zusammenfassung, RIR). | LH: /LB070/, /LF360/, /LF364/, /LF366/, /LF368/ |
| /PF6280/ | **Max-Test** (`feature/maxtest`): Übung + Stufe (änderbar), Hinweis „nur saubere Wiederholungen", Zähler (Tippfläche, −1) oder Zahleneingabe (Umschalter), Ergebnis mit berechneter Satzgröße und Formel („15 × 50 % = 7"), Progressionsvorschlag. Liste offener Max-Tests. | LH: /LB080/, /LF220/ |
| /PF6290/ | **Ruhetag / Auswertung** (`feature/restday`): Erholungshinweise (Protein über den Tag verteilt, genug Essen, Schlaf; „Das Training setzt das Signal – Essen und Erholung bauen auf"; abschaltbar /LE905/), Zwischenauswertung (/PF5870/), Gelenk-Skala Ellbogen/Brust/Schultern 1–5 als große Segment-Taster, Hinweise für die nächste Woche (anstehende Deload-Woche, offene Max-Tests, Warnungen der Planung). Gleicher Screen-Baustein dient der **Wochenauswertung**. | LH: /LB090/, /LF070/, /LF500/, /LF474/ |
| /PF6300/ | **Verlauf & Statistik** (`feature/history`): Umschalter Kalender (Monatsraster, Zellfarbe = Tagestyp, Ring = Erledigungsgrad, Punkte = Fremdeinheiten) / Liste (Paging). Tagesdetail mit allen Protokollen, Notiz, Anpassungen; Nachtragen/Korrigieren. Diagramme je Übung (/PF5880/, Vico, Achsenbeschriftung, Datenpunkte per Tipp), Statistik je Aktivitätsart, Fortschrittstest Dichteblock. | LH: /LB100/, /LF470/, /LF472/, /LF476/, /LF538/, /LF369/ |
| /PF6310/ | **Übungen & Progressionen** (`feature/exercises`): Liste nach Bewegung; Detail mit Stufenleiter (aktuelle Stufe hervorgehoben), Kurzbeschreibung und Technikhinweisen je Stufe, „Stufe hoch"/„Stufe runter", Max-Verlauf, Satzgröße (berechnet/manuell, zurücksetzen), GtG ein/aus, Max-Test starten, Stufenwechsel-Historie. Wunsch: Bearbeiten-Modus (neu, umbenennen, sortieren). | LH: /LB110/, /LF400/, /LF408/, /LF414/, /LF504/ |
| /PF6320/ | **Einstellungen** (`feature/settings`): Gruppen exakt wie Lastenheft Kap. 7 (7.1–7.14), je Gruppe eigener Screen mit „Gruppe auf Standard zurücksetzen" (Bestätigung) und je Eintrag „zurücksetzen" (Menü). Suchfeld oben durchsucht Name, Gruppe und Synonyme aller Einstellungen (Treffer springt in die Gruppe und hebt den Eintrag hervor). Zusätzliche Einträge: Zuverlässigkeit (/PF2420/), Daten (/PF6360/), Hilfe. | LH: /LB120/, /LZ080/ |
| /PF6330/ | **Hilfe/Glossar** (`feature/help`): Methodenerklärungen (Grease the Groove, Leiter, Dichteblock, Wellen, Schockmethode, Deload) und Grundregel „Qualität vor Quantität, nie bis zum Muskelversagen"; Glossar (Lastenheft Kap. 9 + Anhang A); Technikhinweise je Übung; Hinweis „keine medizinische Beratung". Kontextbezogene „?"-Symbole in Screens springen zum passenden Abschnitt. | LH: /LB130/, /LF502/, /LF504/ |
| /PF6340/ | **Ersteinrichtung** (`feature/onboarding`, überspringbar, später erneut aufrufbar): (1) Willkommen + Hinweis „kein Medizinprodukt"/Datenschutz (/OP180/, Bestätigung), (2) Programm-Startdatum, Wochenbeginn, (3) Wochenplan (Standard vorbelegt), (4) Boxtermine (Tage, Zeiten, Puffer), (5) Zeitfenster und Ruhezeiten, (6) Ausstattung: „Klimmzugstange vorhanden?" → Ziehen-Variante, (7) Startstufen + Max-Tests (jetzt oder später), (8) Berechtigungen (Benachrichtigungen, Akku-Ausnahme) mit Erklärung. | LH: /LB140/, /LF506/ |
| /PF6350/ | **Fremdeinheit erfassen/planen** (`feature/activity`): Art als große Kacheln (2 Spalten), Dauer (Schnellwahl 30/45/60/90 + Feld), Intensität (Segment leicht/mittel/hart bzw. Schieber 1–10 nach /LE977/), Datum/Uhrzeit („jetzt" vorbelegt; „Uhrzeit unbekannt" möglich), Strecke (nur /LE994/), Notiz; Tasten „Stoppuhr starten", „Letzte duplizieren", „Speichern". Erreichbar aus **Heute** mit einem Tipp (Taste „Fremdeinheit +") – damit ≤ 2 Tipps. Bearbeiten-Modus für bestehende Einträge (verschieben, erledigt, nicht stattgefunden, löschen). | LH: /LB150/, /LF514/, /LF516/, /LF518/, /LF520/ |
| /PF6360/ | **Daten** (unter Einstellungen): Export JSON/CSV (Vorauswahl /LE910/, Umfang /LE915/), Import (Dateiauswahl über SAF, Zusammenfassung, Bestätigung, Ergebnisbericht), Backup in Datei (= vollständiger JSON-Export an wählbaren Ort) und Wiederherstellen, PDF-Wochenexport (Wunsch; /LE925/, /LE996/), „Alle Daten löschen" mit doppelter Bestätigung: Dialog 1 „Wirklich alle Daten löschen?", Dialog 2 Eingabe des Wortes „LÖSCHEN"; danach DB leeren, Seed neu, Ersteinrichtung. | LH: /LF482/, /LF484/, /LF486/, /LF488/, /LF490/, /LE930/ |
| /PF6370/ | **Aktivitätsarten verwalten** (`feature/activitytypes`): Liste mit Symbol, Farbe, Kurzprofil, Puffer, Absenkungsstufen; Bearbeiten: Name, Symbol (feste Auswahl ~24 Symbole), Farbe (Palette), Belastungsprofil (5 Bereiche × Segment keine/leicht/mittel/hoch), typische Dauer, Standard-Intensität, Puffer vor/nach, Absenkung 0–2, aktiv. Löschen nur ohne Einträge, sonst deaktivieren. | LH: /LB160/, /LF510/, /LF512/, /LE974/, /LE976/ |
| /PF6380/ | **Pause & Anpassung** (`feature/pause`): aktive Pause/reduzierter Modus mit Beenden; neue Pause (ab sofort / Zeitraum / unbefristet, Grund); reduzierter Modus (Faktor, Zeitraum); Verlauf der Pausen; Liste aller Tagesanpassungen (Datum, alt → neu, Anlass, Status) mit „Rückgängig" für Daten ≥ heute; Wiedereinstieg-Vorschlag als Karte. | LH: /LB170/, /LF552/, /LF554/, /LF556/, /LD200/ |

### 6.4 Benachrichtigungen

| ID | Festlegung | LH |
|---|---|---|
| /PF6410/ | **Kanäle** (in `NotificationChannels`, beim App-Start idempotent angelegt): `sets` „Satz-Erinnerungen" (HIGH, Standardton), `timer_ongoing` „Laufender Timer" (LOW, stumm, dauerhaft), `timer_alert` „Timer-Signale" (HIGH, ohne Kanalton – Ton/Vibration spielt die App selbst nach /LE950/–/LE954/, /LE962/ mit `AudioAttributes.USAGE_ALARM`), `hints` „Hinweise" (DEFAULT: Morgen-Hinweis, Max-Test, Wochenauswertung, Backup, Zuverlässigkeit), `activities` „Fremdeinheiten" (DEFAULT: Nachfrage, laufende Stoppuhr). Jeder Kanal ist im System einzeln steuerbar; die App verlinkt aus Einstellungen → Benachrichtigungen dorthin. | LH: /LB360/, /LE950/, /LE952/, /LE954/ |
| /PF6420/ | **Satz-Erinnerung:** Titel „Liegestütze – 7 Wdh." Text „Satz 4 von 8 · Stufe Boden". Aktionen „Erledigt", „Später (30 Min)", „Heute auslassen" (BroadcastReceiver, kein App-Start). Tipp öffnet **Verteilte Sätze**. Mehrere Übungen zur gleichen Zeit → Gruppe mit Zusammenfassung. Benachrichtigung ersetzt die vorherige derselben Übung (feste ID je Übung), `setTimeoutAfter` bis zur nächsten geplanten Erinnerung. | LH: /LB300/, /LF280/, /LQ040/ |
| /PF6430/ | **Laufender Timer:** dauerhafte Benachrichtigung des Vordergrunddienstes mit Typ, Restzeit (`setUsesChronometer` + `setChronometerCountDown`), bei Dichteblock Satzanzahl, Aktionen „Pause"/„Weiter" und „Stopp" (Stopp mit Bestätigung in der App). | LH: /LB310/, /LB220/ |
| /PF6440/ | **Signale:** Ende einer Pause/eines Dichteblocks: Ton und/oder Vibration nach /LE962/, Lautstärke /LE954/, Vibrationsmuster /LE952/ (kurz-lang: 200 ms an, 100 aus, 600 an); Vorwarnung Dichteblock (/LE550/) einfacher kurzer Ton. Signale auch bei ausgeschaltetem Bildschirm (Dienst + Wake-Lock). | LH: /LB320/, /LE962/, /LE550/ |
| /PF6450/ | **Morgen-Hinweis** (/LE956/, Kanal `hints`): „Heute: SCHWER – Schock (Jumpsquats), Leitern, Split Squats · 8 Sätze je Übung über den Tag". Entfällt bei Pause; an Ruhetagen „Ruhetag – Erholung". | LH: /LB330/, /LE956/ |
| /PF6460/ | **Max-Test- und Wochenauswertungs-Erinnerung** (/PF5240/, /PF5870/), **Backup-Erinnerung** (/LE920/), **Fremdeinheit-Nachfrage** (/PF5750/) mit den Texten aus Anhang C. | LH: /LB340/, /LF542/, /LE920/ |
| /PF6470/ | **Schnellaktion „Heute: Fremdeinheit"** in **Heute** und **Woche**: ein Tipp auf eine Aktivitätskachel legt `activity_entry` (heute, Uhrzeit unbekannt, typische Dauer, Standard-Intensität, Quelle `QUICK_ACTION`) an, löst die Absenkung aus und zeigt das Banner mit „Rückgängig" (entfernt Eintrag und Absenkung) und „Details" (Dauer/Intensität/Uhrzeit nachtragen). Zusätzlich dynamische App-Verknüpfungen (`ShortcutManager`) für die zwei zuletzt genutzten Arten. | LH: /LB370/, /LF526/ |
| /PF6480/ | **Pause/Krank-Schaltfläche** in **Heute**: Taste „Training pausieren" → Blatt mit „bis ich es beende" (Standard), „3 Tage", „1 Woche", „Zeitraum…", Grund (Krankheit/Urlaub/Sonstiges + Freitext). Danach Pausenbanner mit „Pause beenden". | LH: /LB380/, /LF552/ |
| /PF6490/ | **Widget** gemäß /PF2510/ (Glance): Tagestyp-Band, je Übung „5/8" + Taste „+1", Tipp auf das Widget öffnet **Heute**; bei Pause „Pausiert". Zusätzlich (Wunsch) Kacheln „Heute: Radfahren/Schwimmen" im 4×3-Format. | LH: /LB350/, /LZ130/, /LB370/ |

---

## 7. Einstellungen

### 7.0 Umsetzungsregeln

| ID | Festlegung | LH |
|---|---|---|
| /PF7001/ | **`SettingsCatalog`** (in `:core:domain`) definiert jede Einstellung als `SettingKey<T>(key, group, default, validator, searchTerms)`. Skalare Werte liegen in `app_setting` (Wert JSON-kodiert), listen- oder objektwertige in eigenen Tabellen (Spalte „Speicher"). Lesen liefert immer einen gültigen Wert: fehlender oder ungültiger Eintrag → Default (+ Protokolleintrag). Schreiben validiert vorher; ungültige Eingaben werden in der UI verhindert (Schieber/Auswahl mit Wertebereich, Fehlermeldung bei Freitextfeldern). | LH: /LZ080/, /LD150/ |
| /PF7002/ | **Zurücksetzen:** je Einstellung („auf Standard") und je Gruppe G01–G14 (= Lastenheft 7.1–7.14), jeweils mit Bestätigung. Skalare: Zeile in `app_setting` löschen. Tabellenwerte: Seed-Zustand der betroffenen Zeilen wiederherstellen (Boxen-Termin, Zeitfenster, Ruhezeiten, Aktivitätsarten-Standardwerte – vom Nutzer angelegte Zusatzzeilen bleiben, werden aber deaktiviert, nachdem nachgefragt wurde). Wochenplan: neue Vorlage mit Standardbelegung, „gilt ab" wie /PF5020/. Jede Änderung löst `SettingsChanged` aus (/PF3050/). | LH: /LB120/, /LZ080/ |
| /PF7003/ | Alle Einstellungen sind im JSON-Export enthalten (/PF4510/) und durchsuchbar (/PF6320/). Typkürzel: `bool`, `int`, `enum`, `time` (Minuten 0–1439), `set<enum>`, `date`, `table`. | LH: /LD150/, /LZ080/ |

### 7.1 Einstellungen je Lastenheft-ID

| ID | /LE/ – Einstellung | Schlüssel / Speicher | Typ | Standard | Validierung | LH |
|---|---|---|---|---|---|---|
| /PF7010/ | Tagestyp Montag (G01) | `week_template_day[MON].day_type` | enum DayType | HEAVY | REST/LIGHT/MEDIUM/HEAVY | LH: /LE010/ |
| /PF7020/ | Tagestyp Dienstag | `week_template_day[TUE].day_type` | enum | MEDIUM | wie oben | LH: /LE020/ |
| /PF7030/ | Tagestyp Mittwoch | `week_template_day[WED].day_type` | enum | LIGHT | wie oben | LH: /LE030/ |
| /PF7040/ | Tagestyp Donnerstag | `week_template_day[THU].day_type` | enum | REST | wie oben | LH: /LE040/ |
| /PF7050/ | Tagestyp Freitag | `week_template_day[FRI].day_type` | enum | LIGHT | wie oben | LH: /LE050/ |
| /PF7060/ | Tagestyp Samstag | `week_template_day[SAT].day_type` | enum | HEAVY | wie oben | LH: /LE060/ |
| /PF7070/ | Tagestyp Sonntag | `week_template_day[SUN].day_type` | enum | MEDIUM | wie oben | LH: /LE070/ |
| /PF7080/ | Erster Tag der Woche | `plan.firstDayOfWeek` / app_setting | enum | MONDAY | MONDAY/SUNDAY/SATURDAY | LH: /LE080/ |
| /PF7090/ | Programm-Startdatum | `user_profile.program_start_date` | date | Datum Ersteinrichtung | ≤ heute + 365 | LH: /LE090/ |
| /PF7095/ | Änderungen gelten ab | `plan.changeAppliesFrom` / app_setting | enum | NEXT_WEEK | IMMEDIATELY/NEXT_WEEK | LH: /LE095/ |
| /PF7110/ | Fremdtermin „Boxen" aktiv (G02) | `fixed_appointment[appt-boxing].active` | bool | true | – | LH: /LE110/ |
| /PF7120/ | Boxen Wochentage | `fixed_appointment[appt-boxing].days_mask` | table | Mi, Fr | ≥ 1 Tag, wenn aktiv | LH: /LE120/ |
| /PF7130/ | Boxen Beginn/Ende | `fixed_appointment[appt-boxing].start_min/end_min` | time | 19:00 / 20:30 (Annahme /OP040/) | 15-Min-Raster, Ende > Beginn | LH: /LE130/ |
| /PF7140/ | Pufferzeit vor Fremdtermin | `fixed_appointment.buffer_before_min` (je Termin) | int Min | 120 | 0–300, Schritt 15 | LH: /LE140/ |
| /PF7150/ | Pufferzeit nach Fremdtermin | `fixed_appointment.buffer_after_min` | int Min | 0 | 0–180, Schritt 15 | LH: /LE150/ |
| /PF7160/ | Weitere feste Fremdtermine | Tabelle `fixed_appointment` | table | keine | Name 1–40 Zeichen, Felder wie oben | LH: /LE160/ |
| /PF7170/ | Hinweis „Schultern/Arme schonen" | `appointments.shoulderHint` | bool | true | – | LH: /LE170/ |
| /PF7175/ | Anhebung bei Absage | `appointments.cancelRaise.mode` | enum | AUTO | AUTO/SUGGEST/OFF | LH: /LE175/ |
| /PF7176/ | Anhebung in Stufen | `appointments.cancelRaise.steps` | int | 1 | 0–2 | LH: /LE176/ |
| /PF7177/ | Obergrenze Anhebung | `appointments.cancelRaise.maxType` | enum | MEDIUM | LIGHT/MEDIUM/HEAVY | LH: /LE177/ |
| /PF7210/ | Satzgröße in % des Max (G03) | `setSize.percent` | int % | 50 | 30–80, Schritt 5 | LH: /LE210/ |
| /PF7220/ | Rundung | `setSize.rounding` | enum | FLOOR | FLOOR/HALF_UP/CEIL | LH: /LE220/ |
| /PF7230/ | Mindest-Satzgröße | `setSize.min` | int | 1 | 1–10 | LH: /LE230/ |
| /PF7240/ | Max-Test nach Deload | `maxTest.afterDeload` | bool | true | – | LH: /LE240/ |
| /PF7250/ | Max-Test bei Progressionswechsel | `maxTest.onStageChange` | bool | true | – | LH: /LE250/ |
| /PF7260/ | Manuelle Satzgröße je Übung | `exercise.set_size_override` | int? | NULL (berechnet) | 1–100 oder NULL | LH: /LE260/ |
| /PF7270/ | Erinnerungsfrist offener Max-Test | `maxTest.reminderDays` | int Tage | 3 | 1–14 | LH: /LE270/ |
| /PF7310/ | Aktive Übungen GtG (G04) | `exercise.gtg_enabled` | bool je Übung | push, pull an; squat aus | nur `gtg_capable` | LH: /LE310/ |
| /PF7320/ | Sätze pro Übung und Tag | `gtg.targetSets` | int | 8 | 5–12 | LH: /LE320/ |
| /PF7325/ | Mindestanzahl „Tag erfüllt" | `gtg.minSetsFulfilled` | int | 5 | 1–8 und ≤ `gtg.targetSets` | LH: /LE325/ |
| /PF7330/ | Mindestabstand | `gtg.minGapMin` | int Min | 15 | 10–120 | LH: /LE330/ |
| /PF7335/ | Verteilte Sätze an Tagestyp | `gtg.dayTypes` | set<DayType> | {HEAVY, MEDIUM, LIGHT} | Teilmenge | LH: /LE335/ |
| /PF7340/ | Technik-Check abfragen | `gtg.techCheck.mode` + `gtg.techCheck.n` | enum + int | EVERY_NTH, n = 3 | OFF/EVERY/EVERY_NTH; n 1–8 | LH: /LE340/ |
| /PF7345/ | Senkungsvorschlag | `gtg.techCheck.reduceBy` | int | 1 | 1 oder 2 | LH: /LE345/ |
| /PF7350/ | Wdh.-Abfrage beim Abhaken | `gtg.askReps` | enum | NEVER | NEVER/ALWAYS | LH: /LE350/ |
| /PF7410/ | Oberste Sprosse Drücken (G05) | `ladder.push.topRung` | int | 5 | 1–5 | LH: /LE410/ |
| /PF7415/ | Ziehen-Variante | `ladder.pull.variant` | enum | PULLUP | PULLUP/ROW | LH: /LE415/ |
| /PF7420/ | Oberste Sprosse Ziehen | `ladder.pull.topRung` | int | 3 (PULLUP) / 5 (ROW) | PULLUP 1–3, ROW 1–5; bei Variantenwechsel: war Wert = alter Default oder außerhalb Bereich → neuer Default | LH: /LE420/ |
| /PF7425/ | Anzahl Leitern | `ladder.count` | int | 5 | 3–5 | LH: /LE425/ |
| /PF7430/ | Reihenfolge Drücken/Ziehen | `ladder.order` | enum | ALTERNATE | ALTERNATE/PUSH_THEN_PULL | LH: /LE430/ |
| /PF7440/ | Pause nach Sprosse 1…oberste−1 | `ladder.rest.baseSec` + `ladder.rest.incSec` | int s | 3 + 3 | Grundwert 0–60, Zuwachs 0–15 | LH: /LE440/ |
| /PF7450/ | Pause nach oberster Sprosse | `ladder.rest.topSec` | int s | 35 | 20–90 | LH: /LE450/ |
| /PF7455/ | Pausentimer automatisch | `ladder.rest.autoStart` | bool | true | – | LH: /LE455/ |
| /PF7460/ | Reduktion übernehmen | `ladder.reduction.applyToRest` | enum | ASK | ALWAYS/NEVER/ASK | LH: /LE460/ |
| /PF7510/ | Dauer Dichteblock (G06) | `density.durationMin` | int Min | 15 | 5–30 | LH: /LE510/ |
| /PF7520/ | Übung je mittlerem Tag | `week_template_day.density_mode/density_exercise_id/density_alt_exercise_id` | table | Di FIXED bss; So ALTERNATE push/pull | nur `density_capable` | LH: /LE520/ |
| /PF7525/ | Satzgröße Dichteblock | `density.setSize.<builtin_key>` | int? | bss 5; sonst NULL (= aus Max-Test) | 1–30 oder NULL | LH: /LE525/ |
| /PF7530/ | Wöchentlicher Wechsel Sonntag | `density.alternateWeekly` | bool | true | – | LH: /LE530/ |
| /PF7540/ | Tempo-Variante 3-2 | `density.tempo.enabled`, `.downSec`, `.pauseSec` | bool + int | false, 3, 2 | down 1–5, pause 0–5 | LH: /LE540/ |
| /PF7550/ | Signal vor Ende | `density.preEndSignal` | enum | M1 | OFF/S30/M1/M2 | LH: /LE550/ |
| /PF7560/ | Vorwochenvergleich anzeigen | `density.showPrevWeek` | bool | true | – | LH: /LE560/ |
| /PF7610/ | Max. Schock-Einheiten/Woche (G07) | `shock.maxPerWeek` | int | 2 | 0–2 | LH: /LE610/ |
| /PF7620/ | Schock-Übung je schwerem Tag | `week_template_day.shock_exercise_id` | table | Mo jump_squat; Sa explosive_pushup | PLYO-Übung oder NULL („keine"); depth_jump nur freigeschaltet | LH: /LE620/ |
| /PF7630/ | Sätze × Wiederholungen | `shock.sets`, `shock.reps` | int | 5 × 5 | je 3–5 | LH: /LE630/ |
| /PF7635/ | Pause zwischen Schock-Sätzen | `shock.restSec` | int s | 90 | 60–120, Schritt 15 | LH: /LE635/ |
| /PF7640/ | Wochen bis Niedersprung | `shock.depthJump.unlockWeeks` | int | 6 (Annahme /OP060/) | 2–16 | LH: /LE640/ |
| /PF7645/ | Niedersprung Stufenhöhe | `shock.depthJump.heightCm` | int cm | 30 | 20–50 | LH: /LE645/ |
| /PF7650/ | Erleichterung explosive Liegestütze | `shock.explosivePushup.easing` | enum | NONE | NONE/SOFA/BENCH | LH: /LE650/ |
| /PF7710/ | Aktuelle Stufe je Übung (G08) | `exercise.current_stage_id` | table | aus Ersteinrichtung | Stufe derselben Übung | LH: /LE710/ |
| /PF7720/ | Schwelle „Stufe hoch" | `progression.upThreshold` | int? | 15 | 8–30 oder NULL (aus) | LH: /LE720/ |
| /PF7730/ | Schwelle „Stufe runter" | `progression.downThreshold` | int? | 5 | 1–8 oder NULL (aus) | LH: /LE730/ |
| /PF7750/ | Eigene Übungen/Stufen | Tabellen `exercise`, `exercise_stage` (`is_builtin = 0`) | table | keine | Name 1–40 Zeichen, eindeutig je Bewegung | LH: /LE750/ |
| /PF7810/ | Deload alle N Wochen (G09) | `deload.everyWeeks` | int? | 4 | 3–8 oder NULL (aus) | LH: /LE810/ |
| /PF7820/ | Volumenfaktor Deload | `deload.factorPct` | int % | 50 | 30–80, Schritt 5 | LH: /LE820/ |
| /PF7825/ | Reduzierte Größen | `deload.reduce` | set<enum> | {GTG_SETS, LADDER_COUNT, DENSITY_DURATION, SHOCK_SETS} | Teilmenge | LH: /LE825/ |
| /PF7830/ | Warnung zwei schwere Tage (G10) | `warn.consecutiveHeavy` | bool | true | – | LH: /LE830/ |
| /PF7835/ | Warnung > 2 Schock/Woche | `warn.shockLimit` | bool | true | – | LH: /LE835/ |
| /PF7840/ | Warnung kein Ruhetag | `warn.noRestDay` | bool | true | – | LH: /LE840/ |
| /PF7845/ | Warnung schwer/Schock an Termin-Tag | `warn.heavyOnAppointment` | bool | true | – | LH: /LE845/ |
| /PF7850/ | Warnung Reserve 0 | `warn.zeroRir` | bool | true | – | LH: /LE850/ |
| /PF7855/ | Reserve-Abfrage | `rir.ask` | bool | true | – | LH: /LE855/ |
| /PF7860/ | Schwelle Gelenk-Skala | `joints.threshold` | int | 4 | 2–5 | LH: /LE860/ |
| /PF7865/ | Gelenk-Abfrage-Zeitpunkt | `joints.when` | set<enum> | {REST_DAY, WEEKLY_REVIEW} | Teilmenge von REST_DAY/DAILY/WEEKLY_REVIEW; leer = aus | LH: /LE865/ |
| /PF7870/ | Zeitpunkt Wochenauswertung | `review.dayOfWeek`, `review.time` | enum + time | SUNDAY, 20:00 | beliebig | LH: /LE870/ |
| /PF7880/ | Sprache (G11) | `ui.language` | enum | SYSTEM | SYSTEM/DE/EN (EN erst bei Übersetzung sichtbar) | LH: /LE880/ |
| /PF7885/ | Design | `ui.theme` | enum | SYSTEM | SYSTEM/LIGHT/DARK | LH: /LE885/ |
| /PF7890/ | Große Tasten | `ui.largeButtons` | bool | true | – | LH: /LE890/ |
| /PF7895/ | Händigkeit | `ui.handedness` | enum | RIGHT | LEFT/RIGHT | LH: /LE895/ |
| /PF7900/ | Farben der Tagestypen | `ui.dayColors` | enum | STANDARD | STANDARD/COLORBLIND/HIGH_CONTRAST | LH: /LE900/ |
| /PF7905/ | Hinweistexte Erholung | `ui.showRecoveryHints` | bool | true | – | LH: /LE905/ |
| /PF7910/ | Exportformat (G12) | `export.defaultFormat` | enum | JSON | JSON/CSV | LH: /LE910/ |
| /PF7915/ | Exportumfang | `export.scope` | enum | FULL | FULL/RANGE/LOGS_ONLY | LH: /LE915/ |
| /PF7920/ | Backup-Erinnerung | `backup.reminder` | enum | MONTHLY | OFF/WEEKLY/MONTHLY | LH: /LE920/ |
| /PF7925/ | PDF-Wochenexport Inhalt | `pdf.days`, `pdf.noteLines`, `pdf.mode` | set<DayOfWeek> + bool + enum | alle 7, true, EMPTY | ≥ 1 Tag; EMPTY/FILLED | LH: /LE925/ |
| /PF7930/ | Alle Daten löschen | – (Aktion, /PF6360/) | Aktion | – | doppelte Bestätigung | LH: /LE930/ |
| /PF7940/ | Satz-Erinnerungen aktiv (G13) | `reminders.enabled` | bool | true | – | LH: /LE940/ |
| /PF7942/ | Zeitfenster | Tabelle `reminder_window` + `reminders.windowMode` | table + enum | ALL: 07:00–08:00, 11:30–12:30, 15:00–16:30, 18:00–19:00; Modus SAME | 1–8 Fenster je Geltungsbereich, Beginn < Ende, keine Überlappung; Modus SAME/WEEKDAY_WEEKEND/PER_DAY | LH: /LE942/ |
| /PF7944/ | Nachtruhe | `quiet_period[kind = NIGHT]` | table | 22:00–07:00 täglich | Beginn ≠ Ende; über Mitternacht erlaubt | LH: /LE944/ |
| /PF7946/ | Weitere Ruhezeiten | `quiet_period[kind = CUSTOM]` | table | keine | je Eintrag Wochentage + Zeitspanne | LH: /LE946/ |
| /PF7948/ | Verteilungsstrategie | `reminders.strategy` | enum | EVEN | EVEN/FIXED_TIMES/MORNING_ONLY | LH: /LE948/ |
| /PF7950/ | Ton | `signal.sound`, `signal.soundUri` | bool + string? | true, Standard-Signalton | gültige Ton-URI (RingtoneManager) | LH: /LE950/ |
| /PF7952/ | Vibration | `signal.vibration` | enum | ON | OFF/ON/SHORT_LONG | LH: /LE952/ |
| /PF7954/ | Lautstärke Timer-Signal | `signal.volume` | int? | NULL (= System) | 1–10 oder NULL | LH: /LE954/ |
| /PF7956/ | Morgen-Hinweis | `morningHint.enabled`, `morningHint.time` | bool + time | true, 07:00 | – | LH: /LE956/ |
| /PF7958/ | Erinnerungen in Deload-Woche | `reminders.deloadMode` | enum | REDUCED | NORMAL/REDUCED/OFF | LH: /LE958/ |
| /PF7960/ | Bildschirm während Timer an | `ui.keepScreenOn` | bool | true | – | LH: /LE960/ |
| /PF7962/ | Pausentimer-Ende-Signal | `signal.restEnd` | enum | BOTH | SOUND/VIBRATION/BOTH/NONE | LH: /LE962/ |
| /PF7964/ | Schlummerdauer | `reminders.snoozeMin` | int Min | 30 | 15–120 | LH: /LE964/ |
| /PF7970/ | Flexible Fremdeinheiten aktiv (G14) | `activities.enabled` | bool | true | – | LH: /LE970/ |
| /PF7972/ | Aktivitätsarten | Tabelle `activity_template` | table | Seed /PF5710/ | Name 1–30 Zeichen, eindeutig | LH: /LE972/ |
| /PF7974/ | Belastungsprofil je Art | `activity_template.load_*` | table | Seed /PF5710/ | NONE/LIGHT/MEDIUM/HIGH | LH: /LE974/ |
| /PF7975/ | Standarddauer je Art | `activity_template.typical_duration_min` | int Min | 45 | 5–480 | LH: /LE975/ |
| /PF7976/ | Puffer vor/nach Fremdeinheit | `activity_template.buffer_before_min/buffer_after_min` | int Min | 60 / 0 | 0–300 / 0–180 | LH: /LE976/ |
| /PF7977/ | Intensitätsskala | `activities.intensityScale` | enum | LMH | LMH/EFFORT_1_10 | LH: /LE977/ |
| /PF7978/ | Nachfrage „fand statt?" | `activities.followup.enabled`, `.delayMin` | bool + int | true, 30 | 0–180 | LH: /LE978/ |
| /PF7980/ | Hinweis Belastungskonflikt | `activities.loadConflictHint` | bool | true | – | LH: /LE980/ |
| /PF7981/ | Verhalten „Heute: Fremdeinheit" | `activities.todayLowering` | enum | AUTO | AUTO/SUGGEST/OFF | LH: /LE981/ |
| /PF7982/ | Harte Einheit zählt als schwerer Tag | `warn.hardActivityCountsAsHeavy` | bool | true | – | LH: /LE982/ |
| /PF7984/ | Fremdeinheit verhindert Ruhetag ab | `activities.preventsRestDayFrom` | enum | HARD | NEVER/MEDIUM/HARD | LH: /LE984/ |
| /PF7985/ | Absenkung je Aktivitätsart | `activity_template.lowering_steps` | int | Schwimmen 1, Radfahren 1, Laufen 1, Sonstiges 1, Wandern 0, Boxen (Zusatz) 1 | 0–2 | LH: /LE985/ |
| /PF7986/ | Untergrenze Absenkung | `activities.loweringFloor` | enum | LIGHT | LIGHT/REST | LH: /LE986/ |
| /PF7987/ | Absenkung für geplante Einheiten | `activities.lowerForPlanned` | bool | true | – | LH: /LE987/ |
| /PF7988/ | Erholungshinweis harte Einheit | `activities.recoveryHint` | bool | true | – | LH: /LE988/ |
| /PF7990/ | Fremdeinheiten in Deload zählen | `activities.countInDeload` | bool | true | – | LH: /LE990/ |
| /PF7991/ | Pause: Zähler | `pause.countersMode` | enum | PAUSE | PAUSE/CONTINUE | LH: /LE991/ |
| /PF7992/ | Stoppuhr: Bildschirm an | `activities.stopwatch.keepScreenOn` | bool | false | – | LH: /LE992/ |
| /PF7993/ | Wiedereinstieg-Vorschlag | `pause.reentrySuggestion` | bool | true | – | LH: /LE993/ |
| /PF7994/ | Strecke erfassen | `activities.distance` | enum | OFF | OFF/KM/M | LH: /LE994/ |
| /PF7995/ | Staffelung Wiedereinstieg | `pause.reentry.tiers` (JSON-Liste), `pause.reentry.durationDays` | list + int | `[{maxDays:3,pct:100,maxTest:false},{maxDays:10,pct:75,maxTest:false},{maxDays:null,pct:50,maxTest:true}]`, 7 | Schwellen aufsteigend, pct 25–100, letzte Stufe `maxDays = null`; Dauer 1–28 | LH: /LE995/ |
| /PF7996/ | Fremdeinheiten im PDF | `pdf.includeActivities` | bool | true | – | LH: /LE996/ |
| /PF7997/ | Reduzierter Modus Standardfaktor | `pause.reducedDefaultPct` | int % | 75 | 25–100, Schritt 5 | LH: /LE997/ |
| /PF7998/ | Warnungen während Pause | `pause.warningsDuringPause` | bool | false | – | LH: /LE998/ |

Interne, nicht vom Nutzer gesetzte Werte (ebenfalls `app_setting`, nicht zurücksetzbar, im Export enthalten): `backup.lastExportAt`, `shock.depthJump.manualUnlockAt`, `onboarding.version`, `reliability.batteryPromptShownAt`.

---

## 8. Qualitätssicherung

### 8.1 Teststrategie

| ID | Festlegung | LH |
|---|---|---|
| /PF8010/ | **Testpyramide:** (1) JVM-Unit-Tests für `:core:domain` – Schwerpunkt, Zeilenabdeckung ≥ 90 % (gemessen mit Kover), (2) Robolectric-Tests für Receiver, Benachrichtigungen, AlarmManager-Planung, (3) Room-Tests (DAO, Migration) als Instrumentierung, (4) Compose-UI-Tests für die Hauptabläufe, (5) manuelles Zuverlässigkeitsprotokoll auf dem Zielgerät. `./gradlew check` (Unit + Lint + Detekt + ktlint) muss vor jedem Commit grün sein; `connectedCheck` vor jedem Meilenstein. | LH: /LQ080/, /LQ010/ |
| /PF8020/ | **Pflicht-Unit-Tests der Fachlogik** (je Klasse mindestens die genannten Fälle): `SetSizeCalculator` (alle Rundungsarten, Max 0/1, Mindestsatzgröße, Überschreibung); `DeloadCalculator` (N = 3/4/8/aus, FORCE_ON/OFF, Pausewochen, Wochenbeginn-Wechsel); `AvailabilityCalculator` (Fenster − Nachtruhe über Mitternacht − Boxpuffer − Fremdeinheit-Puffer, laufende Stoppuhr, Einheit ohne Uhrzeit, nachgetragene Einheit); `GtgReminderPlanner` (gleichmäßig/fest/morgens, Mindestabstand, Schlummern, „heute auslassen", Ziel erreicht, zu wenig Zeit, Zusammenlegen); `LadderEngine` (Pausenformel, beide Reihenfolgen, Reduktion inkl. „Sprosse > newTop", Übernahme immer/nie/fragen, Abbruch); `DensityEngine` (Pause, Undo, „zählt nicht", Nachlauf 10 s, Vergleichbarkeit); `ShockEngine`; `DayTypeResolver` + `AdjustmentReconciler` (Absenkung 0/1/2 Stufen, Untergrenze leicht/Ruhe, mehrere Einheiten, Rückgängig bleibt bestehen, NOT_HAPPENED nimmt zurück, nur Vorschlag, Anhebung mit/ohne Fremdeinheit, Obergrenze, Ruhetag, manuelle Übersteuerung, vergangene Tage unverändert); `WarningEngine` (jede Regel positiv/negativ, So → Mo, harte Fremdeinheit, Pause); `CompletionCalculator`; `ReentryPolicy`; `LoadConflictDetector`; `JsonImporter`/`ImportValidator`/`JsonMigrator`. | LH: /LZ020/, /LZ030/, /LZ040/, /LZ060/, /LF526/, /LF162/ |
| /PF8030/ | **Zeit-Tests mit `FakeClock`:** `FakeClock` erlaubt `setNow(Instant)`, `advanceBy(Duration)`, `setZone(ZoneId)` und simuliert `elapsedRealtime` inkl. Neustart (Reset + Boot-Zähler +1). Pflichtszenarien (Zone `Europe/Berlin`): Sommerzeitbeginn 29.03.2026 (Fenster 02:00–03:00 existiert nicht), Winterzeitbeginn 25.10.2026 (02:00–03:00 doppelt), Nachtruhe über Mitternacht in beiden Umstellungsnächten, Wochenwechsel So → Mo (Warnung), Wechsel des Wochenbeginns, Reise Berlin → New York → Berlin mit Sätzen um Mitternacht, manuelle Uhrumstellung ± 2 h während laufender Planung und Timer, Neustart während Dichteblock (Ende vor/nach Wiederanlauf). | LH: /LQ160/, /LQ020/, /LZ340/ |
| /PF8040/ | **Alarm-Tests (Robolectric `ShadowAlarmManager`):** Nach jedem Domänenereignis ist genau ein Alarm je Ereignistyp mit dem erwarteten Zeitpunkt gestellt; nach `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` werden alle Alarme korrekt neu gestellt; ohne Exakt-Berechtigung wird inexakt geplant; Benachrichtigungsaktionen „Erledigt/Später/Heute auslassen" schreiben die richtigen Daten und planen neu. | LH: /LQ010/, /LZ340/, /LF280/ |
| /PF8050/ | **Instrumentierung:** Room-DAO-Tests mit 50 000 generierten Einträgen (Abfragezeiten), `MigrationTest` über alle Versionen, Compose-UI-Tests: Satz abhaken + rückgängig, Schock → Leitern → BSS-Kette, Dichteblock mit Pause/Undo/„zählt nicht", Max-Test, Schnellaktion Fremdeinheit + Rückgängig, Pause starten/beenden, Einstellung zurücksetzen (Gruppe), Export → Löschen → Import ergibt identischen Bestand (Gleichheit aller Tabellen). UI Automator: Benachrichtigungsaktionen bei geschlossener App. | LH: /LQ080/, /LQ130/, /LQ040/ |
| /PF8060/ | **Zuverlässigkeitsprotokoll (manuell, Zielgerät, vor Abnahme):** 3 Tage Normalbetrieb mit Standardeinstellungen; Auswertung `reminder_log`: jede Satz-Erinnerung ≤ 5 min nach Plan; Doze-Test (`adb shell dumpsys deviceidle force-idle`) mit Erinnerung und laufendem Dichteblock; Neustart-Test (Erinnerung nach Neustart kommt); App aus „Letzte Apps" gewischt; Energiesparmodus an; Bildschirm aus während 15-Min-Dichteblock (Ende-Signal ≤ 1 s Abweichung, gemessen gegen Stoppuhr). | LH: /LQ010/, /LQ020/ |
| /PF8070/ | **Leistungsmessung:** Macrobenchmark `StartupBenchmark` (Kaltstart bis erster vollständiger Frame von **Heute**) mit 50 000 Einträgen; Tipp-Latenz über `JankStats`/Frame-Metriken auf Zähl-Screens; Abfragezeiten per DAO-Test. Baseline-Profil wird im Release-Build mitgeliefert. | LH: /LQ030/ |
| /PF8080/ | **Robustheit Import:** Testkorpus `test-fixtures/import/` mit: leere Datei, Nicht-JSON, fremdes JSON, falsches `format`, zu neue `formatVersion`, fehlende Pflichtfelder, ungültige Aufzählung, verletzter Fremdschlüssel, doppelte IDs, 60-MB-Datei, CSV mit falschen Köpfen, CSV mit Dubletten; jeweils erwartetes Ergebnis „abgewiesen, Bestand unverändert" bzw. Bericht. Für jede veröffentlichte `formatVersion` liegt eine Beispieldatei bei, die importierbar bleiben muss. | LH: /LQ130/, /LQ140/ |
| /PF8090/ | **Datenschutz-Prüfung:** `ManifestPermissionTest` (/PF2130/); Abhängigkeitsprüfung im CI (`./gradlew :app:dependencies` gegen Sperrliste: firebase, analytics, crashlytics, ads, okhttp, retrofit, ktor-client). | LH: /LQ090/, /LQ100/ |
| /PF8100/ | **Barrierefreiheit/Lesbarkeit:** Compose-Tests mit aktivierten Accessibility-Checks; manueller TalkBack-Durchlauf der Hauptabläufe; Screenshots bei Schriftgröße 200 % und Anzeigegröße „groß" ohne abgeschnittene Texte. | LH: /LQ120/, /LQ070/ |
| /PF8110/ | **Lokalisierung:** Lint `HardcodedText`/`MissingTranslation` als Fehler; Pseudolokalisierung (`en-XA`) zeigt keine abgeschnittenen Texte. | LH: /LQ150/ |
| /PF8120/ | **Akku:** 24-h-Messung ohne Timer (`adb shell dumpsys batterystats --reset` … `dumpsys batterystats`): Anteil der App < 2 %, Wake-ups ≤ 30. | LH: /LQ110/ |
| /PF8150/ | **Kontrast-Test:** Unit-Test berechnet WCAG-Kontrast aller Tagestypfarben/Textfarben-Paare in allen Paletten und beiden Schemata (≥ 4,5 : 1 für Text, ≥ 3 : 1 für große Ziffern/Flächen). | LH: /LQ070/, /LE900/ |

### 8.2 Messbare Qualitätsziele

| ID | Ziel (messbar) | Messung | LH |
|---|---|---|---|
| /PF8210/ | Satz-Erinnerung ≤ 5 min, Timer-Signal ≤ 1 min Abweichung (Ziel ≤ 2 s) – bei erteilten Berechtigungen in 100 % der Fälle des Protokolls | /PF8060/, `reminder_log` | LH: /LQ010/ |
| /PF8220/ | Timer-Abweichung ≤ 1 s nach 15 min mit Bildschirm aus | /PF8060/ | LH: /LQ020/ |
| /PF8230/ | Tipp → sichtbare Änderung < 100 ms (P95); Kaltstart bis **Heute** < 2 s (P90) auf dem Zielgerät mit 50 000 Einträgen | /PF8070/ | LH: /LQ030/ |
| /PF8240/ | Abhaken in ≤ 2 Tipps aus Benachrichtigung (1) bzw. Startbildschirm (Verknüpfung: 2; Widget: 1) | UI-Test | LH: /LQ040/ |
| /PF8250/ | Hauptaktionen ≥ 96 dp, Zähler ≥ 1/3 Höhe, alle Hauptaktionen im unteren Drittel | Compose-Test (`assertHeightIsAtLeast`, Position) | LH: /LQ050/, /LQ060/ |
| /PF8260/ | 0 verlorene Eingaben in 20 Prozess-Kills (`adb shell am kill`) während laufender Einheiten | /PF8050/ manuell | LH: /LQ080/ |
| /PF8270/ | 100 % des Import-Korpus korrekt abgewiesen ohne Bestandsänderung | /PF8080/ | LH: /LQ130/, /LQ140/ |
| /PF8280/ | Akkuanteil < 2 % / 24 h ohne Timer | /PF8120/ | LH: /LQ110/ |

### 8.3 Abnahmekriterien je Muss-Anforderung (kompakt)

Abnahme gilt als bestanden, wenn alle Kriterien erfüllt sind, die automatisierten Tests grün sind und das Zuverlässigkeitsprotokoll vorliegt.

| ID | Festlegung | LH |
|---|---|---|
| /PF8300/ | Abnahmekriterien gemäß folgender Tabelle; jede Zeile ist ein Prüffall im Abnahmeprotokoll. | LH: /LZ010/, /LZ020/, /LZ030/, /LZ040/, /LZ050/, /LZ060/, /LZ070/, /LZ080/, /LZ090/, /LZ100/ |


| LH-ID | Abnahmekriterium |
|---|---|
| /LZ010/ | Neuinstallation zeigt Mo S, Di M, Mi L, Do R, Fr L, Sa S, So M; jeder Tag änderbar. |
| /LZ020/ | Max-Test 15 → Satzgröße 7; nach Deload-Woche erscheint offener Max-Test je Übung. |
| /LZ030/ | Erinnerungen nur in Fenstern, nicht in Ruhezeiten/Puffern, Abstand ≥ 15 min. |
| /LZ040/ | Leiter, Dichteblock, Schock vollständig mit Timer, Zähler und Abhaken durchführbar. |
| /LZ050/ | Flugmodus: alle Funktionen nutzbar; kein Konto; Verlauf zeigt alle Einheiten. |
| /LZ060/ | Bei N = 4 ist jede 4. Woche Deload mit halbiertem Volumen. |
| /LZ070/ | Diagramme Max, Satzgröße, Dichteblock-Sätze, Leiter-Wdh. je Übung vorhanden. |
| /LZ080/ | Jede /LE/-Einstellung ist in der App änderbar und zurücksetzbar (Checkliste Kap. 7). |
| /LZ090/ | Fremdeinheit spontan und geplant erfassbar; wirkt auf Erinnerungen, Warnungen, Auswertung. |
| /LZ100/ | Keine Aktion wird durch Warnungen verhindert; Tagestyp/Volumen/Pause jederzeit änderbar. |
| /LF010/ | Jeder Wochentag hat genau einen der vier Typen. |
| /LF020/ | Standardbelegung wie /LZ010/. |
| /LF030/ | Speichern fragt „sofort/nächste Woche"; Wirkung ab gewähltem Datum, Vergangenheit unverändert. |
| /LF040/ | Schwerer Tag zeigt GtG, Schock, Leitern, BSS in dieser Reihenfolge; BSS links/rechts getrennt abhakbar. |
| /LF050/ | Mittlerer Tag zeigt GtG + Dichteblock 15 min mit gewählter Übung. |
| /LF060/ | Leichter Tag zeigt nur GtG + Technik-Check. |
| /LF070/ | Ruhetag: keine Satz-Erinnerung, Erholungshinweise, Zwischenauswertung, Gelenk-Skala. |
| /LF080/ | Mo Jumpsquats, Sa explosive Liegestütze als Standard; änderbar. |
| /LF090/ | Di BSS 5 je Bein; So wechselt wöchentlich Liegestütze/Rudern. |
| /LF100/ | **Heute** zeigt beim Öffnen Typ (Farbe + Text), Blöcke in Reihenfolge, Erledigungsstand. |
| /LF120/ | Boxen Mi/Fr 19:00–20:30 vorhanden; weitere Termine anlegbar. |
| /LF130/ | Keine Erinnerung zwischen 17:00 und 20:30 an Boxtagen (Puffer 120). |
| /LF140/ | Hinweis „Schultern/Arme schonen" an Boxtagen sichtbar. |
| /LF162/ | Boxen am Mi aussetzen → Mi wird mittel mit Dichteblock + Banner; Rückgängig und Wiedereinsetzen stellen leicht wieder her; mit eingetragener Fremdeinheit keine Anhebung. |
| /LF170/ | Max-Test für push, pull, squat, bss durchführbar, speichert Stufe. |
| /LF180/ | Formel und Rundung gemäß /PF5210/, nie < 1. |
| /LF190/ | Überschreibung sichtbar markiert, zurücksetzbar. |
| /LF200/ | Nach Deload offener Test je Übung angezeigt; alte Satzgröße gilt bis zum Test. |
| /LF220/ | Hinweis „nur saubere Wdh."; Eingabe per Zähler und Zahl. |
| /LF230/ | Ziel 8, Erfüllt ab 5; an Ruhetagen keine Sätze. |
| /LF240/ | Liegestütze und Rudern/Klimmzüge aktiv, Kniebeugen zuschaltbar. |
| /LF250/ | Ein Tipp hakt ab; abweichende Wdh. eingebbar; rückgängig möglich. |
| /LF260/ | Abhaken < 15 min nach letztem Satz: Hinweis, Satz zählt. |
| /LF270/ | Siehe /LZ030/; geprüft per Unit-Test und Protokoll. |
| /LF290/ | Nach 8/8 keine weitere Erinnerung für diese Übung. |
| /LF310/ | Faustregel-Text im GtG-Screen sichtbar. |
| /LF320/ | Leiter 1–5 führt Sprosse für Sprosse, zählt 15 Wdh. je Leiter und gesamt. |
| /LF330/ | Oberste Sprosse Drücken 1–5, Ziehen Klimmzüge 1–3 / Rudern 1–5 einstellbar. |
| /LF340/ | 3–5 Leitern; Reihenfolge abwechselnd/nacheinander. |
| /LF345/ | Pausen 6/9/12/15/35 s bei Standard; Signal am Ende. |
| /LF350/ | Reduktion während Sprosse 5 beendet Leiter bei 4; Übernahme für Rest nach Einstellung. |
| /LF355/ | Gespeicherte Sprossen entsprechen den geschafften; Vorwochenwert sichtbar. |
| /LF360/ | Timer 15 min mit Start/Pause/Abbruch, Signal am Ende. |
| /LF362/ | Satzgröße fest während Block. |
| /LF364/ | Tippfläche ≥ 1/3 Bildschirm; ein Tipp = ein Satz. |
| /LF366/ | „Zählt nicht" reduziert Zählung, Satz bleibt in Liste. |
| /LF368/ | Vorwochenwert bei gleichen Bedingungen; sonst Hinweis. |
| /LF380/ | Schock steht vor Leitern; Hinweis, wenn Leitern zuerst begonnen. |
| /LF382/ | Dritte Schock-Einheit in der Woche erzeugt Warnung. |
| /LF384/ | 5 × 5 Vorgabe, Pause 90 s mit Timer. |
| /LF386/ | Taste „Explosivität lässt nach" beendet Satz und speichert Wdh. |
| /LF388/ | Drei Schock-Übungen mit Technikhinweisen vorhanden. |
| /LF390/ | Niedersprung gesperrt bis 6 Grundlagenwochen; Fortschritt sichtbar; manuelle Freischaltung mit Bestätigung. |
| /LF392/ | Hinweis „kein Konditionstraining" im Schock-Screen. |
| /LF400/ | Je Bewegung geordnete Stufen mit Beschreibung und Technik. |
| /LF402/ | Acht Drück-Stufen in Lastenheft-Reihenfolge. |
| /LF404/ | Rudern unter dem Tisch → Klimmzüge mit Hinweisen. |
| /LF406/ | Kniebeugen → BSS mit Hinweisen. |
| /LF408/ | Stufe hoch/runter; Wechsel mit Datum im Verlauf. |
| /LF410/ | Max < 5 auf Stufe Boden → Vorschlag Tisch/Wand. |
| /LF420/ | Deload-Woche markiert, Volumen 50 %. |
| /LF422/ | In Deload: GtG 4 Sätze, 3 Leitern, Dichteblock 8 min, 3 Schock-Sätze (Standard). |
| /LF424/ | Siehe /LF200/. |
| /LF430/ | RIR-Abfrage 0–5 nach Leitern und Dichteblock. |
| /LF432/ | Gelenk-Skala 1–5 am Ruhetag und in der Wochenauswertung. |
| /LF440/ | So schwer + Mo schwer → Warnung (auch über Wochenwechsel). |
| /LF450/ | Siehe /LF382/. |
| /LF460/ | Woche ohne Ruhetag → Warnung. |
| /LF464/ | Warnungen blockieren nichts; jede Regel einzeln abschaltbar. |
| /LF470/ | Kalender und Liste mit Tagestyp und Erledigungsgrad. |
| /LF472/ | Verläufe je Übung für alle sieben Größen. |
| /LF474/ | Wochenauswertung So 20:00 über 7 Tage; Zwischenauswertung am Ruhetag. |
| /LF478/ | Notiz je Tag speicher- und wieder anzeigbar. |
| /LF480/ | Keine Netzwerkberechtigung; Daten nur in App-Speicher. |
| /LF482/ | Export JSON und CSV erzeugt Dateien gemäß /PF4510/, /PF4540/. |
| /LF484/ | Import JSON stellt Bestand inkl. Einstellungen her; CSV-Import für Protokolle; Rückfrage vor Überschreiben. |
| /LF490/ | Löschen erst nach zwei Bestätigungen. |
| /LF500/ | Erholungshinweise als statischer Text, keine Erfassung. |
| /LF502/ | Methodenerklärungen und Grundregel in Hilfe. |
| /LF504/ | Technikhinweise je Übung. |
| /LF510/ | Fünf Standard-Aktivitätsarten (+ Boxen-Zusatz); anlegen/bearbeiten/löschen. |
| /LF512/ | Belastungsprofil je Art änderbar. |
| /LF514/ | Spontanerfassung mit Vorbelegung „jetzt", auch rückwirkend. |
| /LF516/ | Planung für Zukunft; verschieben/erledigt/löschen. |
| /LF518/ | Alle Felder inkl. optionaler Strecke/Notiz speicherbar. |
| /LF522/ | Keine Erinnerung im Puffer vor/während/nach Fremdeinheit. |
| /LF524/ | Harte Radeinheit + BSS am selben Tag → Hinweis mit drei Optionen. |
| /LF526/ | Schnellaktion „Radfahren" an schwerem Tag → mittel + Banner; Rückgängig stellt schwer her; nie unter leicht. |
| /LF527/ | Geplante Einheit senkt am Tag ab; Löschen/„nicht stattgefunden" nimmt zurück; Modi „nur Vorschlag"/„aus"; Boxen senkt nicht. |
| /LF528/ | Harte Einheit an Tag vor schwerem Tag → Warnung (Standard); leichte nicht. |
| /LF530/ | Keine Warnung wegen Gesamtbelastung bei beliebig vielen Einheiten. |
| /LF534/ | Fremdeinheiten in Heute, Woche und Kalender sichtbar. |
| /LF540/ | Fremdeinheiten in JSON/CSV enthalten und importierbar. |
| /LF544/ | Zwei Einheiten am selben Tag speicherbar. |
| /LF550/ | Tagestyp jedes Tages änderbar, Block auslassbar, Original sichtbar. |
| /LF552/ | Pause unbefristet: keine Erinnerungen, keine Warnungen, keine Wertung. |
| /LF558/ | Nach Absenkung schwer → mittel sind Schock/Leitern „entfallen", tauchen an keinem anderen Tag auf, bleiben manuell startbar. |
| /LD010/–/LD200/ | Jede Tabelle aus 4.2 existiert mit den genannten Feldern (Schema-Test gegen exportiertes Room-Schema); Export enthält alle Datenobjekte. |
| /LQ010/–/LQ160/ (Muss) | Ziele aus 8.2 erfüllt; /LQ090/: Manifest-Test; /LQ100/: Flugmodus-Durchlauf; /LQ150/: Lint-Lokalisierung grün; /LQ160/: Zeit-Tests /PF8030/ grün. |
| /LB010/–/LB380/ (Muss) | Jeder Muss-Screen gemäß 6.3 erreichbar und mit beschriebenen Elementen; Navigation mit fünf Zielen unten; Timer-Leiste und dauerhafte Benachrichtigung; Zurück verwirft nichts; Satz-Erinnerung mit drei Aktionen; Signal am Pausenende; Schnellaktion und Pause-Taste in **Heute**. |

---

## 9. Projektplan

### 9.1 Meilensteine und Reihenfolge

| ID | Meilenstein (Reihenfolge verbindlich) | Inhalt | Aufwand (PT, grob) | LH |
|---|---|---|---|---|
| /PF9010/ | **M0 Gerüst** | Module, Versionskatalog, Convention-Plugins, CI-Skript `check`, Theme/Farben, Navigation mit 5 Zielen (leere Screens), Room-DB v1 mit allen Tabellen aus 4.2, Seed, `AppClock`/`FakeClock`, `SettingsCatalog` mit allen Schlüsseln, Manifest-Test | 3–4 | LH: /LB200/, /LQ090/, /LD150/ |
| /PF9020/ | **M1 Plan & Heute** | `WeekPlanResolver`, `DayTypeResolver` (ohne Auto-Anpassungen), `DayProgramBuilder`, `DeloadCalculator`, **Heute**, **Woche** (Anzeige + Bearbeiten), manuelle Tagesanpassung, Notiz | 4–5 | LH: /LF010/, /LF100/, /LF420/, /LF550/ |
| /PF9030/ | **M2 Übungen, Max-Test, GtG** | Progressions-Bibliothek, Stufenwechsel, Max-Test, Satzgrößenberechnung, **Verteilte Sätze** mit Abhaken/Rückgängig/Mindestabstand | 4 | LH: /LF170/, /LF230/, /LF400/ |
| /PF9040/ | **M3 Erinnerungen** | `AvailabilityCalculator`, `GtgReminderPlanner`, `AlarmCoordinator`, Receiver, Kanäle, Satz-Erinnerung mit Aktionen, feste Fremdtermine inkl. **Aussetzen eines Datums** (Minimalumfang von /LF160/, Voraussetzung für /LF162/), Zuverlässigkeits-Screen, Berechtigungsabfragen, minimale Ersteinrichtung (Startdatum, Berechtigungen) | 5–6 | LH: /LZ030/, /LF270/, /LF160/, /LQ010/ |
| /PF9050/ | **M4 Geführte Einheiten** | Timer-Dienst + Alarm-Absicherung, Signale, Timer-Leiste, **Schock**, **Leitern**, **BSS**, **Dichteblock**, RIR-Abfrage, Vorwochenvergleiche | 6–7 | LH: /LZ040/, /LQ020/ |
| /PF9060/ | **M5 Fremdeinheiten & Anpassungen** | Aktivitätsarten, Erfassen/Planen, Schnellaktion, Puffer, `AdjustmentReconciler` (Absenkung + Anhebung), Banner/Rückgängig, Belastungsabgleich, Pausenmodus, `WarningEngine`, Deload-Effekte, Max-Test nach Deload | 6–7 | LH: /LZ090/, /LF526/, /LF162/, /LF552/ |
| /PF9070/ | **M6 Auswertung & Daten (MVP-Abschluss)** | Verlauf (Kalender/Liste/Tagesdetail), Diagramme, Ruhetag/Wochenauswertung, Gelenk-Skala, Export/Import JSON+CSV, Alle Daten löschen, Hilfe-Texte, Abnahmetests, Zuverlässigkeitsprotokoll | 6–7 | LH: /LZ050/, /LZ070/, /LF482/, /LF484/ |
| /PF9080/ | **M7 Soll-Umfang** | Tag tauschen, Deload vorziehen/verschieben, Technik-Check, vollständige Ersteinrichtung, Morgen-Hinweis, Max-Test-/Auswertungs-Erinnerungen, Fremdtermin verschieben, Nachfrage „fand statt?", Stoppuhr/Duplizieren, Wiedereinstieg, reduzierter Modus, Statistik Fremdeinheiten, Wochenübersicht Fremdbelastung, Backup-Erinnerung, Warnung Reserve 0, Gelenk-Hinweis, Erholungshinweis harte Einheit, Monatsauswertung Dichteblock, Stufe-hoch-Vorschlag | 8–10 | LH: /LF110/, /LF426/, /LF300/, /LB140/, /LF554/, /LF556/ |
| /PF9090/ | **M8 Wunsch-Umfang** | Widget (Glance), PDF-Wochenexport, Tempo-Variante, eigene Übungen/Stufen, Wellen-Hinweis, englische Übersetzung | 6–8 | LH: /LZ130/, /LB350/, /LF488/, /LF371/, /LF414/, /LF466/ |

**MVP-Schnitt:** M0–M6 enthalten alle Muss-Anforderungen. Aus Soll gehören nur dazu: das Aussetzen eines Fremdtermins für ein Datum (/LF160/, Voraussetzung für /LF162/) und eine minimale Ersteinrichtung (Startdatum, Berechtigungen). /LQ040/ wird im MVP über Benachrichtigungsaktion + App-Verknüpfung erfüllt (/PF2520/). **Summe MVP ca. 34–40 Personentage**, gesamt mit Soll/Wunsch ca. 48–58 Personentage (Schätzung für einen Entwickler mit Claude Code; Unsicherheit ± 30 %).

### 9.2 Risiken

| ID | Risiko | Gegenmaßnahme | LH |
|---|---|---|---|
| /PF9110/ | Hersteller beenden die App trotz exakter Alarme → Erinnerungen verspätet | Akku-Ausnahme, Hersteller-Hilfetexte, Selbstdiagnose (/PF2410/–/PF2430/), Test auf dem Zielgerät früh in M3 | LH: /LQ010/ |
| /PF9120/ | Android-Versionen ändern Regeln für exakte Alarme/FGS-Typen | Kapselung in `:core:platform`, Fallback inexakt, „Beim Bau prüfen"-Stellen | LH: /LQ010/, /LQ020/ |
| /PF9130/ | Komplexität der Wechselwirkungen (Absenkung, Anhebung, Pause, Tausch, Deload) erzeugt Fehler | Eine zentrale Vorrangregel (/PF5110/), Reconciler idempotent, umfangreiche Unit-Tests (/PF8020/) | LH: /LF526/, /LF162/, /LF552/ |
| /PF9140/ | Fachliche Annahmen (Kap. 11) erweisen sich als falsch | Alle Annahmen als Einstellungen oder isolierte Konstanten umgesetzt; Klärung vor M5 | LH: /LZ080/ |
| /PF9150/ | Datenverlust durch Verlust des Signaturschlüssels oder fehlgeschlagene Migration | Schlüsselsicherung (/PF2620/), DB-Kopie vor Migration (/PF4420/), Backup-Erinnerung | LH: /LQ080/, /LZ350/ |
| /PF9160/ | Umfang wächst (Soll/Wunsch drängen in MVP) | Verbindliche Meilenstein-Reihenfolge, MVP-Schnitt oben | LH: /LZ050/ |

---

## 10. Rückverfolgbarkeitsmatrix

Automatisch erzeugt aus der Spalte „LH" aller /PF/-Definitionen (Skript `build_check.py`). Jede Lastenheft-ID /LZ/, /LF/, /LD/, /LQ/, /LB/, /LE/ ist mindestens einer /PF/-Anforderung zugeordnet. „Rahmen" = Lastenheft-Zeile ohne Priorität (Abgrenzung/Betriebsbedingung), „Einstellung" = /LE/-ID.

### 10.1 Zielbestimmung (/LZ/)

| LH-ID | Priorität | Kurztitel (Lastenheft) | erfüllt durch |
|---|---|---|---|
| /LZ010/ | Muss | Die App bildet einen konfigurierbaren Wochenplan mit den Tagestypen … | /PF5020/, /PF6210/, /PF8300/ |
| /LZ020/ | Muss | Die App ermittelt per Max-Test je Übung die Satzgröße (Standard 50 … | /PF5210/, /PF5240/, /PF8020/, /PF8300/ |
| /LZ030/ | Muss | Die App erinnert an über den Tag verteilte Sätze (Grease the Groove … | /PF2210/, /PF5330/, /PF5340/, /PF8020/, /PF8300/, /PF9040/ |
| /LZ040/ | Muss | Die App führt durch Leitern, Dichteblock und Schockmethode mit Time … | /PF2230/, /PF8020/, /PF8300/, /PF9050/ |
| /LZ050/ | Muss | Die App protokolliert alle Einheiten lokal, zeigt Verlauf und Forts … | /PF2050/, /PF2060/, /PF2090/, /PF3010/, /PF3020/, /PF3030/, /PF8300/, /PF9070/, /PF9160/ |
| /LZ060/ | Muss | Die App plant alle N Wochen (Standard 4) eine Deload-Woche mit halb … | /PF5610/, /PF8020/, /PF8300/ |
| /LZ070/ | Muss | Grafische Fortschrittskurven (Max, Satzgröße, Dichteblock-Sätze, Le … | /PF2110/, /PF5880/, /PF8300/, /PF9070/ |
| /LZ080/ | Muss | Alle in Kapitel 7 genannten Werte sind vom Nutzer einstellbar. | /PF4250/, /PF6320/, /PF7001/, /PF7002/, /PF7003/, /PF8300/, /PF9140/ |
| /LZ090/ | Muss | Der Nutzer kann flexible Fremdeinheiten (z. B. Schwimmen, Radfahre | /PF5730/, /PF8300/, /PF9060/ |
| /LZ100/ | Muss | Der Nutzer behält die Hoheit über sein Training: Die App setzt kei | /PF2330/, /PF5060/, /PF5680/, /PF8300/ |
| /LZ130/ | Wunsch | Startbildschirm-Widget mit dem heutigen Tagestyp und offenen Sätzen. | /PF2510/, /PF6490/, /PF9090/ |
| /LZ210/ | Rahmen | … ein Ernährungs- oder Supplement-Tracker. Hinweise zu Protein und … | /PF2160/ |
| /LZ220/ | Rahmen | … ein Trainingsplaner für Geräte oder Zusatzgewichte. Es wird nur m … | /PF2170/ |
| /LZ230/ | Rahmen | … ein Ausdauer- oder Konditionsprogramm. Die Schockmethode ist ausd … | /PF2170/ |
| /LZ240/ | Rahmen | … ein Box-Trainingsplaner. Boxen sowie flexible Fremdeinheiten (Sch … | /PF2170/ |
| /LZ250/ | Rahmen | … ein soziales Netzwerk oder Cloud-Dienst. Es gibt kein Konto, kein … | /PF2130/, /PF2140/, /PF2610/, /PF2630/ |
| /LZ260/ | Rahmen | … ein Medizinprodukt. Die Selbsteinschätzung (Gelenke, Reserve) die … | /PF2170/ |
| /LZ270/ | Rahmen | … eine Wearable- oder Sensor-App. Wiederholungen werden nicht autom … | /PF2170/ |
| /LZ310/ | Rahmen | Android-Smartphone, Einsatz im Alltag mehrmals täglich, oft einhänd … | /PF2010/, /PF2020/, /PF2030/, /PF6040/ |
| /LZ320/ | Rahmen | Einsatz auf dem Boden liegend oder mit verschwitzten Händen: große … | /PF2030/, /PF6030/ |
| /LZ330/ | Rahmen | Dauerhaft offline nutzbar; keine Internetverbindung erforderlich. | /PF2010/, /PF2130/ |
| /LZ340/ | Rahmen | Erinnerungen müssen auch bei geschlossener App und nach Neustart de … | /PF2210/, /PF2220/, /PF2250/, /PF2270/, /PF2310/, /PF2410/, /PF5910/, /PF5940/, /PF8030/, /PF8040/ |
| /LZ350/ | Rahmen | Betrieb ohne Wartung durch Dritte; Datensicherung liegt in der Hand … | /PF2060/, /PF2140/, /PF2610/, /PF9150/ |

### 10.2 Produktfunktionen (/LF/)

| LH-ID | Priorität | Kurztitel (Lastenheft) | erfüllt durch |
|---|---|---|---|
| /LF010/ | Muss | Die App verwaltet einen Wochenplan, in dem jedem Wochentag genau ei … | /PF4030/, /PF4120/, /PF5020/, /PF9020/ |
| /LF020/ | Muss | Standardbelegung: Mo schwer, Di mittel, Mi leicht, Do Ruhe, Fr leic … | /PF5020/ |
| /LF030/ | Muss | Der Nutzer kann die Belegung jedes Wochentags ändern (/LE010/–/LE07 … | /PF4120/, /PF5020/, /PF6220/ |
| /LF040/ | Muss | Inhalt schwerer Tag in fester Reihenfolge: (1) verteilte Sätze übe | /PF4210/, /PF5030/, /PF6120/, /PF6260/ |
| /LF050/ | Muss | Inhalt mittlerer Tag: verteilte Sätze über den Tag plus ein 15-M | /PF5030/ |
| /LF060/ | Muss | Inhalt leichter Tag: ausschließlich die über den Tag verteilten Sä | /PF5030/, /PF5360/ |
| /LF070/ | Muss | Inhalt Ruhetag: kein Training, keine Satz-Erinnerungen; stattdesse | /PF5030/, /PF5870/, /PF6290/ |
| /LF080/ | Muss | Die Schock-Übung ist je schwerem Tag festgelegt; Standard: Montag Ju | /PF5040/ |
| /LF090/ | Muss | Die Dichteblock-Übung ist je mittlerem Tag festgelegt; Standard: Di … | /PF5040/ |
| /LF100/ | Muss | Die Tagesansicht zeigt beim Öffnen sofort Tagestyp (farblich), heut … | /PF5030/, /PF5860/, /PF6210/, /PF9020/ |
| /LF110/ | Soll | Der Nutzer kann einen Tag ad hoc tauschen oder verschieben (z. B. s … | /PF3050/, /PF5050/, /PF6220/, /PF9080/ |
| /LF120/ | Muss | Der Nutzer kann wiederkehrende Fremdtermine anlegen (Name, Wochenta … | /PF4130/, /PF5760/ |
| /LF130/ | Muss | Vor jedem Fremdtermin gilt eine einstellbare Pufferzeit, in der ke | /PF5330/ |
| /LF140/ | Muss | An Tagen mit Fremdtermin zeigt die App den Hinweis, die Sätze tagsü … | /PF5760/, /PF6210/ |
| /LF150/ | Soll | Die App warnt, wenn ein schwerer Tag oder eine Schock-Einheit auf e … | /PF5670/ |
| /LF160/ | Soll | Einzelne Fremdtermine können für ein bestimmtes Datum ausgesetzt od … | /PF4130/, /PF5760/, /PF5790/, /PF9040/ |
| /LF162/ | Muss | Anhebung bei Absage eines festen Fremdtermins: Wird ein fester Fre | /PF3050/, /PF4340/, /PF5110/, /PF5770/, /PF5790/, /PF8020/, /PF9060/, /PF9130/ |
| /LF170/ | Muss | Für jede Übung mit verteilten Sätzen (Liegestütze, Rudern/Klimmzüge … | /PF4150/, /PF5230/, /PF9030/ |
| /LF180/ | Muss | Die Satzgröße wird automatisch berechnet als Max × Prozentsatz (St | /PF5210/ |
| /LF190/ | Muss | Der Nutzer kann die berechnete Satzgröße je Übung manuell überschre … | /PF5220/ |
| /LF200/ | Muss | Nach jeder Deload-Woche fordert die App den Max-Test je Übung erne | /PF4150/, /PF5240/ |
| /LF210/ | Soll | Ein Max-Test kann jederzeit manuell gestartet werden. Wechselt die … | /PF5250/ |
| /LF220/ | Muss | Der Max-Test erinnert an die Regel „nur saubere Wiederholungen zähl … | /PF5230/, /PF6280/ |
| /LF230/ | Muss | An schweren, mittleren und leichten Tagen plant die App je Übung * | /PF5310/, /PF9030/ |
| /LF240/ | Muss | Übungen: Liegestütze, Rudern/Klimmzüge, optional Kniebeugen* | /PF5310/ |
| /LF250/ | Muss | Jeder Satz wird einzeln abgehakt (ein Tipp); optional mit tatsächl | /PF4170/, /PF5320/, /PF6230/ |
| /LF260/ | Muss | Zwischen zwei Sätzen derselben Übung gilt ein Mindestabstand von 15  | /PF5320/, /PF6230/ |
| /LF270/ | Muss | Erinnerungen für verteilte Sätze werden nur innerhalb der eingeste | /PF5330/, /PF5340/, /PF9040/ |
| /LF280/ | Soll | Die Erinnerung bietet direkt die Aktionen „erledigt", „später" (Sch … | /PF4160/, /PF5350/, /PF6420/, /PF8040/ |
| /LF290/ | Muss | Sind alle Sätze einer Übung erledigt, entfallen weitere Erinnerunge … | /PF5320/, /PF5340/ |
| /LF300/ | Soll | Technik-Check nach einem Satz (optional, /LE340/): Abfrage, ob die | /PF5360/, /PF9080/ |
| /LF310/ | Muss | Hinweis auf die Faustregel: „Könntest du den Satz 15 Minuten später … | /PF5320/, /PF6230/ |
| /LF320/ | Muss | Eine Leiter besteht aus aufsteigenden Sprossen 1, 2, 3 … bis zur o | /PF4180/, /PF5410/, /PF6250/ |
| /LF330/ | Muss | Oberste Sprosse einstellbar: Drücken 1–5 (Standard 5); Ziehen abhä | /PF5410/ |
| /LF340/ | Muss | Anzahl Leitern einstellbar 3–5 (Standard 5) je Bewegung. Drücken u | /PF5410/ |
| /LF345/ | Muss | Pausentimer zwischen den Sprossen, wachsend mit der Sprosse: nach  | /PF5420/, /PF6250/ |
| /LF350/ | Muss | Aktion „oberste Sprosse reduzieren" jederzeit während einer Leiter | /PF4180/, /PF5430/, /PF6250/ |
| /LF355/ | Muss | Die Leiter-Einheit wird mit allen tatsächlich geschafften Sprossen … | /PF4180/, /PF5430/, /PF5440/, /PF6250/ |
| /LF360/ | Muss | 15-Minuten-Timer (einstellbar, /LE510/) mit Start, Pause, Abbruch; | /PF5460/, /PF5470/, /PF6270/ |
| /LF362/ | Muss | Feste Satzgröße je Dichteblock (aus Max-Test oder manuell); Pausen | /PF4190/, /PF5460/ |
| /LF364/ | Muss | Tipp-Zähler: Ein großer Bereich, ein Tipp = ein abgeschlossener Sa | /PF5470/, /PF6270/ |
| /LF366/ | Muss | Ein Satz kann nachträglich als „zählt nicht" markiert werden (verk | /PF4190/, /PF5470/, /PF6270/ |
| /LF368/ | Muss | Vergleich mit Vorwoche: Anzeige der Satzanzahl derselben Übung, Ze | /PF4190/, /PF5480/, /PF6270/ |
| /LF369/ | Soll | Monatsauswertung „Fortschrittstest" (Beispiel aus dem Plan: von 12 … | /PF5490/, /PF6300/ |
| /LF371/ | Wunsch | Optionale Tempo-Variante für den Dichteblock (3 Sek. runter, 2 Sek. … | /PF5490/, /PF9090/ |
| /LF380/ | Muss | Die Schockmethode wird in einer Einheit immer zuerst ausgeführt (f | /PF5440/, /PF5520/ |
| /LF382/ | Muss | Höchstens 2 Schock-Einheiten pro Woche (einstellbar, /LE610/); bei | /PF5520/ |
| /LF384/ | Muss | Ablauf: 3–5 Sätze × 3–5 Wiederholungen, 1–2 Minuten Pause (Pau | /PF4200/, /PF5510/, /PF6240/ |
| /LF386/ | Muss | Der Satz endet, sobald eine Wiederholung nicht mehr explosiv ist.  | /PF4200/, /PF5510/, /PF6240/ |
| /LF388/ | Muss | Übungen der Schock-Bibliothek: Jumpsquats (weich landen, Knie über … | /PF5510/, /PF5540/ |
| /LF390/ | Muss | Der Niedersprung ist gesperrt, bis N Wochen Grundlagenarbeit absol | /PF5530/ |
| /LF392/ | Muss | Hinweistext: Schockmethode ist kein Konditionstraining, wenige Wie | /PF5510/, /PF6240/ |
| /LF400/ | Muss | Die App enthält je Bewegung eine geordnete Progressionsleiter (leic … | /PF4140/, /PF4430/, /PF5570/, /PF6310/, /PF9030/ |
| /LF402/ | Muss | Drücken (Liegestütze): Wand → Tisch → Boden → Füße erhöht → 2-Sek. | /PF5570/ |
| /LF404/ | Muss | Ziehen: Rudern unter dem Tisch (Tisch vorher auf Stabilität prüfen | /PF5570/ |
| /LF406/ | Muss | Beine: Kniebeugen → Bulgarian Split Squats (hinterer Fuß auf Stuhl | /PF5570/ |
| /LF408/ | Muss | Je Übung kann die aktuelle Stufe mit „Stufe hoch" / „Stufe runter" | /PF4240/, /PF5560/, /PF6310/ |
| /LF410/ | Muss | Regressionslogik: Schafft der Nutzer im Max-Test weniger als 5 Liege | /PF5560/ |
| /LF412/ | Soll | Schlägt Stufe hoch vor, wenn eine einstellbare Bedingung erfüllt is … | /PF5560/ |
| /LF414/ | Wunsch | Der Nutzer kann eigene Übungen und Stufen anlegen, umbenennen und s … | /PF4140/, /PF5580/, /PF6310/, /PF9090/ |
| /LF420/ | Muss | Alle N Wochen (Standard 4, /LE810/) ist eine Deload-Woche  | /PF5610/, /PF5630/, /PF5640/, /PF9020/ |
| /LF422/ | Muss | In der Deload-Woche reduziert die App automatisch Anzahl der vertei … | /PF5630/ |
| /LF424/ | Muss | Nach der Deload-Woche: Max-Test je Übung (/LF200/), danach neue Sat … | /PF5240/ |
| /LF426/ | Soll | Der Nutzer kann eine Deload-Woche vorziehen oder verschieben (z. B. … | /PF4350/, /PF5620/, /PF6220/, /PF9080/ |
| /LF430/ | Muss | Nach Leitern, Dichteblock und optional nach verteilten Sätzen: Abfr … | /PF4220/, /PF5660/ |
| /LF432/ | Muss | Gelenk-/Ermüdungsabfrage für Ellbogen, Brust, Schultern auf einer  | /PF4220/, /PF5660/ |
| /LF434/ | Soll | Bei hohen Werten (≥ Schwelle, /LE860/) schlägt die App vor, Volumen … | /PF5660/ |
| /LF440/ | Muss | Warnung: zwei schwere Tage hintereinander – auch über den Wochenwe | /PF5670/ |
| /LF450/ | Muss | Warnung: mehr als 2 Schock-Einheiten pro Woche. | /PF5670/ |
| /LF460/ | Muss | Warnung: kein Ruhetag in der Woche. | /PF5670/ |
| /LF462/ | Soll | Warnung, wenn bei Reserve 0 trainiert wurde (Muskelversagen widersp … | /PF5670/ |
| /LF464/ | Muss | Warnungen sind informativ, blockieren nicht und lassen sich einzeln … | /PF4230/, /PF5680/ |
| /LF466/ | Wunsch | Hinweis „Nicht jeden Tag wie einen schweren Tag behandeln – die Wel … | /PF5690/, /PF9090/ |
| /LF470/ | Muss | Kalender-/Listenansicht aller Trainingstage mit Tagestyp und Erledi … | /PF5860/, /PF6300/ |
| /LF472/ | Muss | Je Übung: Verlauf von Max, Satzgröße, Progressionsstufe, verteilten … | /PF5880/, /PF6300/ |
| /LF474/ | Muss | Wochenauswertung: Zusammenfassung der ganzen Woche (alle sieben Ta | /PF4220/, /PF5870/, /PF6290/ |
| /LF476/ | Soll | Diagramme für Fortschritt (Max, Dichteblock-Sätze, Leiter-Volumen). | /PF2110/, /PF5880/, /PF6300/ |
| /LF478/ | Muss | Freitext-Notiz je Tag („Wie fühlte es sich an?"). | /PF5890/ |
| /LF480/ | Muss | Alle Daten werden ausschließlich lokal auf dem Gerät gespeichert;  | /PF2060/, /PF2130/ |
| /LF482/ | Muss | Export aller Trainingsdaten als CSV und JSON. | /PF2110/, /PF4510/, /PF4540/, /PF6360/, /PF9070/ |
| /LF484/ | Muss | Import eines JSON-Exports (vollständige Wiederherstellung inkl. Ei | /PF4010/, /PF4520/, /PF4530/, /PF4550/, /PF6360/, /PF9070/ |
| /LF486/ | Soll | Manuelles Backup/Restore in eine vom Nutzer gewählte Datei; option | /PF2260/, /PF6360/ |
| /LF488/ | Wunsch | PDF-Export der Woche im Stil des bisherigen Ausdrucks (eine Seite  | /PF2110/, /PF6360/, /PF9090/ |
| /LF490/ | Muss | Löschen aller Daten mit doppelter Bestätigung. | /PF6360/ |
| /LF500/ | Muss | Hinweistexte zu Erholung und Baumaterial: genug Protein über den T | /PF6290/ |
| /LF502/ | Muss | Kurze Erklärung jeder Methode (Grease the Groove, Leiter, Dichteblo … | /PF6330/ |
| /LF504/ | Muss | Technikhinweise je Übung (Körper in gerader Linie, Brust fast bis z … | /PF5570/, /PF6310/, /PF6330/ |
| /LF506/ | Soll | Einführung beim ersten Start (Max-Tests, Wochenplan, Boxtermine, Ze … | /PF2320/, /PF6340/ |
| /LF510/ | Muss | Der Nutzer kann beliebig viele Aktivitätsarten (Vorlagen) anlegen, | /PF4040/, /PF4310/, /PF4430/, /PF5710/, /PF6370/ |
| /LF512/ | Muss | Jede Vorlage hat ein Belastungsprofil: betroffene Bereiche (Beine, | /PF4030/, /PF4310/, /PF5710/, /PF5720/, /PF6370/ |
| /LF514/ | Muss | Spontan erfassen: Der Nutzer legt eine Einheit mit wenigen Eingabe | /PF4320/, /PF5730/, /PF6350/ |
| /LF516/ | Muss | Im Voraus einplanen: Eine Einheit kann für ein künftiges Datum und | /PF4320/, /PF5730/, /PF6350/ |
| /LF518/ | Muss | Je Eintrag: Art, Datum, Beginn, Dauer, Intensität (leicht / mittel | /PF4320/, /PF5720/, /PF5730/, /PF6350/ |
| /LF520/ | Soll | Letzte Einheit duplizieren und Schnellstart-Stoppuhr: Die App  | /PF5730/, /PF6350/ |
| /LF522/ | Muss | Erinnerungs-Puffer: Vor, während und (einstellbar) nach einer eing | /PF5330/ |
| /LF524/ | Muss | Belastungsabgleich mit dem Tagesprogramm: Liegt am selben Tag oder | /PF5740/, /PF6210/ |
| /LF526/ | Muss | Automatische Tagestyp-Absenkung: Meldet der Nutzer „heute Radfah | /PF3050/, /PF4340/, /PF5110/, /PF5770/, /PF5780/, /PF6470/, /PF8020/, /PF9060/, /PF9130/ |
| /LF527/ | Muss | Die Absenkung gilt auch für im Voraus eingeplante Fremdeinheiten ( | /PF5750/, /PF5770/, /PF5780/ |
| /LF528/ | Muss | Die Warnregeln (/LF440/–/LF460/) berücksichtigen Fremdeinheiten opti | /PF5120/, /PF5670/, /PF5800/ |
| /LF530/ | Muss | Keine Gesamtbelastungs-Grenze: Die App gibt keine Warnung und kein | /PF5760/, /PF5800/ |
| /LF532/ | Soll | An Ruhetagen und in Deload-Wochen weist die App beim Eintragen | /PF5760/ |
| /LF534/ | Muss | Fremdeinheiten erscheinen in den Ansichten Heute und Woche (mi | /PF6210/, /PF6220/ |
| /LF536/ | Soll | Wochenübersicht der Fremdbelastung: Anzahl, Gesamtdauer und Vertei | /PF5870/, /PF6220/ |
| /LF538/ | Soll | Statistik je Aktivitätsart: Einheiten und Gesamtdauer pro Woche/Mo | /PF5880/, /PF6300/ |
| /LF540/ | Muss | Fremdeinheiten fließen in Export und Import (CSV/JSON, /LF482/–/LF4 … | /PF4510/, /PF4540/ |
| /LF542/ | Soll | Optionale Nachfrage: Nach Ablauf einer geplanten Fremdeinheit frag | /PF5750/, /PF6460/ |
| /LF544/ | Muss | Mehrere Fremdeinheiten pro Tag sind zulässig (z. B. Radfahren morg | /PF4320/, /PF5730/ |
| /LF546/ | Soll | Boxen als flexibler Zusatz: Eine einmalige Boxeinheit außerhalb de | /PF5710/ |
| /LF550/ | Muss | Manuelle Tagesanpassung jederzeit: Der Nutzer kann den Tagestyp je | /PF4160/, /PF4340/, /PF5060/, /PF5110/, /PF9020/ |
| /LF552/ | Muss | Pausenmodus (Krankheit, Urlaub, sonstiges): Der Nutzer kann das Tr | /PF4330/, /PF5010/, /PF5110/, /PF5810/, /PF5840/, /PF6380/, /PF6480/, /PF9060/, /PF9130/ |
| /LF554/ | Soll | Wiedereinstieg nach Pause: Beim Beenden einer Pause schlägt die Ap | /PF5820/, /PF6380/, /PF9080/ |
| /LF556/ | Soll | Reduzierter Modus (leichtere Phase): Der Nutzer kann das Volumen f | /PF4330/, /PF5630/, /PF5830/, /PF6380/, /PF9080/ |
| /LF558/ | Muss | Werden durch Absenkung (/LF526/), Anpassung (/LF550/) oder Pause Bl … | /PF4160/, /PF5030/, /PF5120/, /PF5800/, /PF5840/ |

### 10.3 Produktdaten (/LD/)

| LH-ID | Priorität | Kurztitel (Lastenheft) | erfüllt durch |
|---|---|---|---|
| /LD010/ | Muss | Nutzerprofil | /PF4110/, /PF5530/ |
| /LD020/ | Muss | Wochenplan-Vorlage | /PF4120/ |
| /LD030/ | Muss | Fremdtermin | /PF4130/ |
| /LD040/ | Muss | Übung | /PF4140/ |
| /LD050/ | Muss | Max-Test | /PF4150/ |
| /LD060/ | Muss | Trainingstag | /PF4160/, /PF5860/ |
| /LD070/ | Muss | Verteilter Satz | /PF4170/ |
| /LD080/ | Muss | Leiter-Einheit | /PF4180/ |
| /LD090/ | Muss | Dichteblock | /PF4190/ |
| /LD100/ | Muss | Schock-Einheit | /PF4200/ |
| /LD110/ | Muss | Bulgarian-Split-Squat-Abschluss | /PF4210/ |
| /LD120/ | Muss | Selbsteinschätzung | /PF4220/ |
| /LD130/ | Soll | Warnungsereignis | /PF4230/, /PF5680/ |
| /LD140/ | Muss | Progressionswechsel | /PF4240/ |
| /LD150/ | Muss | Einstellungen | /PF2060/, /PF4250/, /PF7001/, /PF7003/, /PF9010/ |
| /LD160/ | Muss | Exportdatei | /PF4010/, /PF4020/, /PF4260/, /PF4510/, /PF4540/ |
| /LD170/ | Muss | Fremdeinheit-Vorlage (Aktivitätsart) | /PF4310/ |
| /LD180/ | Muss | Fremdeinheit (Eintrag) | /PF4320/ |
| /LD190/ | Muss | Pause | /PF4330/ |
| /LD200/ | Muss | Tagesanpassung | /PF4340/, /PF5110/, /PF6380/ |

### 10.4 Qualität (/LQ/)

| LH-ID | Priorität | Kurztitel (Lastenheft) | erfüllt durch |
|---|---|---|---|
| /LQ010/ | Muss | Zuverlässigkeit Erinnerungen: Satz-Erinnerungen und Timer-Signale  | /PF2080/, /PF2120/, /PF2210/, /PF2220/, /PF2240/, /PF2270/, /PF2310/, /PF2330/, /PF2410/, /PF2420/, /PF2430/, /PF3050/, /PF4370/, /PF5340/, /PF5940/, /PF5950/, /PF8010/, /PF8040/, /PF8060/, /PF8210/, /PF9040/, /PF9110/, /PF9120/ |
| /LQ020/ | Muss | Timer-Genauigkeit: Dichteblock- und Pausentimer laufen sekundengen | /PF2120/, /PF2230/, /PF2240/, /PF2250/, /PF4360/, /PF5940/, /PF8030/, /PF8060/, /PF8220/, /PF9050/, /PF9120/ |
| /LQ030/ | Muss | Reaktionszeit: Abhaken eines Satzes und Tipp-Zähler reagieren sofo | /PF3030/, /PF3040/, /PF4050/, /PF6060/, /PF8070/, /PF8230/ |
| /LQ040/ | Muss | Bedienbarkeit: Ein Satz ist aus einer Benachrichtigung oder dem St | /PF2520/, /PF5350/, /PF6420/, /PF8050/, /PF8240/ |
| /LQ050/ | Muss | Einhändigkeit: Alle häufigen Aktionen (Abhaken, Zähler, Timer-Star | /PF6040/, /PF8250/ |
| /LQ060/ | Muss | Große Tasten: Hauptaktionen mindestens doppelt so groß wie Standar | /PF2040/, /PF6030/, /PF8250/ |
| /LQ070/ | Muss | Lesbarkeit: Timer und Zähler aus ca. 1–2 m lesbar; ausreichender K | /PF2040/, /PF6010/, /PF6030/, /PF6050/, /PF8100/, /PF8150/ |
| /LQ080/ | Muss | Datensicherheit: Kein Datenverlust bei Absturz, Akkuleerstand oder | /PF2050/, /PF2060/, /PF2070/, /PF2100/, /PF2620/, /PF3010/, /PF3040/, /PF3060/, /PF3070/, /PF4040/, /PF4410/, /PF4420/, /PF4520/, /PF5950/, /PF5960/, /PF8010/, /PF8050/, /PF8260/, /PF9150/ |
| /LQ090/ | Muss | Datenschutz: Keine Datenübertragung an Dritte, keine Werbung, kein | /PF2110/, /PF2130/, /PF2140/, /PF2310/, /PF3070/, /PF8090/, /PF9010/ |
| /LQ100/ | Muss | Offline-Fähigkeit: Sämtliche Funktionen sind ohne Netzverbindung v | /PF2130/, /PF2420/, /PF8090/ |
| /LQ110/ | Soll | Akku: Die App verursacht im Hintergrund keinen spürbaren Akkuverbr | /PF2210/, /PF2260/, /PF2440/, /PF8120/, /PF8280/ |
| /LQ120/ | Soll | Barrierefreiheit: Bedienelemente mit Beschriftung für Bildschirmle | /PF6020/, /PF6050/, /PF8100/ |
| /LQ130/ | Muss | Robustheit Import: Fehlerhafte oder fremde Importdateien werden er | /PF4520/, /PF4530/, /PF4550/, /PF8050/, /PF8080/, /PF8270/ |
| /LQ140/ | Soll | Abwärtskompatibilität: Exporte älterer App-Versionen bleiben impor | /PF2070/, /PF4410/, /PF4520/, /PF8080/, /PF8270/ |
| /LQ150/ | Muss | Lokalisierung: Alle Texte sind übersetzbar; Deutsch vollständig, E | /PF2150/, /PF8110/ |
| /LQ160/ | Muss | Zeit-/Datumslogik: Korrekte Behandlung von Sommer-/Winterzeit, Woc | /PF2080/, /PF2120/, /PF2250/, /PF2270/, /PF4020/, /PF5010/, /PF5910/, /PF5920/, /PF5930/, /PF5960/, /PF8030/ |

### 10.5 Bedienoberfläche (/LB/)

| LH-ID | Priorität | Kurztitel (Lastenheft) | erfüllt durch |
|---|---|---|---|
| /LB010/ | Muss | Heute (Start) | /PF5640/, /PF6020/, /PF6210/ |
| /LB020/ | Muss | Woche | /PF5640/, /PF6220/ |
| /LB030/ | Muss | Verteilte Sätze | /PF6230/ |
| /LB040/ | Muss | Schockmethode | /PF5510/, /PF6240/ |
| /LB050/ | Muss | Leitern | /PF5430/, /PF6250/ |
| /LB060/ | Muss | Bulgarian Split Squats | /PF6260/ |
| /LB070/ | Muss | Dichteblock | /PF5470/, /PF6270/ |
| /LB080/ | Muss | Max-Test | /PF5230/, /PF6280/ |
| /LB090/ | Muss | Ruhetag / Auswertung | /PF5870/, /PF6290/ |
| /LB100/ | Muss | Verlauf & Statistik | /PF6300/ |
| /LB110/ | Muss | Übungen & Progressionen | /PF6310/ |
| /LB120/ | Muss | Einstellungen | /PF6320/, /PF7002/ |
| /LB130/ | Soll | Hilfe/Glossar | /PF6330/ |
| /LB140/ | Soll | Ersteinrichtung | /PF2320/, /PF6340/, /PF9080/ |
| /LB150/ | Muss | Fremdeinheit erfassen/planen | /PF6350/ |
| /LB160/ | Muss | Aktivitätsarten verwalten | /PF6370/ |
| /LB170/ | Muss | Pause & Anpassung | /PF6380/ |
| /LB200/ | Muss | Hauptnavigation mit höchstens fünf Zielen, unten am Bildschirm: Heu … | /PF6110/, /PF9010/ |
| /LB210/ | Muss | Aus „Heute" führt ein Tipp auf einen Block direkt in den geführten … | /PF6120/ |
| /LB220/ | Muss | Laufende Timer bleiben sichtbar (Leiste/Benachrichtigung), wenn der … | /PF2230/, /PF3060/, /PF4360/, /PF6130/, /PF6430/ |
| /LB230/ | Muss | Zurück-Navigation verwirft keine Eingaben; Abbrechen einer laufende … | /PF2030/, /PF3060/, /PF6080/ |
| /LB240/ | Soll | Bildschirm bleibt während Timern/Zählern an (abschaltbar, /LE960/). | /PF6070/ |
| /LB300/ | Muss | Satz-Erinnerung mit Übung, Satzgröße und Aktionen „erledigt", „spät … | /PF5350/, /PF6420/ |
| /LB310/ | Muss | Dauerhafte Benachrichtigung während eines laufenden Timers mit Rest … | /PF2230/, /PF6430/ |
| /LB320/ | Muss | Signal bei Ende von Pause/Dichteblock: Ton und/oder Vibration gemäß … | /PF2230/, /PF6440/ |
| /LB330/ | Soll | Morgen-Hinweis (optional) mit Tagestyp und Tagesprogramm. | /PF6450/ |
| /LB340/ | Soll | Erinnerung an fälligen Max-Test nach Deload und an Wochenauswertung. | /PF5240/, /PF6460/ |
| /LB350/ | Wunsch | Startbildschirm-Widget: heutiger Tagestyp, offene Sätze je Übung, A … | /PF2510/, /PF6490/, /PF9090/ |
| /LB360/ | Soll | Getrennte Benachrichtigungskategorien (Satz-Erinnerungen, Timer, Hi … | /PF6410/ |
| /LB370/ | Muss | Schnellaktion „Heute: Fremdeinheit“ in Heute und Woche: Ei | /PF5780/, /PF6220/, /PF6470/, /PF6490/ |
| /LB380/ | Muss | Pause/Krank-Schaltfläche in Heute (Ein-Tipp „Training pausiere | /PF5810/, /PF6480/ |

### 10.6 Einstellungen (/LE/)

| LH-ID | Priorität | Kurztitel (Lastenheft) | erfüllt durch |
|---|---|---|---|
| /LE010/ | Einstellung | Tagestyp Montag | /PF5020/, /PF7010/ |
| /LE020/ | Einstellung | Tagestyp Dienstag | /PF5020/, /PF7020/ |
| /LE030/ | Einstellung | Tagestyp Mittwoch | /PF5020/, /PF7030/ |
| /LE040/ | Einstellung | Tagestyp Donnerstag | /PF5020/, /PF7040/ |
| /LE050/ | Einstellung | Tagestyp Freitag | /PF5020/, /PF7050/ |
| /LE060/ | Einstellung | Tagestyp Samstag | /PF5020/, /PF7060/ |
| /LE070/ | Einstellung | Tagestyp Sonntag | /PF5020/, /PF7070/ |
| /LE080/ | Einstellung | Erster Tag der Woche | /PF5010/, /PF7080/ |
| /LE090/ | Einstellung | Programm-Startdatum | /PF5010/, /PF7090/ |
| /LE095/ | Einstellung | Änderungen der Belegung gelten ab | /PF5020/, /PF7095/ |
| /LE110/ | Einstellung | Fremdtermin „Boxen" aktiv | /PF5760/, /PF7110/ |
| /LE120/ | Einstellung | Boxen Wochentage | /PF5760/, /PF7120/ |
| /LE130/ | Einstellung | Boxen Beginn / Ende | /PF5760/, /PF7130/ |
| /LE140/ | Einstellung | Pufferzeit vor Fremdtermin (keine Erinnerungen) | /PF5330/, /PF7140/ |
| /LE150/ | Einstellung | Pufferzeit nach Fremdtermin | /PF5330/, /PF7150/ |
| /LE160/ | Einstellung | Weitere feste Fremdtermine (wiederkehrend) | /PF5760/, /PF7160/ |
| /LE170/ | Einstellung | Hinweis „Schultern/Arme schonen" an Fremdtermin-Tagen | /PF5760/, /PF7170/ |
| /LE175/ | Einstellung | Tagestyp bei Absage eines festen Fremdtermins anheben (/LF162/) | /PF5790/, /PF7175/ |
| /LE176/ | Einstellung | Anhebung in Stufen | /PF5790/, /PF7176/ |
| /LE177/ | Einstellung | Obergrenze Tagestyp bei automatischer Anhebung | /PF5790/, /PF7177/ |
| /LE210/ | Einstellung | Satzgröße in % des Max | /PF5210/, /PF7210/ |
| /LE220/ | Einstellung | Rundung der Satzgröße | /PF5210/, /PF7220/ |
| /LE230/ | Einstellung | Mindest-Satzgröße | /PF5210/, /PF7230/ |
| /LE240/ | Einstellung | Max-Test nach Deload anfordern | /PF5240/, /PF7240/ |
| /LE250/ | Einstellung | Max-Test bei Progressionswechsel vorschlagen | /PF5250/, /PF7250/ |
| /LE260/ | Einstellung | Manuelle Satzgröße je Übung | /PF5220/, /PF7260/ |
| /LE270/ | Einstellung | Erinnerungsfrist für offenen Max-Test | /PF5240/, /PF7270/ |
| /LE310/ | Einstellung | Aktive Übungen | /PF5310/, /PF7310/ |
| /LE320/ | Einstellung | Sätze pro Übung und Tag (Ziel) | /PF5310/, /PF7320/ |
| /LE325/ | Einstellung | Mindestanzahl Sätze für „Tag erfüllt" | /PF5310/, /PF7325/ |
| /LE330/ | Einstellung | Mindestabstand zwischen Sätzen | /PF5320/, /PF7330/ |
| /LE335/ | Einstellung | Verteilte Sätze an Tagestyp | /PF5310/, /PF7335/ |
| /LE340/ | Einstellung | Technik-Check nach Satz abfragen | /PF5360/, /PF7340/ |
| /LE345/ | Einstellung | Senkungsvorschlag bei negativem Technik-Check | /PF5360/, /PF7345/ |
| /LE350/ | Einstellung | Wdh.-Abfrage beim Abhaken | /PF5320/, /PF7350/ |
| /LE410/ | Einstellung | Oberste Sprosse Drücken | /PF5410/, /PF7410/ |
| /LE415/ | Einstellung | Ziehen-Variante | /PF5410/, /PF7415/ |
| /LE420/ | Einstellung | Oberste Sprosse Ziehen | /PF5410/, /PF7420/ |
| /LE425/ | Einstellung | Anzahl Leitern je Bewegung | /PF5410/, /PF7425/ |
| /LE430/ | Einstellung | Reihenfolge Drücken/Ziehen | /PF5410/, /PF7430/ |
| /LE440/ | Einstellung | Pause nach Sprosse 1–(oberste−1) | /PF5420/, /PF7440/ |
| /LE450/ | Einstellung | Pause nach oberster Sprosse | /PF5420/, /PF7450/ |
| /LE455/ | Einstellung | Pausentimer automatisch starten | /PF5420/, /PF7455/ |
| /LE460/ | Einstellung | Reduktion auf restliche Leitern übernehmen | /PF5430/, /PF7460/ |
| /LE510/ | Einstellung | Dauer Dichteblock | /PF5460/, /PF7510/ |
| /LE520/ | Einstellung | Übung je mittlerem Tag | /PF5040/, /PF7520/ |
| /LE525/ | Einstellung | Satzgröße Dichteblock | /PF5460/, /PF7525/ |
| /LE530/ | Einstellung | Wöchentlicher Wechsel Sonntag | /PF5040/, /PF7530/ |
| /LE540/ | Einstellung | Tempo-Variante 3-2 | /PF5490/, /PF7540/ |
| /LE550/ | Einstellung | Signal vor Ende | /PF5470/, /PF6440/, /PF7550/ |
| /LE560/ | Einstellung | Vorwochenvergleich anzeigen | /PF5480/, /PF7560/ |
| /LE610/ | Einstellung | Max. Schock-Einheiten pro Woche | /PF5520/, /PF7610/ |
| /LE620/ | Einstellung | Schock-Übung je schwerem Tag | /PF5040/, /PF5540/, /PF7620/ |
| /LE630/ | Einstellung | Sätze × Wiederholungen | /PF5510/, /PF7630/ |
| /LE635/ | Einstellung | Pause zwischen Schock-Sätzen | /PF5510/, /PF7635/ |
| /LE640/ | Einstellung | Wochen Grundlagenarbeit bis Freischaltung Niedersprung | /PF5530/, /PF7640/ |
| /LE645/ | Einstellung | Niedersprung Stufenhöhe (Hinweis) | /PF5510/, /PF7645/ |
| /LE650/ | Einstellung | Erleichterung explosive Liegestütze | /PF5510/, /PF7650/ |
| /LE710/ | Einstellung | Aktuelle Stufe je Übung | /PF5560/, /PF7710/ |
| /LE720/ | Einstellung | Schwelle „Stufe hoch" vorschlagen | /PF5560/, /PF7720/ |
| /LE730/ | Einstellung | Schwelle „Stufe runter" vorschlagen | /PF5560/, /PF7730/ |
| /LE750/ | Einstellung | Eigene Übungen/Stufen | /PF5580/, /PF7750/ |
| /LE810/ | Einstellung | Deload alle N Wochen | /PF5610/, /PF7810/ |
| /LE820/ | Einstellung | Volumenfaktor in Deload-Woche | /PF5630/, /PF7820/ |
| /LE825/ | Einstellung | Reduzierte Größen | /PF5630/, /PF7825/ |
| /LE830/ | Einstellung | Warnung zwei schwere Tage hintereinander | /PF5670/, /PF7830/ |
| /LE835/ | Einstellung | Warnung > 2 Schock-Einheiten/Woche | /PF5670/, /PF7835/ |
| /LE840/ | Einstellung | Warnung kein Ruhetag | /PF5670/, /PF7840/ |
| /LE845/ | Einstellung | Warnung schwerer Tag/Schock an Fremdtermin-Tag | /PF5670/, /PF7845/ |
| /LE850/ | Einstellung | Warnung bei 0 Wdh. in Reserve | /PF5670/, /PF7850/ |
| /LE855/ | Einstellung | Reserve-Abfrage nach Einheiten | /PF5660/, /PF7855/ |
| /LE860/ | Einstellung | Schwelle Gelenk-Skala für Hinweis | /PF5660/, /PF7860/ |
| /LE865/ | Einstellung | Gelenk-Abfrage-Zeitpunkt | /PF5660/, /PF7865/ |
| /LE870/ | Einstellung | Zeitpunkt Wochenauswertung | /PF5870/, /PF7870/ |
| /LE880/ | Einstellung | Sprache | /PF2150/, /PF7880/ |
| /LE885/ | Einstellung | Design | /PF2040/, /PF6010/, /PF7885/ |
| /LE890/ | Einstellung | Große Tasten-Modus | /PF6030/, /PF7890/ |
| /LE895/ | Einstellung | Händigkeit (Lage der Hauptaktionen) | /PF6040/, /PF7895/ |
| /LE900/ | Einstellung | Farben der Tagestypen | /PF6020/, /PF7900/, /PF8150/ |
| /LE905/ | Einstellung | Hinweistexte Erholung (Protein/Schlaf) anzeigen | /PF7905/ |
| /LE910/ | Einstellung | Exportformat Standard | /PF7910/ |
| /LE915/ | Einstellung | Exportumfang | /PF7915/ |
| /LE920/ | Einstellung | Backup-Erinnerung | /PF2260/, /PF6460/, /PF7920/ |
| /LE925/ | Einstellung | PDF-Wochenexport: Inhalt | /PF7925/ |
| /LE930/ | Einstellung | Alle Daten löschen | /PF6360/, /PF7930/ |
| /LE940/ | Einstellung | Satz-Erinnerungen aktiv | /PF5340/, /PF5370/, /PF7940/ |
| /LE942/ | Einstellung | Zeitfenster für Erinnerungen | /PF5330/, /PF7942/ |
| /LE944/ | Einstellung | Nachtruhe (keine Erinnerungen) | /PF5330/, /PF7944/ |
| /LE946/ | Einstellung | Weitere Ruhezeiten (z. B. Arbeit/Meetings) | /PF5330/, /PF7946/ |
| /LE948/ | Einstellung | Verteilungsstrategie Erinnerungen | /PF5340/, /PF7948/ |
| /LE950/ | Einstellung | Ton | /PF6410/, /PF7950/ |
| /LE952/ | Einstellung | Vibration | /PF6410/, /PF7952/ |
| /LE954/ | Einstellung | Lautstärke Timer-Signal | /PF6410/, /PF7954/ |
| /LE956/ | Einstellung | Morgen-Hinweis Tagesprogramm | /PF6450/, /PF7956/ |
| /LE958/ | Einstellung | Erinnerungen in Deload-Woche | /PF5370/, /PF7958/ |
| /LE960/ | Einstellung | Bildschirm während Timer anlassen | /PF6070/, /PF7960/ |
| /LE962/ | Einstellung | Pausentimer-Ende-Signal | /PF5420/, /PF6440/, /PF7962/ |
| /LE964/ | Einstellung | Schlummerdauer „später" bei Erinnerungen | /PF5350/, /PF7964/ |
| /LE970/ | Einstellung | Flexible Fremdeinheiten aktiv | /PF5760/, /PF7970/ |
| /LE972/ | Einstellung | Aktivitätsarten (Vorlagen) | /PF5710/, /PF7972/ |
| /LE974/ | Einstellung | Belastungsprofil je Aktivitätsart | /PF5710/, /PF6370/, /PF7974/ |
| /LE975/ | Einstellung | Standarddauer je Aktivitätsart | /PF5710/, /PF7975/ |
| /LE976/ | Einstellung | Puffer vor / nach Fremdeinheit (keine Satz-Erinnerungen) | /PF5330/, /PF6370/, /PF7976/ |
| /LE977/ | Einstellung | Skala für Intensität | /PF5720/, /PF7977/ |
| /LE978/ | Einstellung | Nachfrage nach geplanter Einheit („fand statt?") | /PF5750/, /PF7978/ |
| /LE980/ | Einstellung | Hinweis bei Belastungskonflikt mit Tagesprogramm (/LF524/) | /PF5740/, /PF7980/ |
| /LE981/ | Einstellung | Verhalten bei „Heute: Fremdeinheit“ (/LF526/) | /PF5780/, /PF7981/ |
| /LE982/ | Einstellung | Harte Fremdeinheit zählt als „schwerer Tag" für Warnung zwei Tage h … | /PF5670/, /PF7982/ |
| /LE984/ | Einstellung | Fremdeinheit verhindert Status „Ruhetag" ab Intensität | /PF5670/, /PF7984/ |
| /LE985/ | Einstellung | Absenkung des Tagestyps je Aktivitätsart | /PF5710/, /PF5780/, /PF7985/ |
| /LE986/ | Einstellung | Untergrenze Tagestyp bei automatischer Absenkung | /PF5780/, /PF7986/ |
| /LE987/ | Einstellung | Absenkung auch für im Voraus geplante Einheiten | /PF5780/, /PF7987/ |
| /LE988/ | Einstellung | Erholungshinweis bei harter Einheit an Ruhetag/Deload-Woche | /PF5760/, /PF7988/ |
| /LE990/ | Einstellung | Fremdeinheiten in Deload-Woche zählen zur Wochenbelastung | /PF5760/, /PF7990/ |
| /LE991/ | Einstellung | Pause: Deload-Zähler und Niedersprung-Wochen | /PF5810/, /PF7991/ |
| /LE993/ | Einstellung | Wiedereinstieg-Vorschlag nach Pause | /PF5820/, /PF7993/ |
| /LE995/ | Einstellung | Staffelung Wiedereinstieg nach Pausenlänge | /PF5820/, /PF7995/ |
| /LE992/ | Einstellung | Stoppuhr: Bildschirm anlassen | /PF5730/, /PF6070/, /PF7992/ |
| /LE994/ | Einstellung | Strecke erfassen | /PF5730/, /PF7994/ |
| /LE996/ | Einstellung | Fremdeinheiten im PDF-Export der Woche anzeigen | /PF7996/ |
| /LE997/ | Einstellung | Reduzierter Modus: Standardfaktor | /PF5830/, /PF7997/ |
| /LE998/ | Einstellung | Warnungen während Pause | /PF5680/, /PF5810/, /PF7998/ |


---

## 11. Offene Punkte

### 11.1 Status der Lastenheft-Punkte /OP…/

Legende: **erledigt (PH)** = durch eine Entscheidung dieses Pflichtenhefts gelöst · **Auftraggeber** = fachliche Klärung nötig, umgesetzt wird bis dahin der genannte Default · **erledigt (LH)** = im Lastenheft bereits geklärt.

| OP | Thema | Status | Umsetzung / Default bis zur Klärung |
|---|---|---|---|
| /OP010/ | Mindest-/Ziel-Android, Tablets, Querformat | erledigt (PH) | minSdk 26, targetSdk 36; Hochformat optimiert, Querformat/Tablet unterstützt (/PF2020/, /PF2030/) |
| /OP020/ | Berechtigungen, Verhalten bei Ablehnung | erledigt (PH) | /PF2220/, /PF2310/–/PF2330/ |
| /OP030/ | Akku-Optimierung, Doze, Hersteller | erledigt (PH) | Exakte Alarme + einmalige Akku-Ausnahme-Anfrage + Diagnose (/PF2410/–/PF2440/) |
| /OP040/ | Genaue Boxzeiten, Puffer | **Auftraggeber** | 19:00–20:30, Puffer 120 Min (/PF7130/, /PF7140/) |
| /OP050/ | Zeitfenster Werktag/Wochenende | **Auftraggeber** | 4 Fenster für alle Tage gleich (Modus SAME); Werktag/Wochenende-Trennung technisch vorhanden (/PF7942/) |
| /OP060/ | Wochen bis Niedersprung | **Auftraggeber** | 6 Wochen; Grundlagenwoche = gezählte Woche mit ≥ 1 erledigtem Block/Satz (/PF5530/) |
| /OP070/ | Drei oder mehr schwere Tage vs. Schock-Grenze | **Auftraggeber** | Schock bleibt geplant, nur Warnung (/PF5520/) |
| /OP080/ | Wochenauswertung Fr–So, Zeitpunkt | **Auftraggeber** | Gesamtauswertung So 20:00 über 7 Tage + Zwischenauswertung am Ruhetag (/PF5870/) |
| /OP090/ | Progressionsschwellen, Leiterpausen | **Auftraggeber** | Stufe hoch ab Max 15, runter unter 5; Pause 3 + 3 s je Sprosse, oberste 35 s (/PF5560/, /PF5420/) |
| /OP100/ | Kniebeugen-Anteil, BSS als Beinvolumen | **Auftraggeber** | Kniebeugen aus; BSS im Dichteblock wird **nicht** mit GtG-Beinvolumen verrechnet (getrennte Auswertung) |
| /OP110/ | Sonntags-Dichteblock: Startübung, Klimmzüge | **Auftraggeber** | Start mit Liegestützen; Ziehen nutzt die aktuelle Stufe von `pull` (Rudern oder Klimmzüge) (/PF5040/) |
| /OP120/ | Verpasste Tage | **Auftraggeber** | Auslassen, nichts verschieben/nachholen; Zähler laufen weiter (/PF5840/) |
| /OP130/ | Klimmzugstange vorhanden? | **Auftraggeber** | Frage in der Ersteinrichtung; ohne Antwort Klimmzüge (Lastenheft-Default /LE415/) |
| /OP140/ | PDF-Export Format/Umfang | **Auftraggeber** | A4 hoch, eine Seite je Tag, leer zum Ausfüllen; Option „mit Werten" (/PF7925/; Umsetzung M8) |
| /OP150/ | CSV-Struktur, Importregeln | erledigt (PH) | /PF4530/–/PF4550/ |
| /OP160/ | Wearables/Smartwatch | **Auftraggeber** | Nicht in v1. Hinweis: Android spiegelt Benachrichtigungen (inkl. Aktion „Erledigt") ohne Zusatzaufwand auf eine gekoppelte Wear-OS-Uhr. |
| /OP170/ | Englische Übersetzung | **Auftraggeber** | Ressourcen vorbereitet (/PF2150/); Übersetzung M8 |
| /OP180/ | Datenschutzhinweis/Haftungsausschluss | **Auftraggeber** | Vorschlagstext Anhang D, Anzeige in Ersteinrichtung und Hilfe (/PF6340/) |
| /OP190/ | Widget-Umfang, Abhaken im Widget | erledigt (PH) | Machbar mit Glance inkl. Abhaken (/PF2510/), Umsetzung M8 |
| /OP200/ | Verteilung | Empfehlung (PH), **Auftraggeber bestätigt** | Sideload einer signierten APK (/PF2610/) |
| /OP210/ | Aktivitätsarten | teilweise erledigt (LH) | Offen: Standard-Belastungsprofile und weitere Sportarten – Default /PF5710/ |
| /OP220/ | Absenkung: Stufenzahl je Sportart | teilweise erledigt (LH) | Default 1 Stufe, Wandern/Spazieren 0 (/PF7985/) |
| /OP230/ | Health Connect | erledigt (LH) | entfällt |
| /OP240/ | Belastungsgrenze | erledigt (LH) | keine Grenze (/PF5760/) |
| /OP250/ | Wegfallende Inhalte | erledigt (LH) | entfallen ersatzlos (/PF5800/); kein Mindestwert für Schock-Einheiten |
| /OP260/ | Pausenmodus-Defaults | **Auftraggeber** | Staffelung ≤ 3 / 4–10 / > 10 Tage → 100 % / 75 % / 50 % + Max-Test, jeweils 7 Tage; Zähler pausieren; Woche zählt nicht bei ≥ 4 Pausentagen (/PF5820/, /PF5010/) |
| /OP270/ | Anhebung: Stufen, Obergrenze, Dichteblock-Übung | teilweise erledigt (LH) | 1 Stufe, max. mittel; Dichteblock-Übung = am längsten nicht im Dichteblock trainierte aus BSS/Liegestütze/Rudern, vor Start änderbar (/PF5040/, /PF5790/) |

### 11.2 Neue Punkte aus dem Pflichtenheft (fachliche Annahmen zur Bestätigung)

| OP | Annahme (fachlich) | Default | Fundstelle |
|---|---|---|---|
| /OP300/ | Deload und reduzierter Modus gleichzeitig | kleinerer Faktor gilt (keine Multiplikation) | /PF5630/ |
| /OP310/ | Mehrere Fremdeinheiten am selben Tag | stärkste Absenkung gilt, keine Addition | /PF5780/ |
| /OP320/ | Absage eines Termins an einem Ruhetag | keine Anhebung | /PF5790/ |
| /OP330/ | BSS-Sätze bei Deload / reduziertem Modus | Deload: unverändert (nicht in /LE825/); reduzierter Modus: reduziert | /PF5630/ |
| /OP340/ | Zusätzliche Aktivitätsart „Boxen (Zusatzeinheit)" (Abweichung von /LE972/) | wird mitgeliefert | /PF5710/ |
| /OP350/ | „mittel–hoch" in Belastungsprofilen | Profil „mittel", Intensität „hart" hebt auf „hoch" | /PF5710/, /PF5720/ |
| /OP360/ | Exakte Tagestypfarben | Werte aus `make_plan.py` übernehmen | /PF6020/ |
| /OP370/ | Fremdeinheit ohne Uhrzeit (Schnellaktion) | sperrt keine Erinnerungen, bis Uhrzeit nachgetragen | /PF5330/, /PF6470/ |
| /OP380/ | Automatische Anpassungen für vergangene Tage | nie; nur heute und Zukunft | /PF5770/ |
| /OP390/ | Ungeklärte geplante Fremdeinheit (keine Antwort auf Nachfrage) | gilt als stattgefunden | /PF5750/ |

Technische Entscheidungen, denen der Auftraggeber widersprechen kann, sind im Text mit „**Entscheidung:**" markiert; die wichtigsten: Kotlin + Compose + MVVM/UDF, Room als einziger Speicher (auch für Einstellungen), AlarmManager mit exakten Alarmen für Erinnerungen, Vordergrunddienst `specialUse` für Timer, Hilt, minSdk 26/targetSdk 36, keine Internet-Berechtigung, kein Android-Cloud-Backup, Sideload-Verteilung.

---

## 12. Anhang

### Anhang A – Glossar-Ergänzungen

| Begriff | Erklärung |
|---|---|
| Effektiver Tagestyp | Tagestyp nach Anwendung von Pause, manueller Anpassung, Absenkung und Anhebung (/PF5110/). |
| Geplanter Tagestyp | Tagestyp laut gültiger Wochenplan-Vorlage. |
| Programmwoche / gezählte Woche | Wochenindex seit Programmstart; gezählt = nicht überwiegend pausiert (/PF5010/). |
| Grundlagenwoche | Gezählte, vergangene Woche mit mindestens einem erledigten Training (Freischaltung Niedersprung). |
| Volumenfaktor | Faktor auf Satzanzahl, Leitern, Dichteblock-Dauer, Schock- und BSS-Sätze (Deload, reduzierter Modus). |
| Next-Alarm-Prinzip | Je Ereignistyp ist immer nur der nächste Alarm gestellt; nach jedem Ereignis wird neu berechnet. |
| Reconcile-Pipeline | Feste Folge von Neuberechnungen nach jeder Datenänderung (/PF3050/). |
| Exakter Alarm | Android-Alarm, der auch im Energiesparzustand pünktlich auslöst. |
| Vordergrunddienst | Android-Dienst mit dauerhafter Benachrichtigung, der während eines laufenden Timers aktiv bleibt. |
| Sideload | Installation einer APK-Datei ohne App-Store. |
| UUID | Weltweit eindeutige Kennung eines Datensatzes, bleibt über Export/Import gleich. |
| Formatversion | Versionsnummer des Exportformats; ältere Versionen bleiben importierbar. |
| Sperrintervall | Zeitspanne ohne Satz-Erinnerungen (Fremdtermin bzw. Fremdeinheit mit Puffern). |

### Anhang B – Beispieldatensätze (JSON-Export, gekürzt)

```json
{
  "format": "trainingsplan-app-export",
  "formatVersion": 1,
  "schemaVersion": 1,
  "appVersion": "1.0.0",
  "exportedAt": "2026-11-16T19:05:12Z",
  "zoneId": "Europe/Berlin",
  "scope": "FULL",
  "range": null,
  "settings": {
    "setSize.percent": 50,
    "setSize.rounding": "FLOOR",
    "gtg.targetSets": 8,
    "gtg.minGapMin": 15,
    "activities.todayLowering": "AUTO",
    "appointments.cancelRaise.mode": "AUTO"
  },
  "tables": {
    "exercise": [
      { "id": "ex-push", "builtinKey": "push", "name": "res:exercise_push", "movement": "PUSH",
        "currentStageId": "st-push-floor", "active": true, "gtgCapable": true, "gtgEnabled": true,
        "densityCapable": true, "setSizeOverride": null, "sortOrder": 10, "isBuiltin": true }
    ],
    "max_test": [
      { "id": "6f1c2a9e-4b7d-4e1a-9a51-2f0d3c8b7e11", "exerciseId": "ex-push", "stageId": "st-push-floor",
        "date": "2026-11-16", "performedAt": 1763298000000, "zoneId": "Europe/Berlin",
        "cleanReps": 15, "percentUsed": 50, "roundingUsed": "FLOOR", "computedSetSize": 7,
        "reason": "MANUAL", "inputMode": "COUNTER", "requestId": null }
    ],
    "gtg_set": [
      { "id": "0b8e7f5c-1d2a-4c3b-8e9f-a1b2c3d4e5f6", "date": "2026-11-16", "performedAt": 1763276400000,
        "zoneId": "Europe/Berlin", "exerciseId": "ex-push", "stageId": "st-push-floor",
        "plannedReps": 7, "actualReps": 7, "belowMinGap": false,
        "tcSlow": null, "tcHipSag": null, "tcBreathHold": null, "rir": null, "source": "NOTIFICATION" }
    ],
    "activity_entry": [
      { "id": "9d3e1b2a-7c6f-4a5e-b4d3-c2b1a0f9e8d7", "templateId": "act-cycling", "date": "2026-11-16",
        "startAt": null, "zoneId": "Europe/Berlin", "durationMin": 60, "intensity": "HARD", "effort": null,
        "distanceM": null, "note": null, "status": "DONE", "source": "QUICK_ACTION", "followupState": "NONE" }
    ],
    "day_adjustment": [
      { "id": "c4b3a2f1-e0d9-4c8b-a7f6-e5d4c3b2a1f0", "date": "2026-11-16", "originalType": "HEAVY",
        "newType": "MEDIUM", "cause": "AUTO_ACTIVITY", "triggerRef": "9d3e1b2a-7c6f-4a5e-b4d3-c2b1a0f9e8d7",
        "swapGroupId": null, "mode": "APPLIED", "undone": false, "undoneAt": null, "superseded": false,
        "createdAt": 1763280000000 }
    ]
  }
}
```

Beispiel CSV (Langformat, Auszug):

```
# trainingsplan-app-csv;formatVersion=1
typ;id;eltern_id;datum;uhrzeit;zeitzone;uebung;stufe;bewegung;leiter_nr;sprosse;satz_nr;seite;wdh_geplant;wdh_ist;zaehlt;dauer_s;satzgroesse;reserve;tagestyp;deload;aktivitaet;intensitaet;anstrengung;strecke_km;status;notiz
TAG;;;2026-11-16;;Europe/Berlin;;;;;;;;;;;;;;MEDIUM;0;;;;;;"Rad am Morgen, Beine schwer"
SATZ_VERTEILT;0b8e7f5c-…;;2026-11-16;07:40:00;Europe/Berlin;Liegestütze;Boden;PUSH;;;1;;7;7;1;;7;;;;;;;;;
FREMDEINHEIT;9d3e1b2a-…;;2026-11-16;;Europe/Berlin;;;;;;;;;;;3600;;;;;Radfahren;HARD;;;DONE;
```

### Anhang C – Benachrichtigungs- und Bannertexte (deutsch)

| Anlass | Titel | Text | Aktionen |
|---|---|---|---|
| Satz-Erinnerung | „Liegestütze – 7 Wdh." | „Satz 4 von 8 · Stufe Boden. Sauber bleiben – aufhören, bevor es schwer wird." | Erledigt · Später (30 Min) · Heute auslassen |
| Erster Satz des Tages | „Rudern – 5 Wdh." | „Faustregel: Könntest du den Satz in 15 Minuten gleich gut wiederholen? Wenn nicht: zu viel." | wie oben |
| Bestätigung nach „Erledigt" | „Gezählt: Liegestütze 4/8" | bei < Mindestabstand: „Gezählt – weniger als 15 Min seit dem letzten Satz. Lieber kurz warten." | – |
| Technik-Check | „Kurzer Technik-Check" | „Letzte Wiederholung langsam, Hüfte durchgehangen oder Luft angehalten?" | Technik ok · Auffällig |
| Laufender Timer | „Dichteblock · BSS" | „Noch 11:42 · 6 Sätze" | Pause · Stopp |
| Pausenende | „Pause vorbei" | „Weiter mit Sprosse 3 · Drücken" | – |
| Dichteblock Vorwarnung | „Noch 1 Minute" | „Dichteblock endet gleich." | – |
| Dichteblock Ende | „Dichteblock fertig" | „14 gültige Sätze – Vorwoche 12." | Ansehen |
| Morgen-Hinweis | „Heute: SCHWER" | „Schock (Jumpsquats), Leitern, Split Squats · 8 Sätze je Übung über den Tag." | Öffnen |
| Morgen-Hinweis Ruhetag | „Heute: RUHETAG" | „Erholung. Genug essen, Protein über den Tag verteilt, gut schlafen." | – |
| Fremdtermin-Tag | (Karte in Heute) | „Boxen heute 19:00 – Sätze tagsüber erledigen, Schultern und Arme für den Abend schonen." | – |
| Max-Test offen | „Max-Test offen" | „Nach der Deload-Woche: Liegestütze und Rudern neu testen." | Jetzt testen · Später |
| Wochenauswertung | „Deine Woche" | „6 von 7 Tagen erledigt · Dichteblock +2 Sätze. Wie fühlen sich Ellbogen, Brust und Schultern an?" | Auswertung öffnen |
| Fremdeinheit-Nachfrage | „Hat Schwimmen stattgefunden?" | „Geplant 18:00, 45 Min." | Ja · Nicht stattgefunden |
| Stoppuhr | „Radfahren läuft" | „00:42:10" | Stopp |
| Backup-Erinnerung | „Zeit für ein Backup" | „Letzte Sicherung vor 34 Tagen." | Jetzt sichern |
| Zuverlässigkeit | „Erinnerungen verspätet" | „Einige Erinnerungen kamen über 5 Minuten zu spät. Einstellungen prüfen?" | Prüfen |
| Banner Absenkung | – | „Tagestyp heute von schwer auf mittel gesenkt wegen Radfahren." | Rückgängig · Details |
| Banner Absenkung zurück | – | „Radfahren hat nicht stattgefunden – Tagestyp wieder schwer." | – |
| Banner Vorschlag | – | „Radfahren heute – Tagestyp auf mittel senken?" | Absenken · Nein |
| Banner Anhebung | – | „Boxen fällt aus – Mittwoch von leicht auf mittel angehoben (Dichteblock: Liegestütze)." | Rückgängig · Übung ändern |
| Banner Pause | – | „Training pausiert seit 12.11. (Krankheit). Keine Erinnerungen, keine Wertung." | Pause beenden |
| Wiedereinstieg | „Willkommen zurück" | „12 Tage Pause. Vorschlag: 7 Tage mit 50 % Volumen und neue Max-Tests." | Übernehmen · Anpassen · Ablehnen |
| Warnung zwei schwere Tage | – | „Sonntag und Montag sind beide schwer. Die Wellen brauchen leichte Tage dazwischen." | Verstanden · Nicht mehr zeigen |
| Warnung Schock | – | „3 Schock-Einheiten diese Woche – empfohlen sind höchstens 2." | Verstanden · Nicht mehr zeigen |
| Warnung kein Ruhetag | – | „Diese Woche hat keinen Ruhetag." | Verstanden · Nicht mehr zeigen |
| Warnung Reserve 0 | – | „Reserve 0 heißt Muskelversagen – die Methode lebt davon, vorher aufzuhören." | Verstanden |
| Belastungshinweis | – | „Harte Radeinheit heute – Split Squats belasten dieselben Muskeln." | Übung ersetzen · Volumen senken · Verschieben |
| Erholungshinweis | – | „Harte Einheit am Ruhetag – denk an die Erholung." | OK |

### Anhang D – Vorschlag Hinweistext Datenschutz/Haftung (/OP180/, vom Auftraggeber freizugeben)

> **Hinweis:** Diese App ist kein Medizinprodukt und ersetzt keine ärztliche oder physiotherapeutische Beratung. Die Selbsteinschätzung dient nur der Trainingssteuerung. Trainiere nie bis zum Muskelversagen und brich bei Schmerzen ab.
> **Datenschutz:** Alle Daten bleiben auf diesem Gerät. Die App hat keinen Internetzugriff, kein Konto, keine Werbung und kein Tracking. Sicherungen erstellst du selbst über „Export".
