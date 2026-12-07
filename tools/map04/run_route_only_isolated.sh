#!/usr/bin/env bash
# Debug-only MAP-04 route-only negative control. Intended for fresh GitHub-hosted Ubuntu x64 VMs.
set -Eeuo pipefail
umask 077

die() { printf 'MAP-04 BLOCKED: %s\n' "$*" >&2; exit 1; }
[[ $# == 4 ]] || die 'usage: run_route_only_isolated.sh APP.apk APP_SHA256 TEST.apk TEST_SHA256'
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted &&
   ${RUNNER_OS:-} == Linux && ${RUNNER_ARCH:-} == X64 &&
   ${GITHUB_REPOSITORY:-} == kluth/RouteRPG && ${GITHUB_EVENT_NAME:-} == push &&
   ${GITHUB_REF:-} == refs/heads/qa/map04-route-only-native-ci ]] ||
  die 'fresh GitHub-hosted x64 Linux runner required'
[[ $EUID -ne 0 ]] || die 'invoke as the runner user'
[[ ${2:-} =~ ^[0-9a-f]{64}$ && ${4:-} =~ ^[0-9a-f]{64}$ ]] || die 'lowercase SHA-256 values required'

sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
[[ $sdk == /* ]] || die 'absolute Android SDK path required'
adb=$sdk/platform-tools/adb
emulator=$sdk/emulator/emulator
avdmanager=$sdk/cmdline-tools/latest/bin/avdmanager
aapt=$sdk/build-tools/${MAP04_BUILD_TOOLS:-35.0.0}/aapt
for tool in "$adb" "$emulator" "$avdmanager" "$aapt" /usr/sbin/ip; do
  [[ -x $tool ]] || die "required executable is missing: $tool"
done
[[ -r /dev/kvm && -w /dev/kvm ]] || die '/dev/kvm not available to the runner user'
[[ -f $sdk/system-images/android-35/google_apis/x86_64/package.xml ]] ||
  die 'stage the API35 x86_64 image before isolation'
"$emulator" -accel-check
sudo -n true
work=$(mktemp -d "${RUNNER_TEMP:-/tmp}/map04.XXXXXXXX")
ns=map04-${work##*.}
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
    # Stop only processes still in our private network namespace.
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
    for log in "$work"/{emulator,instrument-seed,instrument-reload}.log; do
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
  grep -Eq 'android:name\([^)]*\)="androidx\.test\.runner\.AndroidJUnitRunner"' <<<"$manifest_test" ||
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
printf '%s\n' no | inside "$avdmanager" create avd --name "map04" \
  --package 'system-images;android-35;google_apis;x86_64'
inside "$adb" start-server
inside "$emulator" -avd map04 -port 5554 -accel on -gpu swiftshader -no-window \
  -no-audio -no-snapshot -no-boot-anim -dns-server 127.0.0.1 >"$work/emulator.log" 2>&1 &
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
listeners=$(sudo -n /usr/sbin/ip netns exec "$ns" ss -H -ltnp)
# Verify actual owners of the isolated ADB server and emulator console.
for port in 5037 5554; do
  pid=$(awk -v suffix=":$port" '$4 ~ (suffix "$") && match($0, /pid=[0-9]+/) {
    print substr($0, RSTART + 4, RLENGTH - 4); exit
  }' <<<"$listeners")
  [[ $pid =~ ^[0-9]+$ && $(sudo -n stat -Lc '%d:%i' "/proc/$pid/ns/net") == "$namespace_id" ]] ||
    die "could not verify listener namespace for port $port"

done

assert_no_forwarding_or_fixture() {
  local reverse listener
  reverse=$(device reverse --list) || die 'could not inspect all reverse mappings'
  [[ -z $reverse ]] || die 'unexpected reverse mapping on disposable guest'
  listener=$(inside ss -H -ltn 'sport = :18404') || die 'could not inspect fixture port'
  [[ -z $listener ]] || die 'unexpected synthetic server in new namespace'
}
assert_no_forwarding_or_fixture
assert_isolation
# TEST-NET and documentation-only IPv6; the private host namespace has no route.
if device shell toybox nc -w 2 192.0.2.1 18404 </dev/null; then
  die 'reserved IPv4 destination unexpectedly connected'
fi
if device shell toybox nc -w 2 2001:db8::1 18404 </dev/null; then
  die 'reserved IPv6 destination unexpectedly connected'
fi
assert_isolation
device install "$work/app.apk"
device install "$work/test.apk"
instrumentation=$(device shell pm list instrumentation app.kiloquest | tr -d '\r')
[[ $instrumentation == 'instrumentation:app.kiloquest.test/androidx.test.runner.AndroidJUnitRunner (target=app.kiloquest)' ]] ||
  die 'installed instrumentation does not match the intended debug app'

run_case() {
  local method=$1 log=$2 class=app.kiloquest.Map04RouteOnlyPackTest
  assert_isolation
  assert_no_forwarding_or_fixture
  inside timeout 120s "$adb" -s "$serial" shell am instrument -w -r \
    -e class "${class}#${method}" -e map04_route_only_isolated yes \
    app.kiloquest.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$log"
  [[ $(grep -Fxc 'OK (1 test)' "$log") == 1 ]] &&
    grep -Fxq "INSTRUMENTATION_STATUS: class=$class" "$log" &&
    grep -Fxq "INSTRUMENTATION_STATUS: test=$method" "$log" &&
    grep -Fxq 'INSTRUMENTATION_STATUS_CODE: 0' "$log" &&
    grep -Fxq 'INSTRUMENTATION_CODE: -1' "$log" &&
    ! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|shortMsg=' "$log" ||
      die "expected a single successful test with exact instrumentation class and method: $method"
}

run_case saveRouteWithoutStartingMapOrDownloader "$work/instrument-seed.log"
printf 'MAP04_ROUTE_ONLY_SEED_PASS app=%s test=%s serial=%s\n' "$2" "$4" "$serial"

# Keep app storage, terminate only the exact disposable debug app.
device shell am force-stop app.kiloquest
state=$(device shell 'if pidof app.kiloquest >/dev/null; then echo running; else echo stopped; fi' | tr -d '\r')
[[ $state == stopped ]] || die 'seed process survived force-stop'

run_case characterizeReadyRouteWithNoDownloadedRaster "$work/instrument-reload.log"
assert_no_forwarding_or_fixture
assert_isolation
printf 'MAP04_ROUTE_ONLY_RELOAD_PASS app=%s test=%s serial=%s\n' "$2" "$4" "$serial"
