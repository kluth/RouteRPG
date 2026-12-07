# Routenursprung vor dem Start: QA-Nachweis

Betrifft #265 (Handy und Android Auto im Stand). Testplan, kein implementiertes Verhalten und keine Designfreigabe. Daten und Positionen vollständig synthetisch; keine echten Reisen, Rechteänderungen oder Anfragen an produktive Anbieter.

## Beobachteter Ausgangspunkt

Im ausgelieferten Android-Quellstand `3447977e5e48fbfac25a48468214e6116e6f58d4` führt `NavController.startLocationUpdates` die zuletzt bekannte GPS-Position und neue Ereignisse an denselben Handler. Im inaktiven Zustand übernimmt `onLocation` die Koordinaten ohne die Messzeit oder horizontale Genauigkeit zu behalten. `calculateRoute` prüft die Position auf null, kopiert sie vor Start des Jobs und veröffentlicht das Ergebnis in dessen Erfolgszweig. Das Angebot „Start“ in `car/NavScreen.kt` prüft nur, ob eine Route vorhanden ist; die Startmethode prüft das ebenfalls. Diese Quellbefunde, keine Geräte-Reproduktion, sind unabhängig von der Prüfung verspäteter Fixes *während* aktiver Führung.

Referenzen: [Android Location](https://developer.android.com/reference/android/location/Location#getElapsedRealtimeNanos()), [Android LocationManager](https://developer.android.com/reference/android/location/LocationManager#getLastKnownLocation(java.lang.String)). Ein gespeicherter Fix ist nicht automatisch falsch; seine Messzeit kann aber alt sein. Verglichen wird mit der monotonen Uhr desselben Boots, nicht mit Empfangszeit oder Kalenderzeit. Der horizontale Genauigkeitsradius ist eine Schätzung, kein Nachweis für eine bestimmte Straße oder Spur.

## Automatisierte Prüffälle (Vorschlag, noch nicht ausgeführt)

Instrumentiere denselben echten Controller, mit steuerbarer Uhr und zählendem, lokalem Testadapter für die Routing-Antworten. Prüfe getrennt: Aufruf des Adapters, öffentlich sichtbare Routenidentität, Start, Sprachereignis. Zufällige Stoppdaten und Live-Abfragen deaktivieren. Alters- und Radiusgrenzen sind zunächst injizierte Testparameter, keine Produktkalibrierung.

| Fall | Eingabe | Erwartung im Kandidaten |
| --- | --- | --- |
| ORIGIN-01 | Fix aus dem letzten bekannten Standort ist älter als die Grenze; Empfang ist „jetzt“ | Kein Routingaufruf aus diesem Fix. Keine alte Vorschau als aktuell und kein Start. |
| ORIGIN-02 | Neue Zustellung eines alten, zukünftigen oder unvollständigen Messzeitpunkts | Kein Ersatz durch Empfangszeit. Ein ungeeigneter Fix kann keinen brauchbaren Ursprung herstellen. |
| ORIGIN-03 | Gute Zeit, aber fehlender, nicht endlicher, negativer oder zu großer Genauigkeitsradius | Kein aktueller Routenursprung. Test auch mit frischem präzisem Kontrollfix; der lässt die normale Planung zu. |
| ORIGIN-04 | Bauchgefühl „steht“ bei Geschwindigkeit null, aber ohne verlässliche Position | Kein Freigabesignal. Die Standortprüfung ist getrennt von etwaigen Stand-Checks des Hosts. |
| ORIGIN-05 | Gültiger Live-Ursprung, Route rechnet; Ziel B gewählt, dann antwortet A nach B | B bleibt sichtbar und startbar. A ersetzt weder Route, Spurhinweise noch Status und konsumiert keinen eventuell erlaubten Start für B. Separate Ausführung: Antwort A kommt nach Abbruch/Sperren der Sitzung. |
| ORIGIN-06 | Gültige Route geplant; die Position ist bei der tatsächlichen Startaktion nicht mehr verwendbar | Alte Live-Vorschau darf nicht ungeprüft zur Führung werden. Ohne neue brauchbare Position kein Start, keine Startansage. Neuer passender Fix ist die Positivkontrolle. |
| ORIGIN-07 | Explizit gewählter Planungsstart beziehungsweise Öffnen eines gespeicherten Pakets | Nicht als Live-GPS umdeuten. Vorschau ohne Live-Fix bleibt in der vorgesehenen Planungsfunktion möglich; nicht mit einer Freigabe zur aktuellen Live-Führung verwechseln. |

Für die zeitlichen Grenzwerte jeweils `Grenze − 1`, `Grenze`, `Grenze + 1` testen und Inklusivität im Kandidaten offen deklarieren. Bei einer verspäteten Antwort auch deren Fehlerpfad prüfen: kein Überschreiben des neuen Erfolgsstatus. Die Gültigkeit einer Route nach längerer Rechnung darf nicht einfach davon abhängen, dass überhaupt ein neuer Fix eingetroffen ist: Startbezug muss im Abschluss- und Startpfad separat geprüft werden; der zulässige Ortsunterschied ist vor Produktumsetzung festzulegen.

## Getrennte Geräteabnahme

Zuerst auf einem stehenden Android-Testgerät, danach im Android-Auto-Test-Host. Dokumentiere Build, Gerät/Host, Fix-Herkunft, Alter und Genauigkeit als synthetische Werte, UI-Zustand und ob eine Route wirklich startete. Stoppe vor Ansagen oder Führungsaktivität auf einer echten Fahrt. Keine neue visuelle, akustische oder haptische Rückmeldung an Fahrer ohne genehmigtes Konzept. Das Originalverhalten und die Tests zum aktiven Spurenwechsel bleiben getrennte Regressionen.
