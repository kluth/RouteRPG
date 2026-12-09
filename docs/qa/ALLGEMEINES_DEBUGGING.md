# Allgemeines Debugging für Kilo Quest

Für Abstürze, Hänger, Verbindungsfehler, Karten, Sprache, GPS, Android Auto, Wear OS und Reproduktionsfälle. Nur mit eigenen oder synthetischen Testdaten arbeiten. Keine Rohdaten in ein öffentliches Ticket kopieren.

| Problem | Erster Weg | Beleg |
| --- | --- | --- |
| App stürzt ab, friert ein, Start dauert ungewöhnlich lange | Play Console → Überwachen und verbessern → Android Vitals | Build, System, Crash/ANR und ggf. Stacktrace; bei sehr kleinen Testergruppen können Daten fehlen |
| Am Android-Handy live nachstellbar | Android Studio → Logcat, über USB oder vertrauenswürdiges WLAN | Filter auf die App; `tag:KiloDiag` im Diagnose-Debug-Build nach bewusstem Start zeigt feste Ereignisse ohne Nutzdaten |
| Geräteproblem ohne Rechner | Entwickleroptionen → Fehlerbericht erstellen | System- und Geräteprotokolle, deshalb vor Weitergabe prüfen; kein öffentlicher Anhang |
| Android Auto zeigt falschen Zustand oder Kartenansicht | Android Auto Desktop Head Unit (DHU), alternativ kontrollierter Gerätetest im Stand | Handy-Build, Host, Karte bereit/fehlgeschlagen, Verbindungs-/Lebenszykluszustand; normale Fahrt nicht für Bedienung verwenden |
| Pixel Watch: Timer, Alarm, Wiederöffnen oder Eingabe | Android Studio mit Wear-Emulator oder über WLAN-ADB an der Uhr | Wear-Build und isolierte App-/Systemmeldungen; keine automatisierte Weitergabe an das Handy |
| Längere Sitzung: Netzwerk, GPS, Karten, Bluetooth, Pakete, Sprache, Navigation | Technische Testsitzung in Kilo Quest, danach bereinigten Bericht prüfen | Geordnete Typen und relative Zeiten; der Core-Build zeichnet keine Reisedaten auf |
| Viele Testgeräte oder nicht nachstellbare nichtfatale Fehler | Firebase Crashlytics separat als Pilot prüfen | Noch nicht verbunden; braucht ein verifiziertes Projekt, eine reine Test-App, informierte Freigabe und Netzprüfung |

## Vorgehen pro Fehler

1. Nur ein konzentrierter Testfall: Build, Plattform und erwartetes Verhalten notieren. Uhr und Handy getrennt identifizieren, ohne IDs.
2. Niedrigste erforderliche Quelle verwenden. Keine API-Schlüssel, Standortverläufe, Konten, Netzwerknamen, Audio, Fotos, Vital- oder Kinderereignisse erfassen.
3. Ergebnis, Zeitpunkt relativ zum Start, Beobachtung und Logstatus getrennt erfassen: „kein Log vorhanden“ ist nicht „Log weist keinen Fehler auf“.
4. Eine technische Zusammenfassung reicht fürs öffentliche Ticket. Einen Gerätefehlerbericht wegen enthaltenen Systemdaten prüfen und nur privat teilen.
5. Die gesonderte private Testsitzung kann auf ausdrücklichen Wunsch einer erwachsenen Person die eigene Route anhängen. Der Core-Test kann das nicht.

## Firebase-Pilot: technische Grenze

- Kein Analytics, keine eigene Nutzer-ID, keine Reisepayloads, kein SDK im regulären Release. Firebase Crashlytics kann selbst Geräte-/App-Metadaten und Installationskennungen verarbeiten; deshalb nicht als anonym oder rein lokal bezeichnen.
- Vor der ersten Aktivierung Firebase-Owner-Projekt und eigene Android-Test-App verifizieren. SDK erst unter explizitem Pilot-Schalter und nur mit freigabefähiger, für erwachsene Testpersonen erklärter Datennutzung. Keine Browser-Anmeldung oder Produktion von dieser Datei aus.
- Defaults aus und kein Senden zuvor zurückgehaltener Berichte ohne geprüfte Nutzerentscheidung. Wenn alte, nicht freigegebene Berichte nicht zuverlässig von neuen getrennt werden können, kein Versand. Egress-Test vor Start/bei Widerruf/auf Kindgerät mit synthetischen Daten; keine Initialisierung oder Datenübertragung bei ausgeschaltetem Pilot. Deaktivieren muss auch neue Meldungen blockieren; bereits gesendete Daten bei Bedarf getrennt behandeln.
- Erste Pilot-Nutzlast ausschließlich feste Fehlerkategorie und technische Versionsinfos. Kein ursprünglicher Throwable-Text, keine URL, keine verschachtelte Exception, keine zusätzlichen SDK-Breadcrumbs. Absturz-/Hängerkennung von Android Vitals bleibt unabhängig.
- Nur verifizierter, zugriffsbeschränkter Firebase-Projektbereich. Keine Cloud-Einrichtung, Zustimmungsmaske oder Datenerhebung als umgesetzt darstellen, solange diese Abnahmen fehlen.

### Offizielle Dokumentation

[Android Vitals](https://support.google.com/googleplay/android-developer/answer/9859174) · [Logcat](https://developer.android.com/studio/debug/logcat) · [Gerätefehlerbericht](https://developer.android.com/studio/debug/bug-report) · [Android Auto DHU](https://developer.android.com/training/cars/testing/dhu) · [Wear-ADB](https://developer.android.com/training/wearables/get-started/debug-wifi) · [Firebase-Opt-in](https://firebase.google.com/docs/crashlytics/android/customize-crash-reports) · [Firebase-Datennutzung](https://firebase.google.com/docs/android/play-data-disclosure)
