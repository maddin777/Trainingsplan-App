# Lastenheft – Trainingsplan-App „Dreckige Methode der Sowjets"

| Feld | Inhalt |
|---|---|
| Dokument | Lastenheft (Anforderungen des Auftraggebers – WAS, nicht WIE) |
| Produkt | Android-App zur Umsetzung eines Körpergewichts-Trainingsplans zu Hause |
| Auftraggeber / Nutzer | Martin (Einzelnutzer) |
| Version / Stand | 1.3 / 14.11.2026 (v1.1: flexible Fremdeinheiten; v1.2: Tagestyp-Absenkung, Pausenmodus; v1.3: Anhebung bei Absage, kein Health-Connect-Import) |
| Quelle der Wahrheit | Wochenplan-Generator `make_plan.py` (erzeugt `Trainingsplan_Woche.pdf`) sowie das zugrunde liegende Video zur „dreckigen Methode der Sowjets" |
| Folgedokument | Pflichtenheft (technische Umsetzung, Plattform- und Architekturentscheidungen) |

**Prioritäten:** **Muss** = zwingend für die erste nutzbare Version · **Soll** = wichtig, kann in eine Folgeversion rutschen · **Wunsch** = wünschenswert, optional.

**Kennzeichnung der Herkunft (Kapitel 7):** **Video** = Regel/Wert stammt aus dem Video bzw. dem daraus abgeleiteten Wochenplan (`make_plan.py`); **eigene Ergänzung** = vom Auftraggeber bzw. Verfasser hinzugefügt (Komfort, Sicherheit, Anpassung an Martins Alltag).

**ID-Schema:** /LZ…/ Zielbestimmung · /LF…/ Produktfunktionen · /LD…/ Produktdaten · /LQ…/ Qualität/Leistung · /LB…/ Bedienoberfläche · /LE…/ Einstellungen · /OP…/ Offene Punkte.

---

## 1. Zielbestimmung

Die App soll Martin durch seinen wöchentlichen Kraft-Trainingsplan nach der „dreckigen Methode der Sowjets" führen: viele saubere, über den Tag verteilte Sätze ohne Muskelversagen (Grease the Groove), Leitern, Dichteblöcke, Wellen-Periodisierung (schwer/mittel/leicht/Ruhe) und Schockmethode (Plyometrie) – ausschließlich mit dem eigenen Körpergewicht zu Hause. Sie ersetzt den ausgedruckten Wochenplan als Erinnerungs-, Zähl- und Protokollwerkzeug, ohne das Ausdrucken unmöglich zu machen.

### 1.1 Musskriterien

| ID | Kriterium | Priorität |
|---|---|---|
| /LZ010/ | Die App bildet einen konfigurierbaren Wochenplan mit den Tagestypen schwer, mittel, leicht und Ruhe ab; Standard ist der aktuelle Plan (Mo schwer, Di mittel, Mi leicht, Do Ruhe, Fr leicht, Sa schwer, So mittel). | Muss |
| /LZ020/ | Die App ermittelt per Max-Test je Übung die Satzgröße (Standard 50 % des Max) und fordert den Max-Test nach jeder Deload-Woche erneut an. | Muss |
| /LZ030/ | Die App erinnert an über den Tag verteilte Sätze (Grease the Groove) unter Beachtung von Mindestabständen, Zeitfenstern, Ruhezeiten und Fremdterminen (Boxen). | Muss |
| /LZ040/ | Die App führt durch Leitern, Dichteblock und Schockmethode mit Timer, Zähler und Abhaken. | Muss |
| /LZ050/ | Die App protokolliert alle Einheiten lokal, zeigt Verlauf und Fortschritt und funktioniert vollständig offline ohne Benutzerkonto. | Muss |
| /LZ060/ | Die App plant alle N Wochen (Standard 4) eine Deload-Woche mit halbem Volumen ein. | Muss |
| /LZ070/ | Grafische Fortschrittskurven (Max, Satzgröße, Dichteblock-Sätze, Leiter-Wiederholungen) jeweils per Übung. | Muss |
| /LZ080/ | Alle in Kapitel 7 genannten Werte sind vom Nutzer einstellbar. | Muss |
| /LZ090/ | Der Nutzer kann **flexible Fremdeinheiten** (z. B. Schwimmen, Radfahren, Laufen) ohne festen Rhythmus jederzeit spontan eintragen oder im Voraus einplanen; die App berücksichtigt sie bei Erinnerungen, Belastungswarnungen und Auswertung (Kap. 3.14). | Muss |
| /LZ100/ | Der Nutzer behält die **Hoheit über sein Training**: Die App setzt keine harten Grenzen und sperrt nichts. Tagestyp, Volumen und Pausen kann er jederzeit selbst ändern (z. B. bei Krankheit); Hinweise und Warnungen sind rein informativ. | Muss |

### 1.2 Wunschkriterien

| ID | Kriterium | Priorität |
|---|---|---|
| /LZ130/ | Startbildschirm-Widget mit dem heutigen Tagestyp und offenen Sätzen. | Wunsch |

### 1.3 Abgrenzungskriterien

| ID | Die App ist ausdrücklich **nicht** … |
|---|---|
| /LZ210/ | … ein Ernährungs- oder Supplement-Tracker. Hinweise zu Protein und Schlaf erscheinen nur als statische Hinweistexte. Es gibt keine Produkt- oder Supplement-Empfehlungen; in der Quelle beworbene Produkte werden nicht aufgenommen. |
| /LZ220/ | … ein Trainingsplaner für Geräte oder Zusatzgewichte. Es wird nur mit Körpergewicht und Haushaltsgegenständen (Tisch, Stuhl, Sofa, Wand, Stufe) trainiert. |
| /LZ230/ | … ein Ausdauer- oder Konditionsprogramm. Die Schockmethode ist ausdrücklich kein Konditionstraining. |
| /LZ240/ | … ein Box-Trainingsplaner. Boxen sowie flexible Fremdeinheiten (Schwimmen, Radfahren usw.) werden nur als Fremdbelastung berücksichtigt und nicht inhaltlich geplant. |
| /LZ250/ | … ein soziales Netzwerk oder Cloud-Dienst. Es gibt kein Konto, keine Synchronisation über Server, kein Teilen in sozialen Medien, keine Werbung und kein Tracking. |
| /LZ260/ | … ein Medizinprodukt. Die Selbsteinschätzung (Gelenke, Reserve) dient nur der Trainingssteuerung und stellt keine Diagnose. |
| /LZ270/ | … eine Wearable- oder Sensor-App. Wiederholungen werden nicht automatisch erkannt (siehe /OP160/ für spätere Ideen). |

---

## 2. Produkteinsatz

### 2.1 Anwendungsbereich
Privates Krafttraining zu Hause, verteilt über den Tag (z. B. nach dem Aufstehen, vor dem Mittag, am Nachmittag, vor dem Duschen) sowie in kurzen fokussierten Einheiten (Leitern, 15-Minuten-Dichteblock, 5 Minuten Schockmethode).

### 2.2 Zielgruppe
- **Primär:** Martin, ein einzelner erwachsener Nutzer, der Mittwoch- und Freitagabend boxt und zusätzlich mit Körpergewicht Kraft aufbauen will.
- **Sekundär (nicht im Fokus):** andere Personen mit demselben Trainingsansatz. Die App muss deshalb nicht mehrbenutzerfähig sein, aber alle Martin-spezifischen Werte (Boxtermine, Tagesbelegung) sollen als Einstellungen und nicht fest im Produkt hinterlegt sein.
- **Vorkenntnisse:** keine technischen Kenntnisse vorausgesetzt. Grundbegriffe der Methode erklärt die App (Glossar, Hilfetexte).

### 2.3 Betriebsbedingungen
| ID | Rahmenbedingung |
|---|---|
| /LZ310/ | Android-Smartphone, Einsatz im Alltag mehrmals täglich, oft einhändig und mit kurzen Interaktionen (unter 10 Sekunden je Satz-Abhaken). |
| /LZ320/ | Einsatz auf dem Boden liegend oder mit verschwitzten Händen: große Bedienelemente, gut ablesbar aus ca. 1–2 m (Timer). |
| /LZ330/ | Dauerhaft offline nutzbar; keine Internetverbindung erforderlich. |
| /LZ340/ | Erinnerungen müssen auch bei geschlossener App und nach Neustart des Geräts zuverlässig eintreffen (technische Details siehe Offene Punkte). |
| /LZ350/ | Betrieb ohne Wartung durch Dritte; Datensicherung liegt in der Hand des Nutzers (Export/Backup). |

---

## 3. Produktfunktionen

### 3.1 Wochenplan und Tagestypen

| ID | Anforderung | Priorität |
|---|---|---|
| /LF010/ | Die App verwaltet einen Wochenplan, in dem jedem Wochentag genau ein Tagestyp zugeordnet ist: **schwer**, **mittel**, **leicht** oder **Ruhe**. | Muss |
| /LF020/ | Standardbelegung: Mo schwer, Di mittel, Mi leicht, Do Ruhe, Fr leicht, Sa schwer, So mittel. | Muss |
| /LF030/ | Der Nutzer kann die Belegung jedes Wochentags ändern (/LE010/–/LE070/). Änderungen gelten ab der laufenden oder ab der nächsten Woche (Auswahl beim Speichern). | Muss |
| /LF040/ | **Inhalt schwerer Tag** in fester Reihenfolge: (1) verteilte Sätze über den Tag, (2) **Schockmethode zuerst** in der Einheit (ca. 5 Minuten, frisch), (3) **Leitern** Drücken und Ziehen mit der schwierigsten sauberen Progression, (4) Abschluss **Bulgarian Split Squats** (Vorschlag 3 Sätze je Bein, 1–3 Wdh. in Reserve, getrennt abzuhaken für links und rechts). | Muss |
| /LF050/ | **Inhalt mittlerer Tag:** verteilte Sätze über den Tag plus ein **15-Minuten-Dichteblock** mit einer gewählten Übung. | Muss |
| /LF060/ | **Inhalt leichter Tag:** ausschließlich die über den Tag verteilten Sätze, dazu ein Technik-Check (/LF300/). | Muss |
| /LF070/ | **Inhalt Ruhetag:** kein Training, keine Satz-Erinnerungen; stattdessen Erholungshinweise (/LF500/) und eine Auswertung der bisherigen Woche inklusive Selbsteinschätzung (/LF432/, /LF474/). | Muss |
| /LF080/ | Die Schock-Übung ist je schwerem Tag festgelegt; Standard: Montag **Jumpsquats**, Samstag **explosive Liegestütze** (/LE620/). | Muss |
| /LF090/ | Die Dichteblock-Übung ist je mittlerem Tag festgelegt; Standard: Dienstag **Bulgarian Split Squats** (5 je Bein pro Satz), Sonntag **Liegestütze oder Rudern im wöchentlichen Wechsel** (/LE520/, /LE530/). | Muss |
| /LF100/ | Die Tagesansicht zeigt beim Öffnen sofort Tagestyp (farblich), heutige Blöcke in der richtigen Reihenfolge und den Erledigungsstand. | Muss |
| /LF110/ | Der Nutzer kann einen Tag ad hoc tauschen oder verschieben (z. B. schwerer Tag auf morgen), wobei die Warnregeln (/LF440/–/LF460/) sofort neu geprüft werden. | Soll |

