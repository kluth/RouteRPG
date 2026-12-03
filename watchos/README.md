# Kilo Quest für Apple Watch

Eigenständige watchOS-App für Fahrpausen (watchOS 10+). Kein Android-Companion,
kein Konto oder Standort, kein Netzwerk. Apple Watch muss bereits kompatibel
eingerichtet sein; ein Pixel ersetzt bei der Apple-Watch-Einrichtung kein iPhone.
Kilo Quest für Android und der interne Play-Test bleiben unverändert.

- Fahr- und Pausentimer werden im Stand gestartet. Beide verwenden eine absolute
  Frist, die auch nach Schließen der App erhalten bleibt. Ein neues Fahrintervall
  beginnt nicht automatisch nach einer Pause.
- Optionale lokale Watch-Benachrichtigungen. Keine medizinischen Empfehlungen,
  Müdigkeitserkennung oder Freigabe zur Weiterfahrt.
- Optionale einmalige, lesende HealthKit-Abfrage für einen vorhandenen Pulswert
  (maximal 30 Minuten alt). Keine Live-Messung, kein Schreiben, keine Speicherung
  oder Übertragung. Die Abfrage erfolgt nur per Klick. Die App verwendet den Wert
  ausdrücklich nicht zur Berechnung der Pausen oder Bewertung der Fahrtüchtigkeit.
  HealthKit-Zugriff kann in den Systemeinstellungen widerrufen werden.
- Bedienoberfläche auf Deutsch und Englisch.

## Build und Test auf einem Mac

Benötigt Xcode mit watchOS-SDK und XcodeGen. Im Ordner dieser Datei:

```sh
swift test
xcodegen generate --spec project.yml
xcodebuild -project KiloQuestWatch.xcodeproj -scheme KiloQuestWatch \
  -destination 'generic/platform=watchOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

Der Simulator-Build benötigt kein Apple-Konto. Für die Installation auf einer
Watch das erzeugte Projekt in Xcode öffnen, ein Signing-Team setzen und prüfen,
dass die Bundle-ID zum Team gehört und die HealthKit-Capability aktiviert ist.
Für TestFlight ist ein Apple-Developer-Konto nötig.

Geräteprüfung im Stand: Fahr-/Pausenfrist nach App-Neustart, Benachrichtigung
bei inaktiver App, HealthKit erlauben/ablehnen, ohne/mit frischer Messung,
Ausblenden und keine Pulsanzeige nach Verlassen oder Hintergrund.
