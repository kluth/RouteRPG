# Native API 30 Wear journal restart probe (QA only)

This creates an isolated instrumentation APK. It uses the actual package-private adapter and journal classes but not any app UI, service, production identity, keystore, build system, or user data. It is not a Play bundle. The fixture is synthetic. Test one disposable API 30 Wear OS AVD or QA watch only; no routine action on installed Kilo Quest. Do not equate forced process restart with power-loss testing.

1. Execute the following from the root of a checkout containing `tools/wear-qa/StampRestartProbe.java` and exact adapter commit `b670de3ecf400252be432ac09c406a76176c8c2c`. Environment: `JAVA_HOME` pointing to JDK 17+ (for `java`, `javac`, and `keytool`), `ANDROID_SDK_ROOT` pointing to SDK Platform 36 and platform tools, `ANDROID_BUILD_TOOLS` pointing to an installed build-tools directory. SDK 36 is for compile only; D8 minimum, manifest minimum, and device check are 30.

```bash
set -euo pipefail
export PATH="$JAVA_HOME/bin:$PATH"
commit=b670de3ecf400252be432ac09c406a76176c8c2c
out="$(mktemp -d)"
sdk="$ANDROID_SDK_ROOT/platforms/android-36/android.jar"
bt="$ANDROID_BUILD_TOOLS"
tree=wearos/src/main/java/app/kiloquest/wear
git show "$commit:$tree/TravelStampAtomicStorage.java" >"$out/TravelStampAtomicStorage.java"
git show "$commit:$tree/TravelStampJournal.java" >"$out/TravelStampJournal.java"
cp tools/wear-qa/StampRestartProbe.java "$out/StampRestartProbe.java"

cat >"$out/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="app.kiloquest.wear.stamp.qa">
    <uses-sdk android:minSdkVersion="30" android:targetSdkVersion="30" />
    <uses-feature android:name="android.hardware.type.watch" android:required="true" />
    <application android:label="Wear Stamp QA" android:debuggable="true"
        android:testOnly="true" android:allowBackup="false" />
    <instrumentation android:name="app.kiloquest.wear.StampRestartProbe"
        android:targetPackage="app.kiloquest.wear.stamp.qa" />
</manifest>
XML

mkdir "$out/classes" "$out/dex"
javac --release 17 -cp "$sdk" -d "$out/classes" "$out/"*.java
jar --create --file "$out/probe.jar" -C "$out/classes" .
"$bt/d8" --min-api 30 --lib "$sdk" --output "$out/dex" "$out/probe.jar"
"$bt/aapt2" link -I "$sdk" --manifest "$out/AndroidManifest.xml" -o "$out/base.apk"
zip -q -j "$out/base.apk" "$out/dex/classes.dex"
"$bt/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
keytool -genkeypair -keystore "$out/fixture.p12" -storetype PKCS12 \
  -storepass changeit -keypass changeit -alias fixture -keyalg RSA -keysize 2048 \
  -validity 30 -dname "CN=Disposable Wear QA Fixture"
"$bt/apksigner" sign --ks "$out/fixture.p12" --ks-key-alias fixture \
  --ks-pass pass:changeit --key-pass pass:changeit --out "$out/stamp-qa.apk" "$out/aligned.apk"
"$bt/apksigner" verify "$out/stamp-qa.apk"
"$bt/aapt2" dump badging "$out/stamp-qa.apk" | grep -q "^package: name='app\.kiloquest\.wear\.stamp\.qa'"
printf '%s\n' "$out/stamp-qa.apk"
```

2. With the chosen disposable watch serial explicitly named in `ADB_SERIAL`, and the compiled path explicitly supplied as `QA_APK`, run:

```bash
set -euo pipefail
pkg=app.kiloquest.wear.stamp.qa
runner="$pkg/app.kiloquest.wear.StampRestartProbe"
adb_t() { "$ANDROID_SDK_ROOT/platform-tools/adb" -s "${ADB_SERIAL:?Specify disposable Wear target}" "$@"; }
[[ "$(adb_t shell getprop ro.build.version.sdk | tr -d '\r')" == 30 ]]
adb_t shell pm list features | tr -d '\r' | grep -Fxq 'feature:android.hardware.type.watch'
if adb_t shell pm path "$pkg" | grep -q '^package:'; then
  echo 'QA package already exists: use a fresh AVD or explicitly remove only that old fixture APK.' >&2
  exit 1
fi
adb_t install -t "${QA_APK:?Path to isolated stamp-qa.apk}"
run_phase() {
  local result
  result="$(adb_t shell am instrument -w -e phase "$1" "$runner" | tr -d '\r')"
  printf '%s\n' "$result"
  grep -Fxq "PASS $1" <<<"$result"
  grep -Fxq 'INSTRUMENTATION_CODE: -1' <<<"$result"
}
run_phase write
adb_t shell am force-stop "$pkg"
run_phase retry
```

A passing write phase asserts that the real adapter acknowledged file and directory sync through its normal path before the fixture simulated loss of the acknowledgement. A passing retry proves that the actual adapter restored the same fixed UUID and timestamp after process restart and that the same request produced exactly one stored entry. A verified actual API 30 Wear run is still required; an APK compile alone is not device or filesystem proof. Existing application QA also remains separate.
