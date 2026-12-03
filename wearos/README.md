# Kilo Quest für Pixel Watch / Wear OS

Eigenständiger Offline-Pausentimer für Wear OS 3 (API 30) oder neuer. Fahrintervall und Pausendauer sind einstellbar. Fristen überstehen einen App-Neustart. Optionale Hinweise nutzen ungenaue Systemalarme, die sich verzögern können. Einstellungen wirken beim nächsten Intervall. Es gibt keine Kopplung mit Handy-Navigation.

Puls wird nur nach Antippen und Erlaubnis im Vordergrund abgefragt. Keine Speicherung, Übertragung oder Bewertung der Fahrtüchtigkeit. Der Puls ändert nicht den Timer. Nur im Stand bedienen.

## Build und Test

Aus dem Repo-Root mit JDK 21 und Android SDK 36:

```sh
./gradlew -p wearos assembleDebug lintDebug
dest=$(mktemp -d)
javac -d "$dest" wearos/src/main/java/app/kiloquest/wear/PausePlan.java wearos/PausePlanTest.java
java -cp "$dest" app.kiloquest.wear.PausePlanTest
```

Der Debug-Build ist eine separate Watch-App (`cloud.kluth.kiloquest.wear.debug`). Per WLAN-ADB auf der Uhr installieren, nicht auf dem Handy. Die Play-Version benötigt den Wear-OS-Formfaktor, Release-Signatur und zutreffende Play-Angaben für Gesundheitsberechtigungen.

Gerätetest im Stand: Timer nach App- und Watch-Neustart, Hinweis bei ausgeschaltetem Display, Puls erlauben oder ablehnen, Kontakt prüfen und Ausblenden beim Verlassen der App.
