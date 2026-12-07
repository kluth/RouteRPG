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
| BT-03 | Nur mit einem Build, der den Zustellbeleg aus [#3](https://github.com/kluth/RouteRPG/issues/3) enthält. Zwei gekoppelten Testgeräten getrennt einen Versuch mit gültigem Beleg und einen Verbindungsabbruch vor dem Beleg geben. Falls ein kontrollierter Testaufbau verfügbar ist, zusätzlich späten Beleg nach Fristablauf oder nach Wiederverbindung prüfen; sonst diesen Teil als nicht geprüft kennzeichnen. | „Zugestellt“ nur für den passenden Beleg der aktuellen Sitzung innerhalb der Frist. Bei Abbruch, spätem Beleg oder erneuter Kopplung keine angebliche Zustellung aus altem Zustand. Der harte Zeitgrenzfall gehört zusätzlich in einen Test mit kontrollierter Uhr; Handmessung ersetzt ihn nicht. | | |
| NAV-01 | Mit synthetischem Replay zunächst verlässliche, dann fehlende oder unplausible Spurdaten prüfen; verspätete/ungeordnete Positionsdaten getrennt vermerken. | Ohne verlässliche Spurdaten nur normaler Abbiegehinweis. Eine alte Position darf nicht zur nächsten Kreuzung springen. Anzeige und Ansage getrennt bewerten. | | |
| NAV-02 | Nur im Stand, kontrolliertes Replay am Handy und separat am Android-Auto-Host: erstes Rechtsmanöver bei ca. 180 m ohne Spurdaten, zweites Linksmanöver bei ca. 350 m mit eindeutig gültiger Spur. Vor Rechtsmanöver messen; erst dann Replay bis zum nächsten Linksmanöver fortsetzen. Normale Ansage ausreden lassen; optionalen Spurton erst nach einem weiteren akzeptierten Fix beurteilen. Separat widersprüchliche Pfeile oder mehrdeutige Zuordnung einspielen. | Zunächst nur normal rechts, keine Spurgrafik oder Spuransage vom zweiten Manöver. Nach bestätigt gewechseltem Manöver darf die passende linke Spur erscheinen und höchstens einmal nach der normalen Ansage ausgegeben werden. Bei Widerspruch bleibt nur der normale Hinweis. Sichtbares, gehörtes, Host, Ausgabeweg und installierten Build getrennt erfassen; fehlendes Gerät oder nicht beobachteter Zeitpunkt bleibt „nicht geprüft“. | | |
| NAV-03 | Nur im Stand, Android-Handy und Android-Auto-Host getrennt. Synthetisches Replay mit gültiger Spur für A, ohne Spur für B. Normale Ansage für A kontrolliert länger als zwei Sekunden belegt halten und währenddessen einen weiteren gültigen Fix vor A einspielen. Bei noch belegter Audioausgabe A passieren; anschließend Audio freigeben, dann einen gültigen Fix auf B einspielen. Kontrolllauf: Audio vor A freigeben und danach einen gültigen Fix noch vor A einspielen. Lokale TTS und vorhandenen Clip-Ausgabeweg getrennt testen, nicht verfügbare Wege markieren. | Die passende Spur für A ist trotz laufender normaler Ansage sichtbar, aber der optionale Spurton bleibt aus. Beim Wechsel zu B verschwindet die Spur; nach Freigabe des Tons wird kein Hinweis für A nachgeholt. Im Kontrolllauf wird der noch passende Hinweis höchstens einmal nach der normalen Ansage ausgegeben; für einen gelungenen Positivlauf muss er hörbar sein. Zeitpunkte von Fix, Anzeige und Audio getrennt protokollieren. | | |
| AUTO-01 | Android Auto im Stand starten und Verhalten bei Verbindungsverlust prüfen. Quelle des Pakets und Host notieren. | Anzeige und Ansage passen zum getesteten Manöver; keine falsche Spur, keine als aktuell ausgegebenen alten Angaben. Sichtbarkeit separat vom Verhalten bewerten. | | |
| WEAR-01 | Pausenstatus auf der Uhr öffnen; mit größerer Schrift und TalkBack wiederholen, nach Hintergrund-Rückkehr nochmals prüfen. | Status und verbleibende Zeit sind verständlich; keine versehentliche Timeränderung durch Aufruf oder Rückkehr. Geprüfte Einstiege nennen. | | |
| WEAR-02 | Wear OS Build 20 (`0.1.7-wear`): Uhr im Stand, Sprache Deutsch, TalkBack an, Pausenerinnerungen aus. Bei laufender Pause von der Kachel aus das reine Anzeige-Cockpit öffnen. Bei 5–10 Sekunden Restzeit den TalkBack-Fokus auf die Restzeit setzen und ohne weitere Eingabe über den Ablauf hinaus dort bleiben. | Während des Countdowns keine automatische Ansage jedes Sekundentakts und kein wiederholtes Springen des Fokus. Nach Ablauf ist „Keine aktive Pause“ beim Navigieren lesbar; Restzeit, Endzeit und Fortschritt sind dann nicht mehr fokussierbar. „Zum Pausenplaner“ bleibt erreichbar. Automatische Ansage beim Wechsel separat beobachten; deren Zustellung kann je Wear-OS-/TalkBack-Version abweichen. | | |
| WEAR-03 | Wear OS Build 20 (`0.1.7-wear`): im Stand längere Pause starten, Cockpit öffnen und Endzeit sowie Restzeit notieren (idealerweise am Nachmittag). Über die Systemeinstellung zwischen 12- und 24-Stunden-Format wechseln, ohne Uhrzeit oder Zeitzone zu verstellen. Vor Ablauf zurückkehren. Falls die Einstellung nicht verfügbar ist, als nicht ausgeführt markieren. | Die gleiche Endzeit erscheint im neuen Systemformat. Die Restzeit nimmt nur um die tatsächlich verstrichene Zeit ab; kein Neustart, keine Verlängerung und keine zweite Pause. Beim Ablauf wechselt das Cockpit normal zum Leerlauf. | | |
| WEAR-04 | Wear OS Build 20 (`0.1.7-wear`): Uhr im Stand, System-Displaytimeout notieren und ggf. mit Zustimmung Always-on und Gesten für den Test ausschalten. Bei einer 15-Minuten-Pause im Planer „Display max. 5 Min. anlassen“ wählen, zum Zifferblatt wechseln und vor fünf Minuten zum Planer zurückkehren. Separat erneut mit mehr als fünf Minuten Restzeit einschalten und im Planer bleiben. | Nach Rückkehr ist das normale Displaytimeout wieder aktiv und die Aktion zurückgesetzt. Im separaten Vordergrundversuch endet das Wachhalten nach höchstens fünf Minuten plus dem nächsten UI-Takt. Die ursprüngliche Pausen-Endzeit bleibt in beiden Fällen gleich. Im Leerlauf sowie im Fahrt-Countdown fehlt die Aktion. Displayverhalten getrennt von Erinnerungen prüfen; geänderte Systemeinstellungen danach zurücksetzen. | | |
| WEAR-05 | Wear OS Build 20 (`0.1.7-wear`), Uhr im Stand, Erinnerungen aus. In getrennten Läufen die vorhandene Pausen-Kachel und optional die eingerichtete Komplikation prüfen. Zuerst mit laufender Rast über den Einstieg das Cockpit öffnen. Danach zum Zifferblatt wechseln, bis die Rast abläuft, und über denselben Einstieg erneut öffnen. Separat im Planer manuell stoppen und denselben Einstieg wiederholen. Optional bei frischem App-Start wiederholen, ohne App-Daten zu löschen. | Laufende Rast öffnet das lesende Cockpit. Nach Ablauf öffnet der Einstieg den Planer mit abgelaufener Rast; nach manuellem Stopp den Planer ohne aktiven Timer. Keiner der beiden Einstiege startet oder verlängert eine Rast. Kachel und Komplikation sowie frischen oder bestehenden App-Task getrennt erfassen; falls nicht eingerichtet, als nicht geprüft markieren. | | |
| WEAR-06 | Wear OS Build 20 (`0.1.7-wear`), Uhr im Stand, TalkBack an, Erinnerungen aus. In getrennten Durchläufen die Restzeit um 1:01 / 1:00 / 0:59 neu fokussieren. Für Deutsch und Englisch getrennt notieren, welcher sichtbar beobachtete Wert beim Fokus gesprochen wurde. Uhrzeit nicht verstellen. | Kurz vor und nach der Grenze werden die aktuell fokussierten Minuten und Sekunden in der gewählten Sprache richtig angesagt. Bei 1:00 keine null Sekunden, bei 0:59 keine null Minuten. Verpassten Sekundentakt als „nicht beobachtet“ erfassen; nicht mit dem getrennten Test für automatische Ansagen beim Ablauf (WEAR-02) vermischen. | | |
| WEAR-07 | Wear-Kandidat 1012 (`0.1.112-wear`), kleine runde Uhr im Stand, größte verfügbare Systemschrift; Deutsch und Englisch getrennt. Längste vorhandene Rastdauer im Planer sowie im Cockpit öffnen. Anschließend Erinnerungen aus und TalkBack an: Kopfzeile im Planer bzw. Restzeit im Cockpit ab etwa 1:05 einmal fokussieren, bis unter 1:00 nicht berühren, danach erneut fokussieren. | `m:ss` bleibt einzeilig, vollständig sichtbar und vom runden Rand frei; alle Aktionen bleiben per Scrollen und TalkBack erreichbar. Fokus bleibt ohne Tick-Ansagen an Ort und Stelle; erneuter Fokus liest die aktuelle Zeit einmal verständlich. Schwarze Außenfläche sichtbar, ohne Änderung an Karten oder Tasten. Geprüfte Einstiege, Sprache, Schriftstufe und tatsächliches Ansageverhalten einzeln notieren. | | |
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
