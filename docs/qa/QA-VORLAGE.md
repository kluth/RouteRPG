# QA-Protokoll: Gerätekopplung, Schnitzeljagd, Spurhinweise (Vorlage zu Issue #5)

Gilt für das **exakt installierte Paket** (Build-Nummer und Installationsquelle eintragen). Funktionen aus anderen Branches sind nicht Teil dieses Builds. Nur **synthetische Routen**, keine Kontodaten, keine Rohlogs oder echten Standortverläufe in dieses (öffentliche) Repo; Logs bei Bedarf als kleiner, bereinigter Ausschnitt.

## Kopf (pro Durchlauf)
| Feld | Eintrag |
|---|---|
| Datum, Prüfer | |
| Gerät(e), Systemversion | |
| App-Build (versionName/versionCode) | |
| **Installationsquelle** | Play-Test / Debug / Sideload (bei Android Auto entscheidend: Sideload erscheint nur mit „Unbekannte Quellen“) |
| Route (synthetisch) | |

## Fälle
Jede Zeile: **Fall-ID**, Schritte, Soll, Ist, Wiederholungen (x von y), Auswirkung (blockiert Release? ja/nein), **Logbefund getrennt**: *unauffällig* / *auffällig* / *nicht vorhanden*. Ein unauffälliger Log ändert einen Blocker nicht.

| Fall-ID | Schritte | Soll | Ist | Wdh. | Auswirkung | Logbefund |
|---|---|---|---|---|---|---|
| K1 | Im Stand mit zwei Handys koppeln | Verbindung steht, Rollen stimmen | | | | |
| K2 | Kopplung ablehnen, erneut verbinden | Ablehnung sichtbar, danach Verbindung möglich | | | | |
| K3 | Bluetooth unterbrechen, wieder verbinden | Kinderansicht bleibt offline nutzbar; Fahrtdaten nach Frist (15 s) als „nicht aktuell“, nie als live; nach Wiederverbindung Rolle und frische Daten | | | | |
| S1 | Kindermodus Kaltstart: Tippen bis erstes hörbares Wort (Clip und Sprachausgabe getrennt ausweisen) | Messwerte, Ziel < 1 s Clip, < 3 s Sprachausgabe-Kaltstart (Messziel, keine Garantie) | | | | |
| S2 | Folgeaufgaben: Tippen bis erstes Wort | wie S1 | | | | |
| S3 | Bildschirm-Pause, Aufgabe überspringen | kein Fortschrittsverlust | | | | |
| L1 | Spurhinweis visuell, getrennt von akustisch | Spur passt zum Manöver; bei unzuverlässigen Daten gar keine Spur, nur normaler Abbiegehinweis | | | | |
| L2 | Spurhinweis akustisch | wie L1 | | | | |
| A1 | Android Auto im Stand | nur über erlaubte Templates; Verhalten notieren | | | | |
| W1 | Wear OS im Stand (getrennt von A1) | Bedienung nur im bestätigten Stand | | | | |
| W2 | Wear: echte Dateisystem- und Neustartprobe des Reisestempel-Speichers | kein zweiter Stempel nach unklarem Ausgang | | | | |

## Blockerregel
Eine **falsche Spuransage** blockiert den Release, auch ohne Logbefund. „Falsch“ heißt: Die genannte Spur passt nicht zur tatsächlichen Abbiegespur am richtigen Manöver, **oder** eine Spur wird trotz unzuverlässiger Daten genannt oder angezeigt. Visuell und akustisch getrennt prüfen.

## Bei vermutetem Plattformfehler
Ablauf unabhängig von der App nachstellen und den sicheren Rückfall (normaler Abbiegehinweis) verifizieren. Automatisierte GitHub-Actions-Tests werden getrennt geführt und ersetzen keine Gerätetests (Funk, Host-Oberfläche, Zeitmessung).

## Automatisiert vorab (ohne Gerät)
- Führung: Fortschritt nie rückwärts; ein einzelner ungenauer Fix neben einer parallelen Fahrbahn lässt den Fortschritt nicht nach vorn springen; ein Sprung wird nach drei passenden Fixes übernommen (`GuidanceRobustnessTest`).
- Veraltete Live-Daten: `LiveFreshnessTest` (15 s, nur während der Fahrt).
