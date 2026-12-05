#!/usr/bin/env bash
set -euo pipefail
bundle="$1"
bundletool="$2"
manifest="$(mktemp)"
trap 'rm -f -- "$manifest"' EXIT
LC_ALL=C jarsigner -verify "$bundle" | grep -Fx 'jar verified.'
LC_ALL=C keytool -printcert -jarfile "$bundle" | grep -F 'E8:FE:16:AD:62:E5:61:1C:95:23:89:29:7A:8C:AE:23:A3:57:96:5A:EA:34:6E:FE:C3:A8:EC:E8:30:C7:A8:23'
java -jar "$bundletool" validate --bundle="$bundle" >/dev/null
java -jar "$bundletool" dump manifest --bundle="$bundle" >"$manifest"
python3 - "$manifest" <<'PY'
import os
import sys
import xml.etree.ElementTree as ET
r = ET.parse(sys.argv[1]).getroot()
a = '{http://schemas.android.com/apk/res/android}'
wear = os.environ['PLAY_PLATFORM'] == 'wear'
bad = (r.get('package') != 'cloud.kluth.kiloquest'
       or r.get(a+'versionCode') != os.environ['PLAY_VERSION_CODE']
       or r.get(a+'versionName') != os.environ['PLAY_VERSION_NAME']
       or r.find('uses-sdk').get(a+'targetSdkVersion') != '36')
is_watch_required = any(f.get(a+'name') == 'android.hardware.type.watch' and f.get(a+'required') != 'false'
                        for f in r.findall('uses-feature'))
is_standalone = any(m.get(a+'name') == 'com.google.android.wearable.standalone' and m.get(a+'value') == 'true'
                    for m in r.findall('application/meta-data'))
has_auto = any(m.get(a+'name') == 'com.google.android.gms.car.application' for m in r.findall('application/meta-data'))
if bad or wear != is_watch_required or (wear and not is_standalone) or (not wear and not has_auto):
    raise SystemExit('Bundle manifest does not satisfy package/version/platform acceptance criteria.')
print('Bundle manifest, platform and upload signature verified.')
PY
