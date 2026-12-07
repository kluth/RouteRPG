# MAP-04 host fixture and native Phase A

Fixture uses only synthetic z4 raster resources, binds to 127.0.0.1 and does not proxy any public service. Run python3 tools/map04/map04_fixture.py --self-test to verify its four signal colours plus the deliberate wire barrier. This is not a native Android result.

Before Android: build and verify debug and test APKs, use a fresh disposable emulator/debug package, and verify guest egress isolation. Do not clear an existing installation or use a release build. Start the fixture on port 18404. Use explicit emulator serial and the matching adb reverse tcp:18404 tcp:18404. The app uses that exact endpoint only from the debug test source set.

Run adb -s SERIAL shell am instrument -w -e class 'app.kiloquest.Map04NativePhaseATest#writeCompleteAThenCancelBlockedB' app.kiloquest.test/androidx.test.runner.AndroidJUnitRunner. Require exactly one successful test, not just shell status. Record emulator, actual test APK, and app package.

A is z4/x4/y6. B is z4/x11/y6. The test observes the request counter and invokes real cancellation before releasing the B response. The application must not report progress or completion after cancellation; raw transport/native status alone does not establish that result. The test records the original completed region ID and process ID for a later phase.

Phase A alone does not cover offline restart, raster rendering, or reloading a local route. A host self-test pass or test APK build is not an Android instrumentation pass. Tear down only the reverse mapping and host listener created for this invocation.

## Phase B: reload the original offline route after a fresh process

Phase A also writes a synthetic route through the real local OfflineStore,
records its two file hashes and native region A's ID, and checks that cancellation
does not change those files. This is not a call to the product pack downloader.

After one successful Phase A result on the same disposable installation, remove
only the fixture's adb reverse mapping, stop the fixture listener, and verify
host/guest isolation still holds. Do not clear the app's data. Force-stop
`app.kiloquest`, then invoke the same instrumentation runner with class
`app.kiloquest.Map04NativePhaseATest#reloadExistingRouteAfterOfflineRestart`.
Require exactly one successful test. Phase B checks a fresh process, the same
complete native region, and actual `NavController.loadPack` output along with
unchanged files. This does not certify raster rendering or the product's pack
creation/enrichment flow.

## Phase B raster extension (separate acceptance)
Use the same fixture revision for Phase A and Phase B. The synthetic style declares
512-pixel raster tiles and the fixture generates 512-pixel tiles, so camera zoom 4
targets canonical tile z4. Old cache evidence from the 256-pixel fixture is not
interchangeable.

Before stopping the fixture and removing adb reverse, verify the host counter for
canonical C (4/1/12) is zero. Retain the namespace isolation and force-stop the app
without clearing data. Invoke the same runner with
`-e class app.kiloquest.Map04OfflineRasterTest#renderCachedAAndUncachedCAfterOfflineRestart -e map04_isolated_c_unrequested yes`
only after external proof that C was never requested and the fixture/reverse were
removed. The test rechecks fixture connection refusal and reloads the route.
It captures the real MapLibre surface in two fresh activities: unrequested C must
match the style background, and A must show its four unique raster colours. A
style callback or fresh frame alone does not count. The raster test does not
exercise the product map UI or actual external routing.
