# Geräteabnahme: Kilo Quest

Vorlage für **einen konkreten Abnahmelauf** zu [#5](https://github.com/kluth/RouteRPG/issues/5). Kopie anlegen und nur ausgeführte Fälle bewerten. Eine grüne CI ersetzt keine Geräteabnahme.

## Testaufbau

| Feld | Eintrag |
|---|---|
| Datum / Fall-ID | |
| App-Version und Versionscode je Gerät | |
| Commit und Installationsquelle je Gerät (Play Core Test / getrenntes Debug / sonstige) | |
| Handy A / Handy B / Uhr: Modell und Systemversion | |
| Android Auto: Host-Version, Fahrzeug-Display oder DHU (klar unterscheiden) | |
| Testbedingungen: Stand, synthetische Route, Rollenzuordnung, offline/online, Audioausgabe | |

Nur im Stand prüfen. Für Navigation eine synthetische Route bzw. ein kontrolliertes Replay verwenden. Kein echter Standortverlauf, keine Kontodaten, Geräte-IDs oder Rohlogs ins öffentliche Repository. Debug und Play-Version nicht mischen, ohne den genauen Build auf beiden Geräten zu notieren. Keine bestehende Play-Installation für den Test löschen.

## Testfälle

| Fall | Schritt | Soll | Ist / Wiederholungen | Ergebnis |
|---|---|---|---|---|
| BT-01 | Zwei Testgeräte koppeln; einen Versuch ablehnen, erneut koppeln und passende Rolle bestätigen. Rollen Beifahrer und Kind getrennt prüfen. | Bei Ablehnung keine Reise-/Spieldaten; nach Bestätigung nur die Daten der bestätigten Rolle. | | |
| BT-02 | Im Kindermodus Bluetooth trennen, dann wieder verbinden. Eine alte Anzeige oder ein verspätetes Ereignis bewusst beobachten. | Lokales Spiel bleibt verfügbar; alte Fahrtdaten nicht als live anzeigen. Nach Wiederverbindung erst frische Daten der aktuellen Sitzung und Rolle übernehmen. | | |
| NAV-01 | Mit synthetischem Replay zunächst verlässliche, dann fehlende oder unplausible Spurdaten prüfen; verspätete/ungeordnete Positionsdaten getrennt vermerken. | Ohne verlässliche Spurdaten nur normaler Abbiegehinweis. Eine alte Position darf nicht zur nächsten Kreuzung springen. Anzeige und Ansage getrennt bewerten. | | |
| AUTO-01 | Android Auto im Stand starten und Verhalten bei Verbindungsverlust prüfen. Quelle des Pakets und Host notieren. | Anzeige und Ansage passen zum getesteten Manöver; keine falsche Spur, keine als aktuell ausgegebenen alten Angaben. Sichtbarkeit separat vom Verhalten bewerten. | | |
| WEAR-01 | Pausenstatus auf der Uhr öffnen; mit größerer Schrift und TalkBack wiederholen, nach Hintergrund-Rückkehr nochmals prüfen. | Status und verbleibende Zeit sind verständlich; keine versehentliche Timeränderung durch Aufruf oder Rückkehr. Geprüfte Einstiege nennen. | | |
| WEAR-02 | Wear OS Build 20 (`0.1.7-wear`): Uhr im Stand, Sprache Deutsch, TalkBack an, Pausenerinnerungen aus. Bei laufender Pause von der Kachel aus das reine Anzeige-Cockpit öffnen. Bei 5–10 Sekunden Restzeit den TalkBack-Fokus auf die Restzeit setzen und ohne weitere Eingabe über den Ablauf hinaus dort bleiben. | Während des Countdowns keine automatische Ansage jedes Sekundentakts und kein wiederholtes Springen des Fokus. Nach Ablauf ist „Keine aktive Pause“ beim Navigieren lesbar; Restzeit, Endzeit und Fortschritt sind dann nicht mehr fokussierbar. „Zum Pausenplaner“ bleibt erreichbar. Automatische Ansage beim Wechsel separat beobachten; deren Zustellung kann je Wear-OS-/TalkBack-Version abweichen. | | |
| WEAR-03 | Wear OS Build 20 (`0.1.7-wear`): im Stand längere Pause starten, Cockpit öffnen und Endzeit sowie Restzeit notieren (idealerweise am Nachmittag). Über die Systemeinstellung zwischen 12- und 24-Stunden-Format wechseln, ohne Uhrzeit oder Zeitzone zu verstellen. Vor Ablauf zurückkehren. Falls die Einstellung nicht verfügbar ist, als nicht ausgeführt markieren. | Die gleiche Endzeit erscheint im neuen Systemformat. Die Restzeit nimmt nur um die tatsächlich verstrichene Zeit ab; kein Neustart, keine Verlängerung und keine zweite Pause. Beim Ablauf wechselt das Cockpit normal zum Leerlauf. | | |
| AUD-01 | Erste Aufgabe vorlesen lassen, danach weitere. Clip und lokale Geräte-TTS, falls im Build vorhanden, getrennt prüfen. | Kein automatisches Vorlesen aus dem geprüften Ablauf; Zeit vom Tippen bis zum ersten hörbaren Wort erfasst. | | |
| AUD-02 | „Bildschirm-Pause“ während der Aufgabe wählen und danach fortsetzen. | Pause reagiert; Spielfortschritt bleibt erhalten. | | |

Ergebnis je Fall: **bestanden**, **fehlgeschlagen**, **blockiert** oder **nicht geprüft**. Wiederholungen als erfolgreiche/gesamte Versuche bzw. für einen Fehler als Auftreten/Versuche angeben; nicht ohne Angabe zwischen beiden wechseln.

### Audiomessung (falls durchgeführt)

| Fall / Versuch | Gerät und Build | Clip oder lokale TTS | Kalt- oder Folgestart | Tippen (Testzeit) | Erstes hörbares Wort (Testzeit) | Differenz / kein Ton |
|---|---|---|---|---|---|---|
| | | | | | | |

Relative Zeit ab Testbeginn genügt. Messmethode und Audioausgabe notieren. Zielwerte als Messziele, nicht als bestandene Geräteprüfung melden. Nicht beobachtbare Messung als solche markieren.

## Fehlerbeleg und Entscheidung

| Feld | Eintrag |
|---|---|
| Fall-ID, Prüfschritt, Auswirkung | |
| Beobachtung (Anzeige/Ansage), erwartet vs. tatsächlich | |
| Logbefund getrennt: auffällig / geprüft unauffällig / nicht vorhanden | |
| Zeitbezug zwischen Beobachtung und Log, nur bereinigter Auszug falls nötig | |
| Ursache: bestätigt / vermutet / unbekannt; Beleg bzw. Folgetest | |
| Entscheidung und Fix-Build für Nachtest | |

**Release-Blocker:** Empfehlung der falschen Spur am betroffenen Manöver oder eine Spur-Empfehlung trotz unzuverlässiger Daten, optisch oder akustisch. Unauffällige bzw. fehlende Logs ändern diese Einordnung nicht. Beobachtete veraltete Fahrtdaten getrennt von einem vermuteten verspäteten Callback festhalten; nicht aus der Anzeige allein auf die Ursache schließen. Ein nicht ausgeführter Gerätefall ist kein bestandener Fall.
