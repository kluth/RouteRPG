#!/usr/bin/env bash
# Debug-only MAP-04 Phases A and B. Intended for fresh GitHub-hosted Ubuntu x64 VMs.
set -Eeuo pipefail
umask 077

die() { printf 'MAP-04 BLOCKED: %s\n' "$*" >&2; exit 1; }
[[ $# == 4 ]] || die 'usage: run_phases_ab_isolated.sh APP.apk APP_SHA256 TEST.apk TEST_SHA256'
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
aapt=$sdk/build-tools/${MAP04_BUILD_TOOLS:-35.0.0}/aapt
for tool in "$adb" "$emulator" "$avdmanager" "$aapt" /usr/sbin/ip; do
  [[ -x $tool ]] || die "required executable is missing: $tool"
done
[[ -r /dev/kvm && -w /dev/kvm ]] || die '/dev/kvm not available to the runner user'
[[ -f $sdk/system-images/android-35/google_apis/x86_64/package.xml ]] ||
  die 'stage the API35 x86_64 image before isolation'
"$emulator" -accel-check
sudo -n true
fixture="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)/map04_fixture.py"
[[ -f $fixture ]] || die 'fixture does not exist'
work=$(mktemp -d "${RUNNER_TEMP:-/tmp}/map04.XXXXXXXX")
ns=map04-${work##*.}
netcfg=/etc/netns/$ns
runner=$(id -un)
serial=emulator-5554
net_created=0
cfg_created=0
reverse_created=0
fixture_pid=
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
    [[ $reverse_created != 1 ]] || device reverse --remove tcp:18404 >/dev/null 2>&1
    [[ -z $emulator_pid ]] || device emu kill >/dev/null 2>&1
    # This server can only be the new namespace-local ADB server, never the runner's.
    inside "$adb" kill-server >/dev/null 2>&1
    # Stop only processes still in our private network namespace (e.g. the fixture).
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
    for log in "$work"/{emulator,fixture,instrument-a,instrument-b}.log; do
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
inside python3 "$fixture" --port 18404 >"$work/fixture.log" 2>&1 &
fixture_pid=$!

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
kill -0 "$fixture_pid" 2>/dev/null || die 'fixture exited'
assert_isolation
listeners=$(sudo -n /usr/sbin/ip netns exec "$ns" ss -H -ltnp)
# Verify actual owners of the isolated ADB server, emulator console and fixture.
for port in 5037 5554 18404; do
  pid=$(awk -v suffix=":$port" '$4 ~ (suffix "$") && match($0, /pid=[0-9]+/) {
    print substr($0, RSTART + 4, RLENGTH - 4); exit
  }' <<<"$listeners")
  [[ $pid =~ ^[0-9]+$ && $(sudo -n stat -Lc '%d:%i' "/proc/$pid/ns/net") == "$namespace_id" ]] ||
    die "could not verify listener namespace for port $port"
  if [[ $port == 18404 ]]; then fixture_listener_pid=$pid; fi
done
device reverse --no-rebind tcp:18404 tcp:18404
reverse_created=1
device reverse --list | grep -Eq '(^|[[:space:]])tcp:18404[[:space:]]+tcp:18404$' ||
  die 'expected guest reverse mapping missing'
# Write on the guest itself. Keep the writer open briefly so toybox nc cannot
# see stdin EOF and tear down the adb reverse socket ahead of the HTTP reply.
if ! device shell -T \
  '{ printf "GET /fixture/status HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"; sleep 5; } | toybox nc -w 3 127.0.0.1 18404' \
  >"$work/guest-http.bin"; then
  die "guest probe transport failed or timed out ($(wc -c <"$work/guest-http.bin") bytes)"
fi
python3 - "$work/guest-http.bin" <<'PY' || die 'fixture not positively verified from guest'
import http.client
import io
import json
from pathlib import Path
import sys

raw = Path(sys.argv[1]).read_bytes()
print(f"MAP-04 guest HTTP received {len(raw)} bytes")
if not 0 < len(raw) <= 8192:
    raise SystemExit("fixture HTTP response is empty or oversized")

class ProbeSocket:
    def makefile(self, mode):
        return io.BytesIO(raw)

response = http.client.HTTPResponse(ProbeSocket())
response.begin()
if response.status != 200 or response.headers.get_content_type() != "application/json":
    raise SystemExit("fixture HTTP status or content type did not match")
data = json.loads(response.read())
if not (type(data.get("a_requested")) is int and data["a_requested"] == 0
        and type(data.get("b_requested")) is int and data["b_requested"] == 0
        and data.get("b_released") is False):
    raise SystemExit("fixture was not in the expected initial state")
PY
# Do not probe a real third-party address. Nonzero connection results plus the
# structural host proof establish the fail-closed guest path.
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
check_instrumentation() {
  local log=$1
  [[ $(grep -Fxc 'OK (1 test)' "$log") == 1 ]] &&
    ! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|shortMsg=' "$log"
}
inside timeout 120s "$adb" -s "$serial" shell am instrument -w -e class \
  'app.kiloquest.Map04NativePhaseATest#writeCompleteAThenCancelBlockedB' \
  app.kiloquest.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$work/instrument-a.log"
check_instrumentation "$work/instrument-a.log" || die 'expected one successful native Phase A test'
printf 'MAP04_NATIVE_PHASE_A_PASS app=%s test=%s serial=%s\n' "$2" "$4" "$serial"

# Preserve emulator disk and app data. Terminate only the exact disposable test
# package, so no Phase A code can make requests during the final host snapshot.
device shell am force-stop app.kiloquest
process_state=$(device shell 'if pidof app.kiloquest >/dev/null; then echo running; else echo stopped; fi' | tr -d '\r')
[[ $process_state == stopped ]] || die 'Phase A process survived force-stop'
device reverse --remove tcp:18404
reverse_created=0
guest_reverse=$(device reverse --list)
if grep -Eq '(^|[[:space:]])tcp:18404([[:space:]]|$)' <<<"$guest_reverse"; then
  die 'guest fixture forwarding still present'
fi

# Read synthetic counters directly inside the host namespace. The Android app
# is stopped and no longer has the reverse path. Do not fetch a C tile here.
inside timeout 6s python3 -c '
import http.client
import json
conn = http.client.HTTPConnection("127.0.0.1", 18404, timeout=3)
conn.request("GET", "/fixture/status")
response = conn.getresponse()
assert response.status == 200 and response.headers.get_content_type() == "application/json"
data = json.loads(response.read(8192))
tiles = data["tiles"]
assert type(tiles) is dict and tiles["4/4/6"] > 0 and tiles["4/11/6"] > 0
assert data["a_requested"] > 0 and data["b_requested"] > 0 and data["b_released"] is True
assert data["b_timed_out"] == 0
assert "4/1/12" not in tiles or (type(tiles["4/1/12"]) is int and tiles["4/1/12"] == 0)
print("MAP-04 synthetic host counters: A>0 B>0 B released, C requests=0")
' || die 'final synthetic host snapshot cannot attest Phase A coverage and uncached C'

[[ $fixture_listener_pid =~ ^[0-9]+$ &&
   $(sudo -n stat -Lc '%d:%i' "/proc/$fixture_listener_pid/ns/net") == "$namespace_id" ]] ||
  die 'fixture PID is no longer the verified isolated listener'
sudo -n kill -TERM "$fixture_listener_pid"
fixture_deadline=$((SECONDS + 8))
while true; do
  remaining_listener=$(inside ss -H -ltn 'sport = :18404') || die 'could not inspect fixture listener shutdown'
  [[ -n $remaining_listener ]] || break
  (( SECONDS < fixture_deadline )) || die 'host fixture listener did not stop'
  sleep 0.2
done
assert_isolation
# Phase B also independently requires an actual refused connection from inside
# the app and asserts a different PID against the evidence stored by Phase A.
inside timeout 120s "$adb" -s "$serial" shell am instrument -w -e class \
  'app.kiloquest.Map04OfflineRasterTest#renderCachedAAndUncachedCAfterOfflineRestart' \
  -e map04_isolated_c_unrequested yes \
  app.kiloquest.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$work/instrument-b.log"
check_instrumentation "$work/instrument-b.log" || die 'expected one successful native Phase B test'
printf 'MAP04_NATIVE_PHASE_B_PASS app=%s test=%s serial=%s\n' "$2" "$4" "$serial"
