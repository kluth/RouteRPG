# MAP-04 host fixture and native Phase A

Fixture uses only synthetic z4 raster resources, binds to 127.0.0.1 and does not proxy any public service. Run python3 tools/map04/map04_fixture.py --self-test to verify its four signal colours plus the deliberate wire barrier. This is not a native Android result.

Before Android: build and verify debug and test APKs, use a fresh disposable emulator/debug package, and verify guest egress isolation. Do not clear an existing installation or use a release build. Start the fixture on port 18404. Use explicit emulator serial and the matching adb reverse tcp:18404 tcp:18404. The app uses that exact endpoint only from the debug test source set.

Run adb -s SERIAL shell am instrument -w -e class 'app.kiloquest.Map04NativePhaseATest#writeCompleteAThenCancelBlockedB' app.kiloquest.test/androidx.test.runner.AndroidJUnitRunner. Require exactly one successful test, not just shell status. Record emulator, actual test APK, and app package.

A is z4/x4/y6. B is z4/x11/y6. The test observes the request counter and invokes real cancellation before releasing the B response. The application must not report progress or completion after cancellation; raw transport/native status alone does not establish that result. The test records the original completed region ID and process ID for a later phase.

Not covered yet: offline restart, a genuinely rendered raster frame, an existing local route reload and unchanged metadata. A host self-test pass or test APK build is not an Android instrumentation pass. Tear down only the reverse mapping and host listener created for this invocation.
