# Trainingsplan-App – „Dreckige Methode der Sowjets“

Eine Android-App für Krafttraining **nur mit dem eigenen Körpergewicht zu Hause**. Sie führt durch einen Wochenplan mit
vielen kleinen, sauberen Sätzen über den Tag verteilt (Grease the Groove), dazu Leitern, Dichteblöcke und die
Schockmethode (Plyometrie). Die App ersetzt den ausgedruckten Wochenplan durch Erinnerungen, Zähler, Timer und Protokoll.

Alles läuft **offline**, ohne Konto, ohne Server, ohne Werbung und ohne Tracking. Die Daten bleiben auf dem Handy.

> **Hinweis:** Die App ist ein privates Projekt und kein Medizinprodukt. Die Selbsteinschätzung (Gelenke, Reserve) dient
> nur der Trainingssteuerung. Training auf eigene Verantwortung.

## Was die App kann

- **Wochenplan** mit Tagestypen schwer, mittel, leicht und Ruhe (frei einstellbar), dazu regelmäßige **Deload-Wochen**
  mit halbem Volumen (Standard alle 4 Wochen).
- **Max-Test** je Übung; daraus ergibt sich die Satzgröße (Standard 50 % des Maximums). Nach jeder Deload-Woche fordert die
  App einen neuen Test an.
- **Verteilte Sätze mit Erinnerungen**, die Mindestabstände, Zeitfenster, Ruhezeiten und Fremdtermine beachten.
- **Geführte Einheiten**: Leitern, 15-Minuten-Dichteblock mit Timer und Tempo-Signalen (z. B. 3-2), Schockmethode.
- **Fremdeinheiten** wie Boxen, Schwimmen oder Radfahren: spontan eintragen oder planen. Sie fließen in Erinnerungen und
  Auswertung ein, werden aber nicht inhaltlich geplant.
- **Pausenmodus** für Krankheit oder Urlaub ohne Erinnerungen und ohne negative Wertung. Der Nutzer behält immer die
  Hoheit; die App sperrt nichts.
- **Verlauf und Fortschrittskurven** je Übung (Maximum, Satzgröße, Dichteblock-Sätze, Leiter-Wiederholungen).
- **Eigene Übungen und Stufen**, Startbildschirm-Widget „Heute“ mit „+1“-Taste, App-Verknüpfungen, Fehlerprotokoll.
- Hilfetexte und ein Glossar erklären die Methode in der App.

Was die App bewusst **nicht** ist: Ernährungs- oder Supplement-Tracker, Gerätetraining, Ausdauerprogramm, soziales
Netzwerk, Wearable-App. Wiederholungen werden nicht automatisch erkannt.

## Aufbau

Mehrmodulares Kotlin-Projekt mit Jetpack Compose, Hilt und Room (DB-Schema v1):

| Modul | Inhalt |
|---|---|
| `:app` | Oberfläche (Compose), Navigation, Einstiegspunkt |
| `:core:domain` | Reine Fachlogik ohne Android (Pläne, Sätze, Dichteblöcke, Wellen-Hinweis); enthält die meisten Tests |
| `:core:data` | Room-Datenbank, Daos, Repositories, Sicherung vor Migration |
| `:core:platform` | Android-Teile: Erinnerungen, Timer-Dienst, Widget, Signale, Fehlerprotokoll |
| `build-logic/` | Gemeinsame Gradle-Konventionen |

## Bauen und testen

Voraussetzungen: JDK 17 und das Android SDK (compileSdk 35, minSdk 26). Der Gradle-Wrapper liegt bei.

```powershell
$env:JAVA_HOME  = 'C:\Pfad\zu\jdk-17'
$env:ANDROID_HOME = 'C:\Pfad\zu\Android\Sdk'
.\gradlew.bat test assembleDebug
```

Die Debug-APK liegt danach unter `app\build\outputs\apk\debug\app-debug.apk`. Das Skript `check.ps1` macht dasselbe und
setzt die Pfade, falls die Umgebungsvariablen fehlen (Pfade im Skript anpassen).

Ein signierter Release-Build ist vorbereitet: Er braucht eine eigene `keystore.properties` im Projektstamm (nicht im
Repository, siehe `.gitignore`). Ohne diese Datei entsteht eine unsignierte APK.

## Dokumentation

Das Projekt wurde nach Lasten- und Pflichtenheft gebaut; beides liegt bei und ist die beste Einführung:

- [`Lastenheft.md`](Lastenheft.md): Was die App leisten soll (Anforderungen mit IDs wie `/LF406/`)
- [`Pflichtenheft.md`](Pflichtenheft.md): Architektur, Datenbank-Schema und Fachlogik (IDs wie `/PF5690/`)
- [`BAU-STATUS.md`](BAU-STATUS.md): Stand je Meilenstein, Tests und bewusste Abweichungen
- `*_backup.md`: ältere Stände der Dokumente

Der aktuelle Stand ist Version `0.8.0-m8` mit rund 277 grünen Tests; die App wurde bisher nicht auf einem breiten
Gerätespektrum erprobt.

## Lizenz

Noch keine Lizenz festgelegt. Bis dahin gilt: Ansehen ist erlaubt, Weiterverwenden nur nach Rückfrage beim Autor.
