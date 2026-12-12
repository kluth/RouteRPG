#!/usr/bin/env bash
# Debug-only Paper Bingo native PDF. Intended for fresh GitHub-hosted Ubuntu x64 VMs.
set -Eeuo pipefail
umask 077

die() { printf 'Paper Bingo BLOCKED: %s\n' "$*" >&2; exit 1; }
[[ $# == 4 ]] || die 'usage: run_phase_a_isolated.sh APP.apk APP_SHA256 TEST.apk TEST_SHA256'
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted &&
   ${RUNNER_OS:-} == Linux && ${RUNNER_ARCH:-} == X64 ]] ||
  die 'fresh GitHub-hosted x64 Linux runner required'
[[ $EUID -ne 0 ]] || die 'invoke as the runner user'
[[ ${2:-} =~ ^[0-9a-f]{64}$ && ${4:-} =~ ^[0-9a-f]{64}$ ]] || die 'lowercase SHA-256 values required'

sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
[[ $sdk == /* ]] || die 'absolute Android SDK path required'
adb=$sdk/platform-tools/adb
emulator=$sdk/emulator/emulator
avdmanager=$sdk/cmdline-tools/latest/bin/avdmanager
aapt=$sdk/build-tools/${PAPER_BUILD_TOOLS:-35.0.0}/aapt
for tool in "$adb" "$emulator" "$avdmanager" "$aapt" /usr/sbin/ip; do
  [[ -x $tool ]] || die "required executable is missing: $tool"
done
[[ -r /dev/kvm && -w /dev/kvm ]] || die '/dev/kvm not available to the runner user'
[[ -f $sdk/system-images/android-35/google_apis/x86_64/package.xml ]] ||
  die 'stage the API35 x86_64 image before isolation'
"$emulator" -accel-check
sudo -n true
work=$(mktemp -d "${RUNNER_TEMP:-/tmp}/paper-bingo.XXXXXXXX")
ns=paper-bingo-${work##*.}
netcfg=/etc/netns/$ns
runner=$(id -un)
serial=emulator-5554
net_created=0
cfg_created=0
emulator_pid=

inside() {
  sudo -n /usr/sbin/ip netns exec "$ns" sudo -n -u "$runner" \
    env -i HOME="$work" PATH=/usr/bin:/bin LANG=C.UTF-8 \
    JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}" \
    ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk" \
    ANDROID_USER_HOME="$work/.android" ANDROID_EMULATOR_HOME="$work/.android" \
    ANDROID_AVD_HOME="$work/avd" \
    "$@"
}
device() { inside timeout 15s "$adb" -s "$serial" "$@"; }

cleanup() {
  local rc=$?
  set +e
  trap - EXIT INT TERM
  if [[ $net_created == 1 ]]; then
    [[ -z $emulator_pid ]] || device emu kill >/dev/null 2>&1
    # This server can only be the new namespace-local ADB server, never the runner's.
    inside "$adb" kill-server >/dev/null 2>&1
    # Stop only processes still in our private network namespace (e.g. the emulator).
    local p inode
    inode=$(stat -Lc '%d:%i' "/run/netns/$ns")
    while read -r p; do
      [[ $p =~ ^[0-9]+$ && $(sudo -n stat -Lc '%d:%i' "/proc/$p/ns/net" 2>/dev/null) == "$inode" ]] ||
        continue
      sudo -n kill -TERM "$p" 2>/dev/null
    done < <(sudo -n /usr/sbin/ip netns pids "$ns")
    sudo -n /usr/sbin/ip netns del "$ns"
  fi
  if [[ $cfg_created == 1 ]]; then
    sudo -n rm -f -- "$netcfg/resolv.conf" "$netcfg/nsswitch.conf"
    sudo -n rmdir -- "$netcfg"
  fi
  if (( rc != 0 )); then
    for log in "$work"/{emulator,instrument}.log; do
      [[ ! -s $log ]] || tail -n 40 -- "$log" >&2
    done
  fi
  rm -rf -- "$work"
  exit "$rc"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
mkdir -p "$work/.android" "$work/avd"
cp -- "$1" "$work/app.apk"
cp -- "$3" "$work/test.apk"
printf '%s  %s\n' "$2" "$work/app.apk" "$4" "$work/test.apk" | sha256sum --strict -c -
app_info=$("$aapt" dump badging "$work/app.apk")
test_info=$("$aapt" dump badging "$work/test.apk")
grep -q "^package: name='app.kiloquest' " <<<"$app_info" || die 'unexpected app package'
grep -qx 'application-debuggable' <<<"$app_info" || die 'app is not debuggable'
grep -q "^package: name='app.kiloquest.test' " <<<"$test_info" || die 'unexpected test package'
manifest_test=$("$aapt" dump xmltree "$work/test.apk" AndroidManifest.xml)
grep -Eq 'android:targetPackage\([^)]*\)="app\.kiloquest"' <<<"$manifest_test" &&
  grep -Eq 'android:name\([^)]*\)="app\.kiloquest\.PaperBingoNativeInstrumentation"' <<<"$manifest_test" ||
  die 'instrumentation target or runner mismatch'

sudo -n /usr/sbin/ip netns add "$ns"
net_created=1
sudo -n /usr/sbin/ip -n "$ns" link set lo up
sudo -n mkdir -- "$netcfg"
cfg_created=1
printf '%s\n' 'nameserver 127.0.0.1' 'options timeout:1 attempts:1' | sudo -n tee "$netcfg/resolv.conf" >/dev/null
sed -E 's/^hosts:.*/hosts: files dns/' /etc/nsswitch.conf | sudo -n tee "$netcfg/nsswitch.conf" >/dev/null
namespace_id=$(stat -Lc '%d:%i' "/run/netns/$ns")
[[ $(inside stat -Lc '%d:%i' /proc/self/ns/net) == "$namespace_id" &&
   $(stat -Lc '%d:%i' /proc/self/ns/net) != "$namespace_id" ]] || die 'wrong execution namespace'
assert_isolation() {
  local links
  links=$(inside /usr/sbin/ip -o link show | awk -F': ' '{print $2}')
  [[ $links == lo && -z $(inside /usr/sbin/ip -4 route show table main) &&
     -z $(inside /usr/sbin/ip -6 route show table main) ]] || die 'namespace is not loopback-only'
}
assert_isolation
printf '%s\n' no | inside "$avdmanager" create avd --name "paper-bingo" \
  --package 'system-images;android-35;google_apis;x86_64'
inside "$adb" start-server
inside "$emulator" -avd paper-bingo -port 5554 -accel on -gpu swiftshader -no-window \
  -no-audio -no-metrics -no-snapshot -no-boot-anim -dns-server 127.0.0.1 >"$work/emulator.log" 2>&1 &
emulator_pid=$!

# Process/guest activation is constrained to our fresh private ADB server.
deadline=$((SECONDS + 180))
until [[ $(device shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]; do
  (( SECONDS < deadline )) || die 'emulator boot timeout'
  kill -0 "$emulator_pid" 2>/dev/null || die 'emulator exited before boot'
  sleep 2
done
[[ $(inside "$adb" devices | awk 'NR > 1 && NF {print $1, $2}') == "$serial device" &&
   $(device shell getprop ro.build.version.sdk | tr -d '\r') == 35 &&
   ( $(device shell getprop ro.kernel.qemu | tr -d '\r') == 1 ||
     $(device shell getprop ro.boot.qemu | tr -d '\r') == 1 ) ]] ||
  die 'fresh API35 emulator identity not established'
assert_isolation
[[ -z $(device reverse --list) ]] || die 'unexpected reverse mapping'
device install "$work/app.apk"
device install "$work/test.apk"
inside timeout 45s "$adb" -s "$serial" shell am instrument -w -r \
  app.kiloquest.test/app.kiloquest.PaperBingoNativeInstrumentation | tee "$work/instrument.log"
tr -d '\r' < "$work/instrument.log" | grep -Fx 'INSTRUMENTATION_CODE: -1'
[[ $(grep -c 'KQ_PAPER_BINGO_NATIVE_PDF_PASS' "$work/instrument.log") == 1 ]]
assert_isolation
printf 'KQ_PAPER_BINGO_CI_PASS app=%s test=%s sdk=35 offline=1\n' "$2" "$4"
