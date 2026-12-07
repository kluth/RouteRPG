# Wear OS: Laufende Rast und Uhrwechsel auseinanderhalten

QA-Entwurf zu #62 und #197, kein produktiver Fix. Bezug: signierter Quellstand `68b044520a8d114f44c368198e84380199e873a1`. Der bestehende Planer, das Cockpit und die RTC-Erinnerung verwenden Kalenderzeit und vorhandene Start-/Endwerte. Ein synthetischer Test des bestehenden Rechenwegs zeigte bereits, dass eine abgelaufene Rast nach Rückstellung wieder aktiv erscheinen kann. Kein Nachweis auf einer physischen Uhr.

## Isolierter Modellvertrag

- Zeitgeber für die Restdauer ist [elapsedRealtime](https://developer.android.com/reference/android/os/SystemClock#elapsedRealtime()), der seit dem Systemstart monoton läuft und Schlaf mitzählt. Vorgeschlagene Boot-Kennung: [Settings.Global.BOOT_COUNT](https://developer.android.com/reference/android/provider/Settings.Global#BOOT_COUNT), öffentliche API ab 24; das Projekt setzt minSdk 30. Das tatsächliche Lesen und die Verlässlichkeit des Werts auf den Zieluhren müssen separat geprüft werden.
- Ein Eigentümer speichert einen zusammenhängenden, versionierten Datensatz: Timer-ID, Revision, Boot-Kennung, monotone Start- und Endzeit sowie Timerart. Leseansichten bleiben nebenwirkungsfrei. Boot-Wert explizit fehlend behandeln; niemals eine Standard-Null als gültigen Vergleich einsetzen.
- Kein Datensatz → kein Timer. Bekannte gleiche Boot-Kennung und gültige Zeitwerte → Restdauer aus monotonicEnd minus monotonicNow. Bei exaktem Ende oder später ist der Timer beendet. Werte über Boot-Grenzen werden nicht verglichen.
- Andere, fehlende oder nicht lesbare Boot-Kennung, Legacy-Eintrag, ungültige Daten oder nicht sicher rekonstruierbare Restdauer → unbekannt, nicht automatisch aktiv und nicht als neuer Alarm rekonstruieren. Nicht mit einem nachgewiesenen Ablauf verwechseln.
- Optionale lokale End-Uhrzeit separat aus aktueller Kalenderzeit und der geprüften Restdauer ableiten; Überlauf auslassen. Keine Rückkopplung in Restdauer und keine neue Anzeige ohne Konzeptfreigabe. Alte Timer-Callbacks dürfen keine Beendigung oder Meldung für eine neue Timer-ID bzw. Revision auslösen.

| Probe | Erwartung im Modell |
| --- | --- |
| Kalenderuhr vor- und zurückstellen, gleiche monotone Zeit | Restdauer identisch, abgelaufener Timer bleibt abgelaufen. |
| Zeitzone wechseln | Nur mögliche Anzeige-Repräsentation ändert sich; Laufzeit und Fälligkeit unverändert. |
| Schlaf über den Fälligkeitspunkt | Monotone Zeit läuft weiter; beim Lesen abgelaufen, selbst wenn kein Callback eintraf. |
| Prozessende und Neustart im selben Boot | Gleiche Timer-ID, Revision und restliche Zeit unabhängig von Kalenderwechsel. |
| Neuer Boot mit zufällig größerem elapsedRealtime | Der alte Countdown wird nicht wieder aktiv und kein Altalarm rekonstruiert. |
| Boot-Kennung fehlt, Lesezugriff scheitert oder negativer Wert | Unbekannt, kein Uhrzeit-Fallback. |
| Zeitpunkt am Start, eine Millisekunde vor Ende, genau am Ende; unplausible Daten und große Werte | Sauberer Wechsel ohne Überlauf. Legacy-Datensatz bleibt unbekannt. |
| Alter Alarm nach Neustart des Timers und nach Verlängerung | Außerhalb der aktuellen Timer-ID/Revision keine Meldung oder Datenänderung. |

Nächster Schritt: reiner Java-Test mit injizierter Uhr und Boot-Kennung. Danach separater Android-/Wear-Adapter-Test für Datensatz, Laufzeit und Alarmplanung; echte Watch-Standabnahme für Prozessneustart, Schlaf, Alarm und Reboot. Keine Änderungen an Ton, Vibration, Berechtigungen oder Hintergrundverhalten durch diesen Entwurf.