### 3.2 Feste Fremdtermine (Boxen)

*Wiederkehrende Termine mit festem Rhythmus. Unregelmäßige Einheiten ohne festen Rhythmus: siehe Kapitel 3.14.*

| ID | Anforderung | Priorität |
|---|---|---|
| /LF120/ | Der Nutzer kann wiederkehrende Fremdtermine anlegen (Name, Wochentage, Beginn, Ende). Standard: **Boxen Mi und Fr abends** (Uhrzeit einstellbar, /LE110/–/LE130/). | Muss |
| /LF130/ | Vor jedem Fremdtermin gilt eine einstellbare **Pufferzeit**, in der keine Satz-Erinnerungen ausgelöst werden (Standard 2 h, /LE140/); während des Termins ebenfalls nicht. | Muss |
| /LF140/ | An Tagen mit Fremdtermin zeigt die App den Hinweis, die Sätze tagsüber zu erledigen und Schultern und Arme für den Abend zu schonen. | Muss |
| /LF150/ | Die App warnt, wenn ein schwerer Tag oder eine Schock-Einheit auf einen Tag mit Fremdtermin gelegt wird (abschaltbar, /LE845/). | Soll |
| /LF160/ | Einzelne Fremdtermine können für ein bestimmtes Datum ausgesetzt oder verschoben werden (z. B. Training fällt aus). | Soll |
| /LF162/ | **Anhebung bei Absage eines festen Fremdtermins:** Wird ein fester Fremdtermin (z. B. Boxen) für ein Datum ausgesetzt oder abgesagt (/LF160/), **hebt die App den Tagestyp dieses Tages automatisch an** (Standard: eine Stufe, höchstens bis „mittel“; z. B. Mittwoch von leicht auf mittel) und passt das Tagesprogramm an. Änderung wird als Banner mit „Rückgängig“ angezeigt und bei Wiedereinsetzen des Termins zurückgenommen. Steht für den Tag bereits eine flexible Fremdeinheit an, entfällt die Anhebung. Einstellbar (/LE175/–/LE177/). | Muss |

### 3.3 Max-Test und Satzgröße

| ID | Anforderung | Priorität |
|---|---|---|
| /LF170/ | Für jede Übung mit verteilten Sätzen (Liegestütze, Rudern/Klimmzüge, Kniebeugen) und für die Dichteblock-Übungen führt die App einen **Max-Test** durch: maximale Anzahl **sauberer** Wiederholungen in der aktuell gewählten Progressionsstufe. | Muss |
| /LF180/ | Die **Satzgröße** wird automatisch berechnet als Max × Prozentsatz (Standard **50 %**, /LE210/), mit einstellbarer Rundung (/LE220/) und mindestens 1 Wiederholung. | Muss |
| /LF190/ | Der Nutzer kann die berechnete Satzgröße je Übung manuell überschreiben; die Überschreibung ist sichtbar markiert und kann zurückgesetzt werden. | Muss |
| /LF200/ | Nach jeder Deload-Woche fordert die App den Max-Test **je Übung** erneut an und berechnet die Satzgröße neu. Bis der Test erfolgt ist, gilt die bisherige Satzgröße, der offene Test wird jedoch deutlich angezeigt. | Muss |
| /LF210/ | Ein Max-Test kann jederzeit manuell gestartet werden. Wechselt die Progressionsstufe einer Übung, schlägt die App einen neuen Max-Test vor. | Soll |
| /LF220/ | Der Max-Test erinnert an die Regel „nur saubere Wiederholungen zählen" und erlaubt die Eingabe per Zähler (Tippen je Wiederholung) oder als Zahl. | Muss |

### 3.4 Verteilte Sätze (Grease the Groove)

| ID | Anforderung | Priorität |
|---|---|---|
| /LF230/ | An **schweren, mittleren und leichten** Tagen plant die App je Übung **5–8 Sätze** (Standard 8 als Ziel, mindestens 5) über den Tag verteilt. An Ruhetagen gibt es keine verteilten Sätze. | Muss |
| /LF240/ | Übungen: **Liegestütze**, **Rudern/Klimmzüge**, optional **Kniebeugen** (je Übung ein-/ausschaltbar, /LE310/). | Muss |
| /LF250/ | Jeder Satz wird einzeln **abgehakt** (ein Tipp); optional mit tatsächlicher Wiederholungszahl, falls abweichend von der Satzgröße. Ein Abhaken ist rückgängig zu machen. | Muss |
| /LF260/ | Zwischen zwei Sätzen derselben Übung gilt ein **Mindestabstand von 15 Minuten** (einstellbar, /LE330/). Wird früher abgehakt, weist die App darauf hin, zählt den Satz aber (keine Bevormundung). | Muss |
| /LF270/ | **Erinnerungen** für verteilte Sätze werden nur innerhalb der eingestellten **Zeitfenster** (Standard: nach dem Aufstehen, vor dem Mittag, Nachmittag, vor dem Duschen/Abend) und **außerhalb von Ruhezeiten** sowie außerhalb von Fremdtermin-Puffern ausgelöst. | Muss |
| /LF280/ | Die Erinnerung bietet direkt die Aktionen „erledigt", „später" (Schlummern, /LE964/) und „heute auslassen". | Soll |
| /LF290/ | Sind alle Sätze einer Übung erledigt, entfallen weitere Erinnerungen für diese Übung am selben Tag. | Muss |
| /LF300/ | **Technik-Check** nach einem Satz (optional, /LE340/): Abfrage, ob die letzte Wiederholung langsam war, die Hüfte durchhing oder Luft angehalten bzw. gepresst wurde. Wird eine Frage bejaht, schlägt die App vor, die Satzgröße um 1–2 Wiederholungen zu senken. | Soll |
| /LF310/ | Hinweis auf die Faustregel: „Könntest du den Satz 15 Minuten später in gleicher Qualität wiederholen? Wenn nicht: übertrieben." Jeder Satz endet mit dem Gefühl, dass noch mehr gegangen wäre. | Muss |

### 3.5 Leitern (schwerer Tag)

| ID | Anforderung | Priorität |
|---|---|---|
| /LF320/ | Eine **Leiter** besteht aus aufsteigenden Sprossen 1, 2, 3 … bis zur obersten Sprosse (z. B. 1+2+3+4+5 = 15 Wdh.). Die App führt Sprosse für Sprosse durch und zählt Wiederholungen je Leiter und gesamt. | Muss |
| /LF330/ | **Oberste Sprosse** einstellbar: Drücken 1–5 (Standard 5); Ziehen abhängig von der Variante: Klimmzüge 1–3 (Standard 3), umgekehrtes Rudern 1–5 (Standard 5). | Muss |
| /LF340/ | **Anzahl Leitern** einstellbar 3–5 (Standard 5) je Bewegung. Drücken und Ziehen können abwechselnd oder nacheinander ausgeführt werden (/LE430/). | Muss |
| /LF345/ | **Pausentimer** zwischen den Sprossen, wachsend mit der Sprosse: nach niedrigen Sprossen nur wenige tiefe Atemzüge, nach der obersten Sprosse ca. 30–40 Sekunden (Werte einstellbar, /LE440/–/LE450/). Ende der Pause per Ton/Vibration. | Muss |
| /LF350/ | Aktion **„oberste Sprosse reduzieren"** jederzeit während einer Leiter: Bricht die Technik (z. B. der 5er wird unsauber), endet die Leiter ab sofort eine Sprosse tiefer (z. B. bis 4); die Reduktion kann für die restlichen Leitern der Einheit übernommen werden. | Muss |
| /LF355/ | Die Leiter-Einheit wird mit allen tatsächlich geschafften Sprossen gespeichert; die Vorwochenleistung wird zum Vergleich angezeigt. | Muss |

### 3.6 Dichteblock (mittlerer Tag)

