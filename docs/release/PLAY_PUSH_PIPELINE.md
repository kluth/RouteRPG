# Push → Google Play: Kilo Quest

| Exakter Branch | Pfad | Play-Ziel |
|---|---|---|
| `release/kiloquest-0.2.0` | Tests → signiertes Handy-Bundle → Core | `internal` |
| `feature/wearos-pause-planner` | Tests → signiertes Uhren-Bundle → Core | `wear:internal` |
| `release/production` | erfolgreiches Telefon-Core-Bundle desselben SHA nachweisen → übernehmen | `production` |

Die Track-IDs sind für dieses Paket per Play-API bestätigt: `internal` hatte Handy-Build 21,
`wear:internal` hatte Wear-Build 20. `qa` und `wear:qa` lieferten dagegen
HTTP 404. Kein automatischer Alias-Fallback und keine Console-ID als API-Ziel.

Kein Release durch PRs, Tags, Workflow-Eingaben oder beliebige Branches. Die Pipeline
serialisiert Push-Läufe für das ganze Paket, mit der GitHub-Warteschlange bis
100 ausstehende Läufe. Ein Code, der inzwischen veraltet ist, scheitert, statt
einen neueren Release zu überschreiben. Demo-/QA-/manuelle nicht ausgelieferte
Builds sind kein Produktionsnachweis.

## Akzeptanzkriterien

1. Plattformtests und Lint grün; Android enthält UI-Tests, Wear Timer- und Wear-Tests.
2. Paket `cloud.kluth.kiloquest`, korrekter Plattformmarker, versionCode/versionName,
   target 36, gültige AAB-Struktur und fester Upload-Zertifikatsfingerabdruck.
3. Der Zieltrack ist exakt aus dem Push-Branch abgeleitet. Unklare/rückläufige
   Versionen, Entwürfe und parallele oder mehrteilige Rollouts werden nicht überschrieben.
4. Production übernimmt **denselben** Bundle-Code, den ein erfolgreicher
   Phone-Core-Lauf für den identischen Commit nach Commit+erneutem Track-Read
   belegt hat. Ist der Nachweis abgelaufen oder inzwischen ein anderer
   Core-Code aktiv, wird nichts veröffentlicht. Für einen Release-Branch-Push
   denselben Commit übernehmen, keinen neuen Merge-Commit erzeugen.
5. Die API-Edit-Validierung besteht. Nur danach wird der Edit einmal bestätigt.
   Bei unklarem Ausgang keine automatischen Schreib-Retries; erst Track prüfen.
   Play-Review und Auslieferung bleiben Entscheidungen von Google Play.

## Einmalige Einrichtung (standardmäßig keine API-Schreibvorgänge)

1. Vorhandenes, vom Projektinhaber freigegebenes Google-Cloud-Projekt nutzen.
   Play Developer API, STS und IAM Credentials aktivieren. Feste separate
   Dienstkonten und Workload-Identity-Pools für Core und Produktion einrichten,
   **keine JSON-Schlüssel**. Zuerst nur Core provisionieren.
2. Im Play-Konto das Core-Dienstkonto nur für diese App mit
   `CAN_MANAGE_TRACK_APKS` einladen. Leserecht `CAN_VIEW_NON_FINANCIAL_DATA`
   nur ergänzen, falls tatsächlich für den Preflight nötig. Kein Admin, keine
   Finanz-, Testerlisten- oder Produktionsrechte. Play kann das Recht nicht
   auf einzelne Testtracks einschränken; die Software beschränkt das Ziel.
3. Google-WIF Provider Issuer: `https://token.actions.githubusercontent.com`.
   Mapping: `google.subject=assertion.sub` und
   `attribute.repository_id=assertion.repository_id`. Auf der dedizierten
   SA-Bindung `roles/iam.workloadIdentityUser` ausschließlich an den
   PrincipalSet für `attribute.repository_id/1465251910` des jeweiligen Pools.
   Die Provider-Bedingung muss beide unveränderlichen IDs und den exakten
   Workflow/Branch/Environment prüfen. Core-Beispiel:
   ```cel
   assertion.repository_id == '1465251910' &&
   assertion.repository_owner_id == '26044006' &&
   assertion.event_name == 'push' && assertion.ref_type == 'branch' &&
   assertion.environment == 'play-core' &&
   (
     (assertion.ref == 'refs/heads/release/kiloquest-0.2.0' &&
      assertion.workflow_ref == 'kluth/RouteRPG/.github/workflows/play-push.yml@refs/heads/release/kiloquest-0.2.0') ||
     (assertion.ref == 'refs/heads/feature/wearos-pause-planner' &&
      assertion.workflow_ref == 'kluth/RouteRPG/.github/workflows/play-push.yml@refs/heads/feature/wearos-pause-planner')
   )
   ```
   Produktion separat: gleicher ID-/Event-Check, exakt
   `refs/heads/release/production`, Workflow-Ref mit genau diesem Suffix,
   Environment `play-production`. Nur dafür ein anderes Play-Dienstkonto mit
   den nötigen App-Rechten für Produktion und Lesen des Core-Tracks; nicht das
   Core-Konto aufwerten. Kein organisationsweites oder wildcard Workflow-Recht.
