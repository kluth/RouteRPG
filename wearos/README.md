# Kilo Quest für Pixel Watch / Wear OS

Eigenständige Android-App für Wear OS 3 (API 30) oder neuer. Kein Konto, keine
Netzwerkverbindung, keine Hintergrund-Pulsmessung. Fahrintervall und Pausendauer
sind einstellbar. Fristen überstehen einen App-Neustart. Optionale Hinweise
nutzen ungenaue Systemalarme, die sich verzögern können. Einstellungen wirken
beim nächsten Intervall; die App stoppt oder startet keine Fahrt automatisch.

Puls wird nur nach Antippen und Erlaubnis im Vordergrund abgefragt, bei
fehlendem Sensor angezeigt als nicht verfügbar. Kein Speichern oder Weitergeben.
Der Puls ändert nicht den Timer und bewertet keine Fahrtüchtigkeit. Vor dem
Start oder im Stand bedienen. Es gibt keine Kopplung mit Handy-Navigation.

## Build und Installieren

Aus dem Repo-Root mit JDK 21 und Android SDK 36:

```sh
./gradlew -p wearos assembleDebug lintDebug
```

Der Debug-Build ist eine separate, lokal signierte Watch-App
(`cloud.kluth.kiloquest.wear.debug`). Installierbar mit ADB-Debugging auf dem
Wear-OS-Gerät; nicht auf das Pixel-Handy installieren. Die Play-Version
verwendet `cloud.kluth.kiloquest` und benötigt separat den Wear-OS-Formfaktor,
Release-Signatur und zutreffende Play-Angaben für Gesundheitsberechtigungen.
Nichts an der vorhandenen Android-Testversion ändern, um das Debug-APK zu testen.

Timer-Logik ohne Android-SDK:
```sh
dest=$(mktemp -d)
javac -d "$dest" wearos/PausePlan.java wearos/PausePlanTest.java
java -cp "$dest" app.kiloquest.wear.PausePlanTest
```

Gerätetest im Stand: Timer über App-Neustart und Neustart der Uhr,
Erinnerung bei ausgeschaltetem Display, Puls erlauben/ablehnen,
Sensor-Kontakt prüfen und Ausblenden beim Verlassen der App.