| ID | Anforderung | Priorität |
|---|---|---|
| /LF360/ | **15-Minuten-Timer** (einstellbar, /LE510/) mit Start, Pause, Abbruch; gut lesbare Restzeit und akustisches/haptisches Signal am Ende. | Muss |
| /LF362/ | **Feste Satzgröße** je Dichteblock (aus Max-Test oder manuell); Pausen zwischen den Sätzen frei („so lang wie nötig"). | Muss |
| /LF364/ | **Tipp-Zähler:** Ein großer Bereich, ein Tipp = ein abgeschlossener Satz. Laufende Satzanzahl groß angezeigt. | Muss |
| /LF366/ | Ein Satz kann nachträglich als **„zählt nicht"** markiert werden (verkürzter Bewegungsumfang); er wird dann von der Zählung abgezogen, bleibt aber im Protokoll sichtbar. | Muss |
| /LF368/ | **Vergleich mit Vorwoche:** Anzeige der Satzanzahl derselben Übung, Zeit und Satzgröße der Vorwoche; Ziel ist mehr Sätze. Bei geänderter Satzgröße oder Übung wird kein direkter Vergleich angezeigt, sondern ein Hinweis. | Muss |
| /LF369/ | Monatsauswertung „Fortschrittstest" (Beispiel aus dem Plan: von 12 auf 16 Sätze in denselben 15 Minuten = stärker geworden). | Soll |
| /LF371/ | Optionale Tempo-Variante für den Dichteblock (3 Sek. runter, 2 Sek. Pause unten), mit Tempo-Signal per Ton (/LE540/). | Wunsch |

### 3.7 Schockmethode / Plyometrie

| ID | Anforderung | Priorität |
|---|---|---|
| /LF380/ | Die Schockmethode wird in einer Einheit **immer zuerst** ausgeführt (frisch); die App ordnet sie entsprechend an und weist darauf hin, falls an diesem Tag schon Leitern begonnen wurden. | Muss |
| /LF382/ | Höchstens **2 Schock-Einheiten pro Woche** (einstellbar, /LE610/); bei Überschreitung Warnung (/LF450/). | Muss |
| /LF384/ | Ablauf: **3–5 Sätze × 3–5 Wiederholungen**, **1–2 Minuten Pause** (Pausentimer), Gesamtdauer ca. 5 Minuten. | Muss |
| /LF386/ | Der Satz endet, sobald eine Wiederholung **nicht mehr explosiv** ist. Dafür gibt es eine große Taste „Explosivität lässt nach – Satz beenden", die zugleich die Wiederholungszahl speichert. | Muss |
| /LF388/ | Übungen der Schock-Bibliothek: Jumpsquats (weich landen, Knie über den Zehenspitzen), explosive Liegestütze (Hände heben kurz ab; Erleichterung: Hände auf Sofa/stabiler Bank), **Niedersprung** (von ca. 30 cm Stufe). | Muss |
| /LF390/ | Der **Niedersprung ist gesperrt**, bis N Wochen Grundlagenarbeit absolviert sind (/LE640/). Die App zeigt den Fortschritt bis zur Freischaltung; eine manuelle Freischaltung ist nur mit Bestätigung möglich. | Muss |
| /LF392/ | Hinweistext: Schockmethode ist **kein Konditionstraining**, wenige Wiederholungen, volle Pause. | Muss |

### 3.8 Progressions-Bibliothek

| ID | Anforderung | Priorität |
|---|---|---|
| /LF400/ | Die App enthält je Bewegung eine geordnete Progressionsleiter (leicht → schwer) mit Kurzbeschreibung und Technikhinweisen. | Muss |
| /LF402/ | **Drücken (Liegestütze):** Wand → Tisch → Boden → Füße erhöht → 2-Sek.-Pause unten → enge Liegestütze → versetzte Hände → Tempo 3-2 (3 Sek. runter, 2 Sek. Pause). | Muss |
| /LF404/ | **Ziehen:** Rudern unter dem Tisch (Tisch vorher auf Stabilität prüfen; Körper gerade wie im Unterarmstütz, Brust Richtung Tischkante) → Klimmzüge (Brust Richtung Stange). Zwischenstufen sind ergänzbar. | Muss |
| /LF406/ | **Beine:** Kniebeugen → Bulgarian Split Squats (hinterer Fuß auf Stuhl/Sofa, hinteres Knie fast am Boden, bei Gleichgewichtsproblemen Hand an der Wand). | Muss |
| /LF408/ | Je Übung kann die aktuelle Stufe mit **„Stufe hoch" / „Stufe runter"** geändert werden; der Wechsel wird mit Datum protokolliert. | Muss |
| /LF410/ | Regressionslogik: Schafft der Nutzer im Max-Test **weniger als 5 Liegestütze am Boden**, schlägt die App eine erhöhte Variante (Tisch/Wand) vor – je aufrechter, desto leichter – und mit den Wochen die Höhe zu verringern. | Muss |
| /LF412/ | Schlägt Stufe hoch vor, wenn eine einstellbare Bedingung erfüllt ist (z. B. Max ≥ Schwelle, /LE720/). | Soll |
| /LF414/ | Der Nutzer kann eigene Übungen und Stufen anlegen, umbenennen und sortieren. | Wunsch |

### 3.9 Deload und Retest

| ID | Anforderung | Priorität |
|---|---|---|
| /LF420/ | Alle **N Wochen** (Standard **4**, /LE810/) ist eine **Deload-Woche** (leichtere Woche): Volumen halbiert (Faktor einstellbar, /LE820/), Technik sauber halten. | Muss |
| /LF422/ | In der Deload-Woche reduziert die App automatisch Anzahl der verteilten Sätze, Anzahl der Leitern, Dichteblock-Dauer bzw. Zielsätze und Schock-Sätze (welche Größen reduziert werden, ist einstellbar). | Muss |
| /LF424/ | Nach der Deload-Woche: Max-Test je Übung (/LF200/), danach neue Satzgröße. | Muss |
| /LF426/ | Der Nutzer kann eine Deload-Woche vorziehen oder verschieben (z. B. bei Dauermüdigkeit oder Urlaub). | Soll |

### 3.10 Selbsteinschätzung und Warnungen

| ID | Anforderung | Priorität |
|---|---|---|
| /LF430/ | Nach Leitern, Dichteblock und optional nach verteilten Sätzen: Abfrage der **Wiederholungen in Reserve** (0–5). | Muss |
| /LF432/ | Gelenk-/Ermüdungsabfrage für **Ellbogen, Brust, Schultern** auf einer Skala **1–5 (1 = frisch, 5 = dauermüde)**; Standard am Ruhetag und in der Wochenauswertung. | Muss |
| /LF434/ | Bei hohen Werten (≥ Schwelle, /LE860/) schlägt die App vor, Volumen zu senken, eine Stufe zurückzugehen oder die Deload-Woche vorzuziehen. | Soll |
| /LF440/ | **Warnung: zwei schwere Tage hintereinander** – auch über den Wochenwechsel (So → Mo). | Muss |
| /LF450/ | **Warnung: mehr als 2 Schock-Einheiten pro Woche.** | Muss |
| /LF460/ | **Warnung: kein Ruhetag** in der Woche. | Muss |
| /LF462/ | Warnung, wenn bei Reserve 0 trainiert wurde (Muskelversagen widerspricht der Methode). | Soll |
| /LF464/ | Warnungen sind informativ, blockieren nicht und lassen sich einzeln deaktivieren (/LE830/–/LE850/). | Muss |
| /LF466/ | Hinweis „Nicht jeden Tag wie einen schweren Tag behandeln – die Wellen sind Absicht", wenn mittlere/leichte Tage regelmäßig übererfüllt werden. | Wunsch |

### 3.11 Verlauf, Statistik und Auswertung

| ID | Anforderung | Priorität |
|---|---|---|
| /LF470/ | Kalender-/Listenansicht aller Trainingstage mit Tagestyp und Erledigungsgrad. | Muss |
| /LF472/ | Je Übung: Verlauf von Max, Satzgröße, Progressionsstufe, verteilten Sätzen pro Tag, Leiter-Wiederholungen, Dichteblock-Sätzen und Schock-Sätzen. | Muss |
| /LF474/ | **Wochenauswertung**: Zusammenfassung der ganzen Woche (alle sieben Tage) inklusive Selbsteinschätzung; Zeitpunkt einstellbar (/LE870/). Zusätzlich Zwischenauswertung am Ruhetag (bisherige Tage der Woche). | Muss |
| /LF476/ | Diagramme für Fortschritt (Max, Dichteblock-Sätze, Leiter-Volumen). | Soll |
| /LF478/ | Freitext-Notiz je Tag („Wie fühlte es sich an?"). | Muss |

### 3.12 Daten, Export, Import

| ID | Anforderung | Priorität |
|---|---|---|
| /LF480/ | Alle Daten werden **ausschließlich lokal** auf dem Gerät gespeichert; kein Konto, keine Anmeldung. | Muss |
| /LF482/ | **Export** aller Trainingsdaten als **CSV** und **JSON**. | Muss |
| /LF484/ | **Import** eines JSON-Exports (vollständige Wiederherstellung inkl. Einstellungen); CSV-Import für Trainingsprotokolle. Vor dem Überschreiben fragt die App nach. | Muss |
| /LF486/ | Manuelles **Backup/Restore** in eine vom Nutzer gewählte Datei; optional automatische Erinnerung an ein Backup (/LE920/). | Soll |
| /LF488/ | **PDF-Export der Woche** im Stil des bisherigen Ausdrucks (eine Seite je Tag, Tagestyp farbig, Kästchen zum Abhaken, Notizlinien, Max-/Satzgrößenzeile). | Wunsch |
| /LF490/ | Löschen aller Daten mit doppelter Bestätigung. | Muss |

### 3.13 Hinweise und Hilfe

| ID | Anforderung | Priorität |
|---|---|---|
| /LF500/ | Hinweistexte zu **Erholung und Baumaterial**: genug Protein über den Tag verteilt, genug Essen, vernünftiger Schlaf („Das Training setzt das Signal – Essen und Erholung bauen auf"). Nur Text, keine Erfassung. | Muss |
| /LF502/ | Kurze Erklärung jeder Methode (Grease the Groove, Leiter, Dichteblock, Wellen, Schockmethode, Deload) und der Grundregel „Qualität vor Quantität, nie bis zum Muskelversagen". | Muss |
| /LF504/ | Technikhinweise je Übung (Körper in gerader Linie, Brust fast bis zum Boden, oben Arme durchstrecken usw.). | Muss |
| /LF506/ | Einführung beim ersten Start (Max-Tests, Wochenplan, Boxtermine, Zeitfenster). | Soll |

### 3.14 Flexible Fremdeinheiten (Schwimmen, Radfahren usw.)

*Abgrenzung: Feste, wiederkehrende Termine wie Boxen (Kap. 3.2) haben einen festen Wochenrhythmus. Flexible Fremdeinheiten haben **keinen festen Rhythmus**: sie werden spontan oder bei Bedarf im Voraus eingetragen, beliebig oft pro Woche und ohne Wiederholungsregel.*

| ID | Anforderung | Priorität |
|---|---|---|
| /LF510/ | Der Nutzer kann **beliebig viele Aktivitätsarten** (Vorlagen) anlegen, bearbeiten und löschen. Mitgeliefert werden Beispiele: Schwimmen, Radfahren, Laufen, Wandern/Spazieren, Sonstiges. Je Vorlage: Name, Symbol/Farbe, Belastungsprofil (/LF512/), typische Dauer, Standard-Intensität. | Muss |
| /LF512/ | Jede Vorlage hat ein **Belastungsprofil**: betroffene Bereiche (Beine, Oberkörper-Drücken, Oberkörper-Ziehen/Schultern, Rumpf, Ganzkörper/Ausdauer) mit je Stufe keine/leicht/mittel/hoch. Beispiele als Standard: Radfahren = Beine mittel–hoch; Schwimmen = Schultern/Ziehen mittel–hoch, Beine leicht. Der Nutzer kann das Profil ändern. | Muss |
| /LF514/ | **Spontan erfassen:** Der Nutzer legt eine Einheit mit wenigen Eingaben an (Art wählen; Datum/Uhrzeit standardmäßig „jetzt"; Dauer; Intensität). Erfassung nachträglich für vergangene Tage ist möglich. | Muss |
| /LF516/ | **Im Voraus einplanen:** Eine Einheit kann für ein künftiges Datum und eine Uhrzeit angelegt werden (einmalig, ohne Wiederholungsregel); sie lässt sich verschieben, als erledigt markieren oder löschen. | Muss |
| /LF518/ | Je Eintrag: Art, Datum, Beginn, Dauer, **Intensität** (leicht / mittel / hart oder Anstrengung 1–10), optional Strecke, optional Notiz. | Muss |
| /LF520/ | **Letzte Einheit duplizieren** und **Schnellstart-Stoppuhr:** Die App kann die Dauer per Start/Stopp messen und den Eintrag danach übernehmen. | Soll |
| /LF522/ | **Erinnerungs-Puffer:** Vor, während und (einstellbar) nach einer eingeplanten bzw. laufenden Fremdeinheit werden – wie bei festen Fremdterminen (/LF130/) – keine Satz-Erinnerungen ausgelöst. Puffer je Vorlage einstellbar (/LE976/). Bei spontan nachgetragenen Einheiten gilt dies nur für den noch ausstehenden Zeitraum. | Muss |
| /LF524/ | **Belastungsabgleich mit dem Tagesprogramm:** Liegt am selben Tag oder am Vortag eine Fremdeinheit mit hoher Belastung eines Bereichs, den das Tagesprogramm ebenfalls stark beansprucht (z. B. harte Radeinheit → Bulgarian Split Squats/Jumpsquats), zeigt die App einen **Hinweis** mit Vorschlag (Übung ersetzen, Volumen senken, Einheit verschieben). Die Entscheidung trifft der Nutzer. | Muss |
| /LF526/ | **Automatische Tagestyp-Absenkung:** Meldet der Nutzer „**heute Radfahren/Schwimmen**“ (o. ä. Fremdeinheit für den heutigen Tag, per Schnellaktion /LB370/), senkt die App den Tagestyp des Tages **automatisch** um die für die Aktivitätsart eingestellte Stufenzahl (Standard 1: schwer → mittel → leicht; /LE981/–/LE987/) und passt das Tagesprogramm entsprechend an (Inhalte des neuen Tagestyps). Die Änderung wird deutlich angezeigt („Tagestyp heute von schwer auf mittel gesenkt wegen Radfahren“) und lässt sich mit **einem Tipp rückgängig** machen. Nie unter die eingestellte Untergrenze (Standard: leicht). | Muss |
| /LF527/ | Die Absenkung gilt auch für **im Voraus eingeplante** Fremdeinheiten (am betreffenden Tag) und wird bei Löschen oder „nicht stattgefunden“ der Fremdeinheit automatisch zurückgenommen. Die Absenkung kann auf „nur Vorschlag“ oder „aus“ gestellt werden (/LE981/). Feste Fremdtermine (Boxen) senken den Tagestyp nicht automatisch. | Muss |
| /LF528/ | Die Warnregeln (/LF440/–/LF460/) berücksichtigen Fremdeinheiten **optional**: Eine harte Fremdeinheit zählt auf Wunsch wie ein schwerer Tag (zwei „harte" Tage hintereinander) und verhindert auf Wunsch den Status „Ruhetag" (/LE982/–/LE984/). Standard: harte Einheiten zählen, leichte nicht. | Muss |
| /LF530/ | **Keine Gesamtbelastungs-Grenze:** Die App gibt keine Warnung und keine Sperre wegen der Summe aus Training und Fremdeinheiten aus. Der Nutzer entscheidet nach Körpergefühl selbst, wann er pausiert oder reduziert (/LF550/–/LF556/). Die Wochenübersicht (/LF536/) informiert nur. | Muss |
| /LF532/ | An **Ruhetagen** und in **Deload-Wochen** weist die App beim Eintragen einer harten Fremdeinheit auf die Erholung hin (abschaltbar, /LE988/). | Soll |
| /LF534/ | Fremdeinheiten erscheinen in den Ansichten **Heute** und **Woche** (mit Art, Uhrzeit, Dauer, Intensität) neben dem Trainingsprogramm und im Kalender des Verlaufs. | Muss |
| /LF536/ | **Wochenübersicht der Fremdbelastung:** Anzahl, Gesamtdauer und Verteilung auf Belastungsbereiche der Woche; Vergleich mit Vorwoche. | Soll |
| /LF538/ | **Statistik je Aktivitätsart:** Einheiten und Gesamtdauer pro Woche/Monat; optional Strecke. | Soll |
| /LF540/ | Fremdeinheiten fließen in Export und Import (CSV/JSON, /LF482/–/LF484/) und in den PDF-Export der Woche (/LF488/) ein (als zusätzliche Zeile je Tag). | Muss |
| /LF542/ | **Optionale Nachfrage:** Nach Ablauf einer geplanten Fremdeinheit fragt die App einmalig nach, ob sie stattfand, und fragt Dauer und Intensität ab; „nicht stattgefunden" entfernt sie aus der Belastung. Abschaltbar (/LE978/). | Soll |
| /LF544/ | **Mehrere Fremdeinheiten pro Tag** sind zulässig (z. B. Radfahren morgens, Schwimmen abends). | Muss |
| /LF546/ | **Boxen als flexibler Zusatz:** Eine einmalige Boxeinheit außerhalb des festen Rhythmus kann wie eine flexible Fremdeinheit erfasst werden. | Soll |
| /LF550/ | **Manuelle Tagesanpassung jederzeit:** Der Nutzer kann den Tagestyp jedes Tages ändern, den Tag auf Ruhe setzen oder einzelne Blöcke/Übungen auslassen – ohne Begründung und ohne Warnsperre. Die ursprüngliche Planung bleibt als Vergleichswert sichtbar. | Muss |
| /LF552/ | **Pausenmodus (Krankheit, Urlaub, sonstiges):** Der Nutzer kann das Training ab sofort oder für einen Zeitraum **pausieren**, auch unbefristet („bis ich es beende“) und mit frei wählbarem Grund. Während der Pause gibt es keine Erinnerungen, keine Warnungen und keine negative Wertung des Erledigungsgrads. Zählungen (Deload-Rhythmus, Wochen Grundlagenarbeit/Niedersprung) pausieren oder laufen weiter, einstellbar (/LE991/). | Muss |
| /LF554/ | **Wiedereinstieg nach Pause:** Beim Beenden einer Pause schlägt die App abhängig von der Pausenlänge ein reduziertes Volumen bzw. kleinere Satzgrößen und ggf. einen neuen Max-Test vor (Staffelung /LE995/). Der Nutzer kann ablehnen oder anpassen. | Soll |
| /LF556/ | **Reduzierter Modus (leichtere Phase):** Der Nutzer kann das Volumen für einen Zeitraum stufenweise reduzieren (z. B. 75 % / 50 %), ohne den Plan umzubauen – z. B. bei leichter Erkältung oder Müdigkeit. | Soll |
| /LF558/ | Werden durch Absenkung (/LF526/), Anpassung (/LF550/) oder Pause Blöcke nicht ausgeführt (z. B. Schockmethode und Leitern bei Absenkung von schwer auf mittel), **entfallen sie ersatzlos**: Sie werden weder automatisch noch per Vorschlag auf andere Tage verschoben und nicht nachgeholt. Der Nutzer kann Blöcke weiterhin eigenhändig ausführen, wenn er es möchte. | Muss |

---

## 4. Produktdaten

| ID | Datenobjekt | Wesentliche Inhalte | Priorität |
|---|---|---|---|
| /LD010/ | Nutzerprofil | Anzeigename (optional), Sprache, Startdatum des Programms, Wochen Grundlagenarbeit (berechnet). Keine Kontaktdaten. | Muss |
| /LD020/ | Wochenplan-Vorlage | Tagestyp je Wochentag, Schock-Übung je schwerem Tag, Dichteblock-Übung je mittlerem Tag, Gültig-ab-Datum. | Muss |
| /LD030/ | Fremdtermin | Name, Wochentage, Beginn, Ende, Pufferzeit, Ausnahmen (Datum ausgesetzt/verschoben). | Muss |
| /LD040/ | Übung | Name, Bewegungskategorie (Drücken, Ziehen, Beine, Plyometrie), Progressionsstufen (geordnet), aktuelle Stufe, Technikhinweise, aktiv ja/nein. | Muss |
| /LD050/ | Max-Test | Übung, Stufe, Datum, saubere Wiederholungen, berechnete Satzgröße, Anlass (Start, nach Deload, manuell). | Muss |
| /LD060/ | Trainingstag | Datum, Tagestyp, Deload ja/nein, Notiz, Erledigungsgrad. | Muss |
| /LD070/ | Verteilter Satz | Datum/Uhrzeit, Übung, Stufe, geplante und tatsächliche Wdh., Technik-Check-Ergebnis, Reserve (optional). | Muss |
| /LD080/ | Leiter-Einheit | Bewegung, Stufe, oberste Sprosse geplant/tatsächlich, je Leiter die geschafften Sprossen, Reduktionsereignisse, Reserve. | Muss |
| /LD090/ | Dichteblock | Übung, Stufe, Dauer, Satzgröße, Liste der Sätze (Zeitstempel, zählt ja/nein), Summe gültiger Sätze, Vorwochenwert, Reserve. | Muss |
| /LD100/ | Schock-Einheit | Übung, Sätze mit Wiederholungen bis Explosivitätsverlust, Pausen, Datum. | Muss |
| /LD110/ | Bulgarian-Split-Squat-Abschluss | Sätze links/rechts, Wdh. je Satz, Reserve. | Muss |
| /LD120/ | Selbsteinschätzung | Datum, Ellbogen/Brust/Schultern (1–5), Reserve-Werte, optional Freitext. | Muss |
| /LD130/ | Warnungsereignis | Typ, Datum, Kontext, bestätigt/ignoriert. | Soll |
| /LD140/ | Progressionswechsel | Übung, alte/neue Stufe, Datum, Grund. | Muss |
| /LD150/ | Einstellungen | Alle Werte aus Kapitel 7. | Muss |
| /LD160/ | Exportdatei | Vollständiger Datenbestand (JSON) bzw. tabellarische Protokolle (CSV) mit Formatversion. | Muss |
| /LD170/ | Fremdeinheit-Vorlage (Aktivitätsart) | Name, Symbol/Farbe, Belastungsprofil je Bereich, typische Dauer, Standard-Intensität, Puffer vor/nach, aktiv ja/nein. | Muss |
| /LD180/ | Fremdeinheit (Eintrag) | Art (Verweis auf Vorlage), Datum, Beginn, Dauer, Intensität/Anstrengung, optional Strecke, Notiz, Status (geplant/erledigt/nicht stattgefunden), Quelle (manuell/Stoppuhr/Import). Kein Wiederholungsmuster. | Muss |
| /LD190/ | Pause | Beginn, Ende (leer = unbefristet), Grund (frei), Art (Pause/reduzierter Modus mit Faktor), Wirkung auf Zählungen, Wiedereinstieg-Entscheidung. | Muss |
| /LD200/ | Tagesanpassung | Datum, ursprünglicher und neuer Tagestyp, Anlass (automatisch wegen Fremdeinheit / Absage eines festen Fremdtermins / manuell / Pause), rückgängig ja/nein. | Muss |

**Mengengerüst (Schätzung):** ca. 3 Übungen × 8 Sätze × 6 Tage ≈ 150 Satz-Einträge pro Woche zuzüglich Einheiten; über 5 Jahre unter 50 000 Einträge. Die App muss diese Menge ohne spürbare Verzögerung verarbeiten.

---

## 5. Qualitäts- und Leistungsanforderungen

| ID | Anforderung | Priorität |
|---|---|---|
| /LQ010/ | **Zuverlässigkeit Erinnerungen:** Satz-Erinnerungen und Timer-Signale treffen auch bei geschlossener App, im Energiesparmodus und nach Geräteneustart ein; Abweichung höchstens 1 Minute (Timer) bzw. 5 Minuten (Satz-Erinnerung). | Muss |
| /LQ020/ | **Timer-Genauigkeit:** Dichteblock- und Pausentimer laufen sekundengenau weiter, auch wenn der Bildschirm aus ist oder die App in den Hintergrund geht. | Muss |
| /LQ030/ | **Reaktionszeit:** Abhaken eines Satzes und Tipp-Zähler reagieren sofort (gefühlt verzögerungsfrei, < 100 ms); App-Start bis zur Tagesansicht < 2 s. | Muss |
| /LQ040/ | **Bedienbarkeit:** Ein Satz ist aus einer Benachrichtigung oder dem Startbildschirm in höchstens 2 Tipps abhakbar. | Muss |
| /LQ050/ | **Einhändigkeit:** Alle häufigen Aktionen (Abhaken, Zähler, Timer-Start/Stopp, Sprosse reduzieren) liegen im unteren Bildschirmbereich und sind einhändig erreichbar. | Muss |
| /LQ060/ | **Große Tasten:** Hauptaktionen mindestens doppelt so groß wie Standard-Bedienelemente; Tipp-Zähler mindestens ein Drittel des Bildschirms. | Muss |
| /LQ070/ | **Lesbarkeit:** Timer und Zähler aus ca. 1–2 m lesbar; ausreichender Kontrast in hellem und dunklem Design; Unterstützung der System-Schriftgröße. | Muss |
| /LQ080/ | **Datensicherheit:** Kein Datenverlust bei Absturz, Akkuleerstand oder Update; jede Eingabe wird unmittelbar dauerhaft gespeichert. | Muss |
| /LQ090/ | **Datenschutz:** Keine Datenübertragung an Dritte, keine Werbung, kein Tracking, keine Analyse-Dienste; Internetzugriff nicht erforderlich. | Muss |
| /LQ100/ | **Offline-Fähigkeit:** Sämtliche Funktionen sind ohne Netzverbindung verfügbar. | Muss |
| /LQ110/ | **Akku:** Die App verursacht im Hintergrund keinen spürbaren Akkuverbrauch (Richtwert < 2 % pro Tag ohne aktiven Timer). | Soll |
| /LQ120/ | **Barrierefreiheit:** Bedienelemente mit Beschriftung für Bildschirmleser; Informationen nicht allein über Farbe (Tagestyp zusätzlich als Text). | Soll |
| /LQ130/ | **Robustheit Import:** Fehlerhafte oder fremde Importdateien werden erkannt und abgewiesen, ohne bestehende Daten zu verändern. | Muss |
| /LQ140/ | **Abwärtskompatibilität:** Exporte älterer App-Versionen bleiben importierbar. | Soll |
| /LQ150/ | **Lokalisierung:** Alle Texte sind übersetzbar; Deutsch vollständig, Englisch als Wunsch. | Muss |
| /LQ160/ | **Zeit-/Datumslogik:** Korrekte Behandlung von Sommer-/Winterzeit, Wochenwechsel und Zeitzonenwechsel (Reisen). | Muss |

---

## 6. Bedienoberfläche

### 6.1 Screens

| ID | Screen | Inhalt | Priorität |
|---|---|---|---|
| /LB010/ | **Heute** (Start) | Tagestyp farbig (schwer rot, mittel orange, leicht grün, Ruhe grau-blau – Farben wie im bisherigen PDF) und als Text; Blöcke in Reihenfolge; Satz-Kästchen je Übung; nächste geplante Erinnerung; Hinweis bei Fremdtermin; Fremdeinheiten des Tages mit Belastungshinweis (/LF524/); offene Max-Tests; Deload-Kennzeichen. | Muss |
| /LB020/ | **Woche** | Sieben Tage mit Typ, Fremdterminen, flexiblen Fremdeinheiten, Erledigungsgrad; Wochennummer; Deload-Woche markiert; Warnungen. Bearbeiten-Modus für die Belegung. | Muss |
| /LB030/ | **Verteilte Sätze** | Pro Übung große Abhak-Fläche, Satzgröße, Stufe, Zeitpunkt des letzten Satzes, Countdown bis Mindestabstand erreicht. | Muss |
| /LB040/ | **Schockmethode** | Übung, Technikhinweis, Satz-/Wdh.-Zähler, große Taste „nicht mehr explosiv – Satz beenden", Pausentimer 1–2 Min. | Muss |
| /LB050/ | **Leitern** | Aktuelle Leiter und Sprosse groß, Fortschrittsbalken, wachsender Pausentimer, Taste „oberste Sprosse reduzieren", Wechsel Drücken/Ziehen, Vorwochenvergleich. | Muss |
| /LB060/ | **Bulgarian Split Squats** | Sätze links/rechts abhaken, Wdh. pro Satz, Reserve. | Muss |
| /LB070/ | **Dichteblock** | 15-Min-Timer, riesige Tipp-Fläche als Satzzähler, Satzliste mit „zählt nicht"-Umschalter, Vorwochenwert, Satzgröße. | Muss |
| /LB080/ | **Max-Test** | Übung + Stufe, Wiederholungszähler, Hinweis „nur saubere Wdh.", Ergebnis und berechnete Satzgröße. | Muss |
| /LB090/ | **Ruhetag / Auswertung** | Erholungshinweise, Zwischenauswertung, Gelenk-Skala 1–5, Hinweise für die nächste Woche. | Muss |
| /LB100/ | **Verlauf & Statistik** | Kalender, Listen, Diagramme je Übung. | Muss |
| /LB110/ | **Übungen & Progressionen** | Bibliothek mit Stufen, Stufe hoch/runter, Technikhinweise. | Muss |
| /LB120/ | **Einstellungen** | Gruppiert wie Kapitel 7; Suchfunktion; „auf Standard zurücksetzen" je Gruppe. | Muss |
| /LB130/ | **Hilfe/Glossar** | Methodenerklärungen, Glossar, Hinweistexte. | Soll |
| /LB140/ | **Ersteinrichtung** | Assistent: Max-Tests, Wochenplan, Boxtermine, Zeitfenster, Ruhezeiten, Berechtigungen. | Soll |
| /LB150/ | **Fremdeinheit erfassen/planen** | Schnelles Formular (Art als große Auswahlkacheln, Dauer, Intensität, Datum/Uhrzeit), Stoppuhr-Start, „Letzte duplizieren“; erreichbar mit höchstens zwei Tippern von **Heute**. | Muss |
| /LB160/ | **Aktivitätsarten verwalten** | Liste der Vorlagen mit Belastungsprofil, Puffer und Standardwerten; neu/bearbeiten/löschen. | Muss |
| /LB170/ | **Pause & Anpassung** | Pausen verwalten und beenden, reduzierter Modus, Verlauf der Tagesanpassungen mit Rückgängig, Wiedereinstieg-Vorschlag. | Muss |

### 6.2 Navigation

| ID | Anforderung | Priorität |
|---|---|---|
| /LB200/ | Hauptnavigation mit höchstens fünf Zielen, unten am Bildschirm: Heute, Woche, Verlauf, Übungen, Einstellungen. | Muss |
| /LB210/ | Aus „Heute" führt ein Tipp auf einen Block direkt in den geführten Ablauf (Schock → Leitern → Split Squats am schweren Tag). | Muss |
| /LB220/ | Laufende Timer bleiben sichtbar (Leiste/Benachrichtigung), wenn der Nutzer den Screen wechselt. | Muss |
| /LB230/ | Zurück-Navigation verwirft keine Eingaben; Abbrechen einer laufenden Einheit erfordert Bestätigung. | Muss |
| /LB240/ | Bildschirm bleibt während Timern/Zählern an (abschaltbar, /LE960/). | Soll |

### 6.3 Benachrichtigungen und Widgets

| ID | Anforderung | Priorität |
|---|---|---|
| /LB300/ | Satz-Erinnerung mit Übung, Satzgröße und Aktionen „erledigt", „später", „heute auslassen". | Muss |
| /LB310/ | Dauerhafte Benachrichtigung während eines laufenden Timers mit Restzeit und Pause/Stopp. | Muss |
| /LB320/ | Signal bei Ende von Pause/Dichteblock: Ton und/oder Vibration gemäß Einstellungen. | Muss |
| /LB330/ | Morgen-Hinweis (optional) mit Tagestyp und Tagesprogramm. | Soll |
| /LB340/ | Erinnerung an fälligen Max-Test nach Deload und an Wochenauswertung. | Soll |
| /LB350/ | Startbildschirm-Widget: heutiger Tagestyp, offene Sätze je Übung, Abhaken direkt im Widget. | Wunsch |
| /LB360/ | Getrennte Benachrichtigungskategorien (Satz-Erinnerungen, Timer, Hinweise, Fremdeinheiten), damit der Nutzer sie im System einzeln steuern kann. | Soll |
| /LB370/ | **Schnellaktion „Heute: Fremdeinheit“** in **Heute** und **Woche**: Ein Tipp auf eine Aktivitätsart (z. B. Radfahren, Schwimmen) meldet sie für heute und löst die automatische Absenkung (/LF526/) aus; Banner mit „Rückgängig“. Dauer/Intensität lassen sich danach nachtragen. (Wunsch: zusätzlich im Widget und per App-Verknüpfung.) | Muss |
| /LB380/ | **Pause/Krank-Schaltfläche** in **Heute** (Ein-Tipp „Training pausieren“ mit Auswahl Dauer/unbefristet) und Anzeige eines deutlichen Pausen-Banners mit „Pause beenden“. | Muss |

---

## 7. Einstellungen

Alle Einstellungen sind lokal gespeichert, im Export enthalten und einzeln sowie gruppenweise auf Standard zurücksetzbar. Quelle: **Video** = aus Video bzw. `make_plan.py`; **eigene Ergänzung** = hinzugefügt.

### 7.1 Wochenplan

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE010/ | Tagestyp Montag | schwer | schwer / mittel / leicht / Ruhe | eigene Ergänzung (Belegung an Boxtermine angepasst; Wellenprinzip: Video) |
| /LE020/ | Tagestyp Dienstag | mittel | schwer / mittel / leicht / Ruhe | eigene Ergänzung (s. o.) |
| /LE030/ | Tagestyp Mittwoch | leicht | schwer / mittel / leicht / Ruhe | eigene Ergänzung (s. o.) |
| /LE040/ | Tagestyp Donnerstag | Ruhe | schwer / mittel / leicht / Ruhe | eigene Ergänzung (s. o.) |
| /LE050/ | Tagestyp Freitag | leicht | schwer / mittel / leicht / Ruhe | eigene Ergänzung (s. o.) |
| /LE060/ | Tagestyp Samstag | schwer | schwer / mittel / leicht / Ruhe | eigene Ergänzung (s. o.) |
| /LE070/ | Tagestyp Sonntag | mittel | schwer / mittel / leicht / Ruhe | eigene Ergänzung (s. o.) |
| /LE080/ | Erster Tag der Woche | Montag | Montag / Sonntag / Samstag | eigene Ergänzung |
| /LE090/ | Programm-Startdatum | Datum der Ersteinrichtung | beliebiges Datum | eigene Ergänzung |
| /LE095/ | Änderungen der Belegung gelten ab | nächster Woche | sofort / nächster Woche | eigene Ergänzung |

### 7.2 Fremdtermine

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE110/ | Fremdtermin „Boxen" aktiv | ein | ein / aus | eigene Ergänzung |
| /LE120/ | Boxen Wochentage | Mi, Fr | beliebige Wochentage | eigene Ergänzung |
| /LE130/ | Boxen Beginn / Ende | 19:00 / 20:30 (Annahme, siehe /OP040/) | 00:00–23:59, 15-Min-Raster | eigene Ergänzung |
| /LE140/ | Pufferzeit vor Fremdtermin (keine Erinnerungen) | 120 Min | 0–300 Min, 15-Min-Schritte | eigene Ergänzung („nichts mehr kurz vorm Boxen": Video-Plan) |
| /LE150/ | Pufferzeit nach Fremdtermin | 0 Min | 0–180 Min | eigene Ergänzung |
| /LE160/ | Weitere **feste** Fremdtermine (wiederkehrend) | keine | beliebig viele (Name, Tage, Zeiten, Puffer); flexible Einheiten siehe 7.14 | eigene Ergänzung |
| /LE170/ | Hinweis „Schultern/Arme schonen" an Fremdtermin-Tagen | ein | ein / aus | Video (Plan-Hinweis) |
| /LE175/ | Tagestyp bei Absage eines festen Fremdtermins anheben (/LF162/) | automatisch anheben | automatisch / nur Vorschlag / nichts | eigene Ergänzung (Wunsch des Auftraggebers 14.11.2026) |
| /LE176/ | Anhebung in Stufen | 1 Stufe | 0–2 | eigene Ergänzung |
| /LE177/ | Obergrenze Tagestyp bei automatischer Anhebung | mittel | leicht / mittel / schwer | eigene Ergänzung |

### 7.3 Satzgrößen und Max-Test

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE210/ | Satzgröße in % des Max | 50 % | 30–80 %, 5er-Schritte | Video |
| /LE220/ | Rundung der Satzgröße | abrunden | abrunden / kaufmännisch / aufrunden | eigene Ergänzung |
| /LE230/ | Mindest-Satzgröße | 1 Wdh. | 1–10 | eigene Ergänzung |
| /LE240/ | Max-Test nach Deload anfordern | ein | ein / aus | Video |
| /LE250/ | Max-Test bei Progressionswechsel vorschlagen | ein | ein / aus | eigene Ergänzung |
| /LE260/ | Manuelle Satzgröße je Übung | keine (berechnet) | 1–100 Wdh. oder „berechnet" | eigene Ergänzung |
| /LE270/ | Erinnerungsfrist für offenen Max-Test | 3 Tage | 1–14 Tage | eigene Ergänzung |

### 7.4 Verteilte Sätze (Grease the Groove)

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE310/ | Aktive Übungen | Liegestütze, Rudern/Klimmzüge ein; Kniebeugen aus | je Übung ein/aus | Video (Kniebeugen optional) |
| /LE320/ | Sätze pro Übung und Tag (Ziel) | 8 | 5–8 (erweiterbar bis 12) | Video (5–8); Erweiterung eigene Ergänzung |
| /LE325/ | Mindestanzahl Sätze für „Tag erfüllt" | 5 | 1–8 | Video |
| /LE330/ | Mindestabstand zwischen Sätzen | 15 Min | 10–120 Min | Video |
| /LE335/ | Verteilte Sätze an Tagestyp | schwer, mittel, leicht ein; Ruhe aus | je Tagestyp ein/aus | Video |
| /LE340/ | Technik-Check nach Satz abfragen | jeder 3. Satz | aus / jeder Satz / jeder n-te Satz (1–8) | eigene Ergänzung (Inhalt der Fragen: Video) |
| /LE345/ | Senkungsvorschlag bei negativem Technik-Check | −1 Wdh. | −1 / −2 | Video |
| /LE350/ | Wdh.-Abfrage beim Abhaken | aus (Satzgröße angenommen) | aus / immer | eigene Ergänzung |

### 7.5 Leitern

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE410/ | Oberste Sprosse Drücken | 5 | 1–5 | Video |
| /LE415/ | Ziehen-Variante | Klimmzüge | Klimmzüge / umgekehrtes Rudern | Video |
| /LE420/ | Oberste Sprosse Ziehen | 3 (Klimmzüge) / 5 (Rudern) | Klimmzüge 1–3, Rudern 1–5 | Video |
| /LE425/ | Anzahl Leitern je Bewegung | 5 | 3–5 | Video |
| /LE430/ | Reihenfolge Drücken/Ziehen | abwechselnd je Leiter | abwechselnd / erst Drücken, dann Ziehen | eigene Ergänzung |
| /LE440/ | Pause nach Sprosse 1–(oberste−1) | 3 + 3 s je Sprosse (≈ „wenige Atemzüge") | 0–60 s Grundwert, 0–15 s Zuwachs | Video (Prinzip); Zahlen eigene Ergänzung |
| /LE450/ | Pause nach oberster Sprosse | 35 s | 20–90 s | Video (ca. 30–40 s) |
| /LE455/ | Pausentimer automatisch starten | ein | ein / aus | eigene Ergänzung |
| /LE460/ | Reduktion auf restliche Leitern übernehmen | fragen | immer / nie / fragen | eigene Ergänzung |

### 7.6 Dichteblock

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE510/ | Dauer Dichteblock | 15 Min | 5–30 Min | Video |
| /LE520/ | Übung je mittlerem Tag | Di: Bulgarian Split Squats; So: Liegestütze/Rudern | alle Übungen der Bibliothek | Video |
| /LE525/ | Satzgröße Dichteblock | 5 (BSS je Bein); sonst aus Max-Test | 1–30 oder „aus Max-Test" | Video |
| /LE530/ | Wöchentlicher Wechsel Sonntag | ein (Liegestütze ↔ Rudern) | ein / aus | Video (Vorschlag im Plan) |
| /LE540/ | Tempo-Variante 3-2 | aus | aus / ein (Sek. runter 1–5, Pause unten 0–5) | Video |
| /LE550/ | Signal vor Ende | 1 Min vorher | aus / 30 s / 1 Min / 2 Min | eigene Ergänzung |
| /LE560/ | Vorwochenvergleich anzeigen | ein | ein / aus | Video |

### 7.7 Schockmethode

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE610/ | Max. Schock-Einheiten pro Woche | 2 | 0–2 (Warnung darüber) | Video |
| /LE620/ | Schock-Übung je schwerem Tag | Mo: Jumpsquats; Sa: explosive Liegestütze | Jumpsquats / explosive Liegestütze / Niedersprung / keine | Video |
| /LE630/ | Sätze × Wiederholungen | 5 × 5 (Ziel) | Sätze 3–5, Wdh. 3–5 | Video |
| /LE635/ | Pause zwischen Schock-Sätzen | 90 s | 60–120 s | Video (1–2 Min) |
| /LE640/ | Wochen Grundlagenarbeit bis Freischaltung Niedersprung | 6 Wochen | 2–16 Wochen | Video („einige Wochen"); Zahl eigene Ergänzung |
| /LE645/ | Niedersprung Stufenhöhe (Hinweis) | 30 cm | 20–50 cm | Video |
| /LE650/ | Erleichterung explosive Liegestütze | aus | aus / Hände auf Sofa / Hände auf Bank | Video |

### 7.8 Progressionen

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE710/ | Aktuelle Stufe je Übung | aus Ersteinrichtung | Stufen der Bibliothek (/LF402/–/LF406/) | Video |
| /LE720/ | Schwelle „Stufe hoch" vorschlagen | Max ≥ 15 sauber | 8–30 Wdh. / aus | eigene Ergänzung |
| /LE730/ | Schwelle „Stufe runter" vorschlagen | Max < 5 | 1–8 Wdh. / aus | Video (unter 5 Liegestütze am Boden) |
| /LE750/ | Eigene Übungen/Stufen | keine | frei | eigene Ergänzung |

### 7.9 Deload

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE810/ | Deload alle N Wochen | 4 | 3–8 / aus | Video |
| /LE820/ | Volumenfaktor in Deload-Woche | 50 % | 30–80 % | Video |
| /LE825/ | Reduzierte Größen | Satzanzahl verteilt, Anzahl Leitern, Dichteblock-Dauer, Schock-Sätze | je Größe ein/aus | eigene Ergänzung |

### 7.10 Selbsteinschätzung und Warnungen

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE830/ | Warnung zwei schwere Tage hintereinander | ein | ein / aus | Video (Wellenprinzip) |
| /LE835/ | Warnung > 2 Schock-Einheiten/Woche | ein | ein / aus | Video |
| /LE840/ | Warnung kein Ruhetag | ein | ein / aus | Video |
| /LE845/ | Warnung schwerer Tag/Schock an Fremdtermin-Tag | ein | ein / aus | eigene Ergänzung |
| /LE850/ | Warnung bei 0 Wdh. in Reserve | ein | ein / aus | Video (nie bis Muskelversagen) |
| /LE855/ | Reserve-Abfrage nach Einheiten | ein | aus / ein | Video (1–3 Wdh. in Reserve) |
| /LE860/ | Schwelle Gelenk-Skala für Hinweis | ≥ 4 | 2–5 | eigene Ergänzung (Skala 1–5: Video-Plan) |
| /LE865/ | Gelenk-Abfrage-Zeitpunkt | Ruhetag + Wochenauswertung | Ruhetag / täglich / Wochenauswertung / aus | eigene Ergänzung |
| /LE870/ | Zeitpunkt Wochenauswertung | Sonntag 20:00 | beliebiger Tag + Uhrzeit | eigene Ergänzung |

### 7.11 Anzeige, Sprache, Theme

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE880/ | Sprache | Systemsprache, sonst Deutsch | Deutsch / Englisch (Wunsch) | eigene Ergänzung |
| /LE885/ | Design | System folgen | hell / dunkel / System | eigene Ergänzung |
| /LE890/ | Große Tasten-Modus | ein | ein / aus | eigene Ergänzung |
| /LE895/ | Händigkeit (Lage der Hauptaktionen) | rechts | links / rechts | eigene Ergänzung |
| /LE900/ | Farben der Tagestypen | rot/orange/grün/grau-blau (wie PDF) | vorgegebene Paletten inkl. farbenblind-freundlich | eigene Ergänzung |
| /LE905/ | Hinweistexte Erholung (Protein/Schlaf) anzeigen | ein | ein / aus | Video |

### 7.12 Daten, Export, Backup

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE910/ | Exportformat Standard | JSON | JSON / CSV | eigene Ergänzung |
| /LE915/ | Exportumfang | alles | alles / Zeitraum / nur Protokolle | eigene Ergänzung |
| /LE920/ | Backup-Erinnerung | monatlich | aus / wöchentlich / monatlich | eigene Ergänzung |
| /LE925/ | PDF-Wochenexport: Inhalt | alle 7 Tage, Notizlinien ein | Tage wählbar; Notizlinien ein/aus; leer oder mit eingetragenen Werten | eigene Ergänzung (Layout: Video-Plan) |
| /LE930/ | Alle Daten löschen | – | Aktion mit doppelter Bestätigung | eigene Ergänzung |

### 7.13 Benachrichtigungen und Ruhezeiten

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE940/ | Satz-Erinnerungen aktiv | ein | ein / aus | Video (Prinzip „über den Tag verteilt") / Erinnerung eigene Ergänzung |
| /LE942/ | Zeitfenster für Erinnerungen | 07:00–08:00 (nach dem Aufstehen), 11:30–12:30 (vor dem Mittag), 15:00–16:30 (Nachmittag), 18:00–19:00 (vor dem Duschen/Abend) | 1–8 Fenster, je Wochentag oder Werktag/Wochenende getrennt | Video (Tageszeiten); Uhrzeiten eigene Ergänzung |
| /LE944/ | Nachtruhe (keine Erinnerungen) | 22:00–07:00 | beliebige Zeitspanne | eigene Ergänzung |
| /LE946/ | Weitere Ruhezeiten (z. B. Arbeit/Meetings) | keine | beliebig viele, je Wochentag | eigene Ergänzung |
| /LE948/ | Verteilungsstrategie Erinnerungen | gleichmäßig über Fenster | gleichmäßig / feste Uhrzeiten / nur Hinweis morgens | eigene Ergänzung |
| /LE950/ | Ton | ein | ein / aus / Tonauswahl | eigene Ergänzung |
| /LE952/ | Vibration | ein | ein / aus / Muster kurz-lang | eigene Ergänzung |
| /LE954/ | Lautstärke Timer-Signal | Systemlautstärke | System / eigene Stufe 1–10 | eigene Ergänzung |
| /LE956/ | Morgen-Hinweis Tagesprogramm | ein, 07:00 | aus / Uhrzeit | eigene Ergänzung |
| /LE958/ | Erinnerungen in Deload-Woche | reduziert entsprechend Volumen | normal / reduziert / aus | eigene Ergänzung |
| /LE960/ | Bildschirm während Timer anlassen | ein | ein / aus | eigene Ergänzung |
| /LE962/ | Pausentimer-Ende-Signal | Ton + Vibration | Ton / Vibration / beides / nichts | eigene Ergänzung |
| /LE964/ | Schlummerdauer „später" bei Erinnerungen | 30 Min | 15–120 Min | eigene Ergänzung |

### 7.14 Flexible Fremdeinheiten

| ID | Name | Standardwert | Wertebereich | Quelle |
|---|---|---|---|---|
| /LE970/ | Flexible Fremdeinheiten aktiv | ein | ein / aus | eigene Ergänzung |
| /LE972/ | Aktivitätsarten (Vorlagen) | Schwimmen, Radfahren, Laufen, Wandern/Spazieren, Sonstiges | beliebig viele anlegen/ändern/löschen | eigene Ergänzung |
| /LE974/ | Belastungsprofil je Aktivitätsart | Standardprofile (z. B. Radfahren: Beine mittel–hoch) | je Bereich Beine / Drücken / Ziehen-Schultern / Rumpf / Ausdauer: keine, leicht, mittel, hoch | eigene Ergänzung |
| /LE975/ | Standarddauer je Aktivitätsart | 45 Min | 5–480 Min | eigene Ergänzung |
| /LE976/ | Puffer vor / nach Fremdeinheit (keine Satz-Erinnerungen) | 60 Min vor / 0 Min nach | 0–300 Min vor, 0–180 Min nach, je Art | eigene Ergänzung |
| /LE977/ | Skala für Intensität | leicht / mittel / hart | leicht-mittel-hart / Anstrengung 1–10 | eigene Ergänzung |
| /LE978/ | Nachfrage nach geplanter Einheit („fand statt?") | ein, 30 Min nach Ende | aus / 0–180 Min | eigene Ergänzung |
| /LE980/ | Hinweis bei Belastungskonflikt mit Tagesprogramm (/LF524/) | ein | ein / aus | eigene Ergänzung |
| /LE981/ | Verhalten bei „Heute: Fremdeinheit“ (/LF526/) | automatisch absenken | automatisch absenken / nur Vorschlag / nichts | eigene Ergänzung (Wunsch des Auftraggebers 14.11.2026) |
| /LE982/ | Harte Fremdeinheit zählt als „schwerer Tag" für Warnung zwei Tage hintereinander | ein | ein / aus | eigene Ergänzung |
| /LE984/ | Fremdeinheit verhindert Status „Ruhetag" ab Intensität | hart | nie / mittel / hart | eigene Ergänzung |
| /LE985/ | Absenkung des Tagestyps je Aktivitätsart | Schwimmen 1, Radfahren 1, Laufen 1, Sonstiges 1, Wandern/Spazieren 0 Stufen | 0–2 Stufen je Aktivitätsart | eigene Ergänzung |
| /LE986/ | Untergrenze Tagestyp bei automatischer Absenkung | leicht | leicht / Ruhe | eigene Ergänzung |
| /LE987/ | Absenkung auch für im Voraus geplante Einheiten | ein | ein / aus | eigene Ergänzung |
| /LE988/ | Erholungshinweis bei harter Einheit an Ruhetag/Deload-Woche | ein | ein / aus | eigene Ergänzung |
| /LE990/ | Fremdeinheiten in Deload-Woche zählen zur Wochenbelastung | ein | ein / aus | eigene Ergänzung |
| /LE991/ | Pause: Deload-Zähler und Niedersprung-Wochen | pausieren | pausieren / weiterzählen | eigene Ergänzung |
| /LE993/ | Wiedereinstieg-Vorschlag nach Pause | ein | ein / aus | eigene Ergänzung |
| /LE995/ | Staffelung Wiedereinstieg nach Pausenlänge | bis 3 Tage: unverändert; 4–10 Tage: 75 % Volumen; über 10 Tage: 50 % Volumen + neuer Max-Test (Annahme) | Schwellen in Tagen und Prozent frei wählbar | eigene Ergänzung |
| /LE992/ | Stoppuhr: Bildschirm anlassen | aus | ein / aus | eigene Ergänzung |
| /LE994/ | Strecke erfassen | aus | aus / ein (km bzw. m) | eigene Ergänzung |
| /LE996/ | Fremdeinheiten im PDF-Export der Woche anzeigen | ein | ein / aus | eigene Ergänzung |
| /LE997/ | Reduzierter Modus: Standardfaktor | 75 % | 25–100 % | eigene Ergänzung |
| /LE998/ | Warnungen während Pause | aus | aus / ein | eigene Ergänzung |

---

## 8. Offene Punkte

| ID | Offener Punkt | Klärung bis |
|---|---|---|
| /OP010/ | **Mindest-Android-Version** und Zielversion; Unterstützung von Tablets und Querformat. | Pflichtenheft |
| /OP020/ | **Berechtigungen:** Benachrichtigungsberechtigung (ab neueren Android-Versionen explizit), **exakte Alarme** für Timer/Erinnerungen, Vordergrunddienst für laufende Timer, Neustart-Empfang. Verhalten, wenn der Nutzer Berechtigungen verweigert. | Pflichtenheft |
| /OP030/ | **Akku-Optimierung/Doze und herstellerspezifische Energiesparmodi:** Wie wird die Zuverlässigkeit (/LQ010/) sichergestellt; soll die App zum Ausnehmen von der Akku-Optimierung auffordern? | Pflichtenheft |
| /OP040/ | **Genaue Boxzeiten** (Beginn/Ende Mi und Fr) und gewünschte Pufferzeit – Standardwerte 19:00–20:30 und 120 Min sind Annahmen. | Auftraggeber |
| /OP050/ | **Konkrete Standard-Zeitfenster** für verteilte Sätze an Werktagen und am Wochenende (Arbeitszeiten?). | Auftraggeber |
| /OP060/ | **Standard N Wochen bis Niedersprung-Freischaltung** (Video: „einige Wochen"; angenommen 6). | Auftraggeber |
| /OP070/ | **Mehr als zwei schwere Tage:** Konfiguriert der Nutzer 3 schwere Tage, würde die Schock-Grenze (max. 2×/Woche) überschritten. Entfällt am dritten Tag die Schockmethode automatisch oder wird nur gewarnt? | Auftraggeber |
| /OP080/ | **Wochenauswertung Fr–So:** Der bisherige Plan wertet am Ruhetag (Do) nur Mo–Mi aus; eine Auswertung für Fr–So fehlt im Ausdruck. Zeitpunkt der Gesamtauswertung (Vorschlag So 20:00) bestätigen. | Auftraggeber |
| /OP090/ | **Standard-Schwellen für Progression** („Stufe hoch" bei Max ≥ 15) und Zahlenwerte der wachsenden Leiterpause sind nicht aus dem Video belegt. | Auftraggeber |
| /OP100/ | **Kniebeugen-Anteil:** Sollen Kniebeugen standardmäßig an- oder ausgeschaltet sein; zählen Bulgarian Split Squats im Dichteblock als Beinvolumen? | Auftraggeber |
| /OP110/ | **Sonntags-Dichteblock:** Startet der Wechsel Liegestütze/Rudern mit Liegestützen; was gilt bei Klimmzügen statt Rudern? | Auftraggeber |
| /OP120/ | **Verhalten bei verpassten Tagen** (Krankheit/Urlaub): Woche verschieben, Tag nachholen oder einfach auslassen? Einfluss auf Deload-Rhythmus und Niedersprung-Zählung. | Auftraggeber |
| /OP130/ | **Ziehen ohne Klimmzugstange:** Liegt eine Stange vor? Davon hängen Standardvariante und oberste Sprosse (1–3 vs. 1–5) ab. | Auftraggeber |
| /OP140/ | **Format und Umfang des PDF-Exports** (leerer Ausdruck zum Ausfüllen vs. Protokoll mit Werten; A4). | Auftraggeber |
| /OP150/ | **CSV-Struktur und Importregeln** (Dublettenbehandlung, Zusammenführen vs. Ersetzen). | Pflichtenheft |
| /OP160/ | **Wearables/Smartwatch-Signal** für Timer und Erinnerungen – erwünscht in späterer Version? | Auftraggeber |
| /OP170/ | **Englische Übersetzung:** Wer übersetzt/prüft Fachbegriffe (z. B. „Grease the Groove", „Deload")? | Auftraggeber |
| /OP180/ | **Datenschutzhinweis/Haftungsausschluss** (kein Medizinprodukt) – Text und Anzeige beim ersten Start. | Auftraggeber |
| /OP190/ | **Widget-Umfang** und Abhaken direkt aus dem Widget (Wunsch) – technische Machbarkeit. | Pflichtenheft |
| /OP200/ | **Verteilung ins Gerät** (nur Eigeninstallation oder Veröffentlichung in einem Store) – beeinflusst Berechtigungsfragen. | Auftraggeber |
| /OP210/ | **Aktivitätsarten:** *Geklärt 14.11.2026:* außer dem Boxen (festes Training mit festem Trainingspartner) wird **völlig unregelmäßig** je nach Wetter und Laune z. B. Schwimmen und Radfahren betrieben. Offen: Belastungsprofile der Standardarten und weitere Sportarten. | Auftraggeber |
| /OP220/ | **Wirkung auf Planung:** *Geklärt 14.11.2026:* Meldet der Nutzer „heute Radfahren/Schwimmen“, **senkt die App den Tagestyp automatisch** (/LF526/), mit Rückgängig. Offen: Stufenzahl je Sportart (angenommen 1). | Auftraggeber |
| /OP230/ | **Health Connect / Fitness-Apps:** *Geklärt 14.11.2026:* nicht gewünscht, entfällt (Anforderung gestrichen). | erledigt |
| /OP240/ | **Häufigkeit/Belastungsgrenze:** *Geklärt 14.11.2026:* **keine Warngrenze**; der Nutzer entscheidet nach Körpergefühl selbst über Pause oder Reduktion, z. B. bei Krankheit (/LF530/, /LF550/–/LF556/). | erledigt |
| /OP250/ | **Wegfallende Inhalte bei Absenkung:** *Geklärt 14.11.2026:* Inhalte **entfallen**, kein Verschieben, kein Nachholen (/LF558/). Offen nur: Untergrenze der Schock-Einheiten pro Woche bei vielen Absenkungen – kein Mindestwert (Annahme). | erledigt |
| /OP260/ | **Pausenmodus:** Standardwerte für Staffelung beim Wiedereinstieg (/LE995/), Verhalten von Deload-Zähler und Niedersprung-Wochen; Umgang mit Pause am Wochenwechsel. Einfluss auf /OP120/ (verpasste Tage). | Auftraggeber |
| /OP270/ | **Boxen mit Trainingspartner:** *Geklärt 14.11.2026:* Bei Absage wird der Tagestyp **wieder angehoben** (/LF162/). Offen: Stufenzahl und Obergrenze (angenommen 1 Stufe, höchstens mittel) und welche Dichteblock-Übung an einem so angehobenen Tag gilt. | Auftraggeber |

---

## 9. Glossar

| Begriff | Erklärung |
|---|---|
| Dreckige Methode der Sowjets | Sammelbegriff aus dem Quellvideo für ein Körpergewichtstraining mit häufigen, submaximalen Sätzen, Leitern, Dichteblöcken, Wellen-Periodisierung und Schockmethode. |
| Grease the Groove (GtG) | Viele kleine, saubere Sätze über den Tag verteilt, weit vom Muskelversagen entfernt; die Bewegung wird „eingeschliffen". |
| Muskelversagen | Punkt, an dem keine weitere saubere Wiederholung möglich ist. Wird in dieser Methode grundsätzlich vermieden. |
| Max / Max-Test | Höchstzahl sauberer Wiederholungen einer Übung in der aktuellen Progressionsstufe am Stück. |
| Satzgröße | Wiederholungen pro Satz; Standard 50 % des Max. |
| Wiederholungen in Reserve (RIR) | Wie viele saubere Wiederholungen nach Satzende noch möglich gewesen wären. |
| Leiter / Sprosse | Satzfolge mit 1, 2, 3 … Wiederholungen bis zur obersten Sprosse; jede Stufe ist eine Sprosse. Eine Leiter 1–5 ergibt 15 Wdh. |
| Dichteblock | Festes Zeitfenster (Standard 15 Min) mit fester Satzgröße; Ziel ist, von Woche zu Woche mehr Sätze in derselben Zeit zu schaffen. |
| Wellen-Periodisierung | Planmäßiger Wechsel von schweren, mittleren, leichten Tagen und Ruhetagen innerhalb der Woche. |
| Schockmethode / Plyometrie | Explosive Sprung- oder Stoßübungen mit wenigen Wiederholungen und voller Pause (z. B. Jumpsquats, explosive Liegestütze, Niedersprung). |
| Niedersprung | Sprung von einer erhöhten Stufe (ca. 30 cm) mit sofortigem Abfangen bzw. Absprung; erst nach Grundlagenarbeit erlaubt. |
| Deload-Woche | Leichtere Woche (Standard alle 4 Wochen) mit halbem Volumen zur Erholung; danach neuer Max-Test. |
| Progression / Regression | Schwerere bzw. leichtere Variante einer Übung (z. B. Wand → Tisch → Boden → Füße erhöht). |
| Bulgarian Split Squat (BSS) | Einbeinige Kniebeuge mit hinterem Fuß auf erhöhter Fläche (Stuhl/Sofa). |
| Umgekehrtes Rudern | Ziehübung unter einem stabilen Tisch, Körper gerade, Brust zur Tischkante. |
| Tempo 3-2 | 3 Sekunden absenken, 2 Sekunden Pause in der unteren Position. |
| Fremdtermin | Nicht von der App geplanter Termin (hier: Boxtraining), der Erinnerungen und Belastungsplanung beeinflusst. |
| Flexible Fremdeinheit | Sport ohne festen Rhythmus (z. B. Schwimmen, Radfahren), spontan oder im Voraus eingetragen; beeinflusst Erinnerungen, Warnungen und Wochenbelastung. |
| Tagestyp-Absenkung | Automatisches Senken des Tagestyps (schwer → mittel → leicht) am Tag einer gemeldeten Fremdeinheit; mit Rückgängig. |
| Pausenmodus | Vom Nutzer gestartete Trainingspause (z. B. Krankheit, Urlaub) ohne Erinnerungen und ohne Wertung, optional mit Wiedereinstiegs-Vorschlag. |
| Belastungsprofil | Einstufung, welche Körperbereiche (Beine, Drücken, Ziehen/Schultern, Rumpf, Ausdauer) eine Aktivität wie stark belastet. |
| Pufferzeit | Zeitspanne vor einem Fremdtermin, in der keine Satz-Erinnerungen ausgelöst werden. |
| Ruhezeit | Vom Nutzer festgelegte Zeitspanne ohne Erinnerungen (z. B. Nacht, Arbeit). |
| Zählt nicht | Markierung eines Dichteblock-Satzes mit verkürztem Bewegungsumfang; wird nicht gewertet. |
| Lastenheft / Pflichtenheft | Lastenheft: Anforderungen des Auftraggebers (WAS). Pflichtenheft: Umsetzungsbeschreibung des Auftragnehmers (WIE). |
