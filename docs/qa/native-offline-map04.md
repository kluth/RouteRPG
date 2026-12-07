# MAP-04: Native Offline-Kartenabnahme

**Status:** Ausführbarer Testcode und Geräteergebnis fehlen. Der zweiphasige Ablauf ist vorbereitet. Betrifft #71. Basis: Android-QA `001b41409838b0550b3ca0f9db052bc252d459c6`. Der kontrollierte z4-Test isoliert MapLibre-Native-Abbruch und lokalen Routenabruf; er ersetzt nicht die z5–12-Produktpipeline und testet weder externe Ortsdienste noch Android Auto.

## Isolierter Build

- Nur ein separater QA-Debug-Build, keine Release- oder Play-Zugangsdaten. Das Android-Modul hat auf dieser Basis Android-Gradle-Plugin, MapLibre 11.8.0 und JVM-Tests, aber keinen Instrumentation-Runner. `androidx.test.runner.AndroidJUnitRunner` und gepinnte AndroidX-Testabhängigkeiten explizit ergänzen. Das vorhandene Compose-Testmanifest allein reicht dafür nicht.
- Target-APK: nicht exportierte Test-Activity unter `app/src/debug` deklarieren. Tests unter `app/src/androidTest`, nicht in `src/main`; optional QA-Debug-Suffix für eine getrennte Installation. `:app:assembleDebug :app:assembleDebugAndroidTest`, dann in beiden APK-Manifesten Runner/Target und Abwesenheit des Testpfads im Release vergleichen.
- Debug-Netzregel: cleartext standardmäßig aus, Ausnahme nur für 127.0.0.1. Die Test-Activity setzt ihren eigenen Style. `OfflinePackage` bekommt in der disponiblen QA-Variante nur einen exakt eingeschränkten Loopback-Style; Produkt-Standard unverändert. `AppNetwork` und `MapLibre.setConnected` getrennt kontrollieren, da unbekannte Geräte nativ offline starten; keine Nutzerzustimmung oder -vorgabe verändern.
- Eine frische Debug-Installation, genau eine autorisierte Emulator-Seriennummer; mit `adb reverse` nur die Fixture an Loopback anbinden. Externen Netzwerkverkehr isolieren. SDK-Vorbereitung davor abschließen.

## Phase A: vorhandenes Paket, dann gezielter Abbruch

1. Geometrisch synthetisches Paket A speichern. Native Region-ID sowie `getStatus().isComplete` prüfen; Route und Metadaten mitsamt Hash und Prozess-ID notieren. Fixture muss die passende Rasterkachel gemeldet haben; Style-Load allein ist kein Erfolg.
2. Paket B starten und die Antwort genau seiner Fixture-Kachel zurückhalten. Auf Eingang dieses Requests warten, ohne eine feste Schlafzeit zu verwenden; über die echte Rückgabe-Registrierung abbrechen. Auf eine explizite Bestätigung nach Verarbeitung der Abbruchaktion warten, dann B-Antwort freigeben oder Server beenden.
3. B darf kein erfolgreiches Anwendungs-Callback, keinen READY-Zustand und kein fertiges Paket erzeugen. Eine unvollständige native Region und bereits laufende Socket-Anfragen sind erlaubt. A bleibt vollständig und unabhängig.

## Phase B: kein Netz, neuer Prozess

1. Server beenden und Reverse-Mapping entfernen. Target per `am force-stop` beenden, keine App-Daten löschen. Zweiten Instrumentation-Methodenlauf starten, Prozess-ID von A muss verschieden sein; MapLibre vor dem Rendern offline halten.
2. Dieselbe native A-Region ist vollständig; `NavController.loadPack` öffnet dieselbe Route mit gleicher Geometrie, Manöverreihenfolge und unveränderten Paket-Hashes. Keine READY-B-Region auf Anwendungsebene.
3. Nach tatsächlich gerendertem Frame in A vier Farbflächen der Fixture als 5×5-Proben prüfen und B als uncached Negativkontrolle. z4 A ist x4/y6; B x11/y6. A-Probenzentren in Quellenpixeln: (64,64), (192,64), (64,192), (192,192). Kein Erfolg allein aus einem gespeicherten Flag.
4. Pro Invocation genau einen Test über AndroidJUnitRunner-Selektor `Klasse#Methode` ausführen. Expected test count, kein Runner-Fehler, PID, native IDs, Fixture-Zähler, Route/Metadaten und Screenshot protokollieren. Zeitlimits und Cleanup betreffen nur die eigene Fixture und das eigene Reverse-Mapping. Kein App-Store-Effekt.

Referenz: [Instrumented tests](https://developer.android.com/training/testing/instrumented-tests) und [Network security configuration](https://developer.android.com/privacy-and-security/security-config).