4. GitHub-Environments `play-core` und `play-production`: jeweils
   `PLAY_WIF_PROVIDER` (vollständige Provider-Ressource) und
   `PLAY_SERVICE_ACCOUNT` (eigene Dienstkonto-Adresse) als Environment-Variablen.
   Jeweils nur zuständige Branches zulassen; Branchschutz und Schutz von
   Workflow/Test-/Publish-Dateien sind Voraussetzung. Die vorliegenden
   Upload-Key-Secrets `KILO_KEYSTORE_*` bleiben für die Signatur, ohne statische
   Play-API-Zugangsdaten. Die Deploy-Jobs beziehen 15-minütige OAuth-Tokens.
5. Zuerst `PLAY_CORE_PREFLIGHT=true` im geschützten Environment `play-core` setzen, nicht
   `PLAY_CORE_ENABLED`. Ein gezielter Push prüft Identität und Tracks über
   einen temporären Edit, der wieder verworfen wird. Kein Upload/Commit.
   Erst nach erfolgreichem Preflight, Kontrolle des Veröffentlichungsbereichs
   und geklärter Versionsreserve `PLAY_CORE_ENABLED=true` setzen.
6. In der Play Console dürfen bei automatischen API-Commits keine anderen
   Änderungen sendefertig sein. Ein API-Commit kann auch fremde, bereits
   sendefertige Console-Änderungen in die Play-Prüfung schicken; der Schalter
   `PLAY_CONSOLE_CLEAR=true` im jeweiligen Environment bestätigt einmalig
   eine exklusive Automatisierungsphase, kein Review pro Release. Vor manueller
   Store-Arbeit auf false setzen, laufenden Pipeline-Edit abwarten, danach
   Übersicht erneut prüfen. Keine alte Browser-Automatik parallel aktivieren.
7. Produktion bleibt aus, bis Play-Produktionszugang, Store-Eintrag,
   Pflichtangaben und die projektbezogenen Akzeptanzprüfungen nachweislich
   erfüllt sind. Dann `PLAY_PUBLIC_READY=true` im Production-Environment und
   `PLAY_PRODUCTION_ENABLED=true` im Production-Environment. Danach sind grüne Tests und
   Akzeptanzkriterien die Freigabe; kein manueller Release-Klick im Workflow.

## Versionen, Umstellung, Not-Aus

Handy und Uhr verwenden denselben Workflow-Pfad und die gemeinsame GitHub-
Run-Nummer plus 1000 als Code. Dieser Nummernraum wird für Push-Releases
reserviert. Der erste Lauf muss trotzdem oberhalb aller sichtbaren Play-Codes
liegen, und Play prüft nicht sichtbare historische Kollisionen beim Upload.
Production behält den getesteten Code. Das alte manuelle Signieren bleibt
während des Übergangs verfügbar, nie parallel als Play-Writer; keine
Übernahme automatischer Artefakte durch den alten Upload-Monitor. Für Not-Aus
`PLAY_CORE_ENABLED` und `PLAY_PRODUCTION_ENABLED` ausschalten und bereits
laufende Jobs/aktive Edits prüfen. Keinen niedrigeren versionCode hochladen.

### Quellen

- [GitHub: Warteschlange](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/control-workflow-concurrency)
- [Google Cloud: WIF für CI/CD](https://docs.cloud.google.com/iam/docs/workload-identity-federation-with-deployment-pipelines)
- [Google Play: Nebenläufigkeit](https://developers.google.com/android-publisher/concurrency-considerations)
- [Google Play: Track-API](https://developers.google.com/android-publisher/tracks)
- [Google Play: Commit-Verhalten](https://developers.google.com/android-publisher/api-ref/rest/v3/edits/commit)

### Release-Lebenszyklus lesen, ohne einen Edit zu öffnen (Kandidat)
`python3 tools/play-ci/publish.py --track-status` listet in einer geeigneten Core-CI-Ausführung nur Versionscodes und Status für `internal` und `wear:internal`. Dieser Modus nutzt zwei direkte GETs, akzeptiert keine Upload-Parameter und erzeugt keinen Edit. Der bestehende Workflow ruft ihn noch nicht auf.

`PUBLISHED` ist kein Beweis für einen vollständigen Rollout oder eine erfolgreiche Installation. Ein fehlender Code ist kein Nachweis, dass er noch nie verwendet wurde. Der Modus prüft weder Schreibrechte noch die übrigen Änderungen in der Veröffentlichungsübersicht. Browser-Freigaben, Flags und die Regeln für einen echten Upload bleiben unverändert.

Siehe [Google Play: Release-Liste](https://developers.google.com/android-publisher/api-ref/rest/v3/applications.tracks.releases/list) und [Lebenszyklus](https://developers.google.com/android-publisher/api-ref/rest/v3/applications.tracks.releases).
