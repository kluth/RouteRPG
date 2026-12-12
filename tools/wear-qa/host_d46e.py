#!/usr/bin/env python3
"""Read-driven signed Wear OS AVD smoke probe. Never runs against a physical device."""
import datetime
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB, SERIAL = sys.argv[1:]
PKG = "cloud.kluth.kiloquest.wear.debug"
PLANNER = PKG + "/app.kiloquest.wear.WearActivity"
COCKPIT = PKG + "/app.kiloquest.wear.PauseCockpitActivity"
LABELS = ("SHORT_TEXT_CONTROL", "NEUTRAL_COLD", "DIRECT_COLD", "NEUTRAL_ACTIVE",
          "DIRECT_OVER_COCKPIT", "TIMER_UNCHANGED", "BACK", "RECENTS", "TILE")
result = {label: ("NOT_RUN", "prerequisite_not_observed") for label in LABELS}

class Unknown(Exception):
    pass

def call(*args, check=True, timeout=14):
    p = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True,
                       encoding="utf-8", errors="replace", timeout=timeout)
    if check and p.returncode:
        raise Unknown("adb_command_unavailable")
    return p.stdout.replace("\r", "")

def shell(*args, **kw):
    return call("shell", *args, **kw)

def nodes():
    call("shell", "uiautomator", "dump", "/sdcard/kilo-host.xml", timeout=18)
    raw = call("exec-out", "cat", "/sdcard/kilo-host.xml")
    try:
        return list(ET.fromstring(raw).iter("node"))
    except ET.ParseError as ex:
        raise Unknown("hierarchy_unreadable") from ex

def clean(text):
    return re.sub(r"\s+", " ", text or "").strip().casefold()

def labels(ns):
    return {clean(n.get(a)) for n in ns for a in ("text", "content-desc")}

def wait_ui(pred, max_wait=4):
    for _ in range(max_wait):
        try:
            ns = nodes()
        except Unknown:
            time.sleep(0.7)
            continue
        if pred(ns):
            return ns
        time.sleep(0.7)
    raise Unknown("expected_system_control_not_observed")

def found(ns, names):
    names = {clean(v) for v in names}
    return [n for n in ns if names.intersection(labels([n]))]

def center(n):
    xy = re.findall(r"\d+", n.get("bounds", ""))
    if len(xy) != 4:
        raise Unknown("control_has_no_bounds")
    x, y, b, d = map(int, xy)
    if not (x < b and y < d):
        raise Unknown("control_not_visible")
    return str((x+b)//2), str((y+d)//2)

def tap(ns, names):
    n = found(ns, names)
    uniquely = {center(x) for x in n}
    if len(uniquely) != 1:
        raise Unknown("unique_control_not_observed")
    shell("input", "tap", *next(iter(uniquely)))
    time.sleep(0.7)

def scroll():
    shell("input", "swipe", "192", "275", "192", "120", "360")
    time.sleep(0.6)

def find_by_scroll(names, expected_host):
    for i in range(4):
        ns = nodes()
        if not any(n.get("package")==expected_host for n in ns):
            raise Unknown("system_picker_changed")
        if found(ns, names):
            return ns
        if i < 3:
            scroll()
    raise Unknown("choice_not_visible_in_system_picker")

def key(name):
    shell("input", "keyevent", name)
    time.sleep(0.8)

def top():
    out = shell("dumpsys", "activity", "activities", timeout=15)
    for field in ("topResumedActivity", "mResumedActivity", "ResumedActivity"):
        for line in out.splitlines():
            if field in line:
                m = re.search(r"([a-zA-Z0-9._]+/[a-zA-Z0-9._]+)", line)
                if m:
                    return m.group(1)
    return ""

def expect(component):
    for _ in range(6):
        actual = top()
        if actual == component or (actual.startswith(PKG+"/.") and
                actual.split("/",1)[1][1:] == component.split(".")[-1]):
            return
        time.sleep(0.5)
    raise Unknown("expected_foreground_component_not_verified")

def face_ready():
    key("KEYCODE_HOME")
    top_component = top()
    # Do not mistake onboarding, lockscreen, app or Play for a watch face.
    if not top_component or not top_component.startswith(("com.google.android.wearable.", "com.google.android.wear.")):
        raise Unknown("watch_face_host_not_verified")
    cl = top_component.casefold()
    if any(v in cl for v in ("setup", "settings", "store", "onboard", "appdrawer", "recents")):
        raise Unknown("watch_face_blocked_by_setup_or_non_face")
    return top_component

def picker(slot_label=None):
    face_ready()
    shell("input", "swipe", "192", "192", "192", "192", "900")
    ns = wait_ui(lambda n: bool(found(n, ["Customize", "Edit", "Customize watch face", "Edit watch face"])), 3)
    tap(ns, ["Customize", "Edit", "Customize watch face", "Edit watch face"])
    # Only use a real editor/slot exposed in host hierarchy, never hardcoded slot coordinates.
    for i in range(4):
        ns = nodes()
        if slot_label and found(ns, [slot_label]):
            tap(ns, [slot_label])
            break
        # The slot may expose its type or label, not a Flutter-style accessibility tree.
        if not slot_label and found(ns, ["Add complication", "Empty complication", "Empty slot", "Complication 1"]):
            tap(ns, ["Add complication", "Empty complication", "Empty slot", "Complication 1"])
            break
        if not found(ns, ["Complications", "Colors", "Styles", "Style"]):
            raise Unknown("complication_editor_or_slot_not_exposed")
        shell("input", "swipe", "292", "180", "93", "180", "380")
        time.sleep(0.7)
    else:
        raise Unknown("compatible_slot_not_exposed")
    ns=nodes()
    hosts={n.get("package") for n in ns if n.get("package","").startswith(("com.google.android.wearable.", "com.google.android.wear."))}
    if len(hosts) != 1:
        raise Unknown("complication_picker_host_unverified")
    return next(iter(hosts))

def assign(choice, old_slot=None):
    host=picker(old_slot)
    ns=find_by_scroll([choice],host)
    tap(ns,[choice])
    face_ready()

def date_control():
    face_ready()
    initial_labels=labels(nodes())
    assign("Date")
    date=int(shell("date", "+%s").strip())
    now=datetime.datetime.fromtimestamp(date,datetime.timezone.utc)
    values={clean(v) for v in (str(now.day), now.strftime("%b %d"), now.strftime("%a %d"),
            now.strftime("%d %b"), now.strftime("%m/%d"), now.strftime("%a, %b %d"))}
    # A standalone bare numeral may be the hour, so require a date-like readable label.
    values.discard(str(now.day))
    values.difference_update(initial_labels)
    if not values:
        raise Unknown("date_control_not_distinguishable")
    wait_ui(lambda ns: any(any(v in labels([n]) for v in values) for n in ns),3)

def activate(label, component, cold=False):
    face_ready()
    if cold:
        shell("am", "kill", PKG)
        if shell("pidof", PKG, check=False).strip():
            raise Unknown("cold_process_not_verified")
    ns=wait_ui(lambda ns: bool(found(ns,[label])),3)
    tap(ns,[label])
    expect(component)

def prefs():
    output=call("exec-out","run-as",PKG,"cat","shared_prefs/local_pause.xml")
    try:
        p=ET.fromstring(output)
        return {n.get("name"):n.get("value",n.text) for n in p}
    except ET.ParseError as ex:
        raise Unknown("timer_state_unreadable") from ex

def stage(label, fn):
    try:
        fn()
        result[label]=("PASS","observed")
        return True
    except (Unknown, ValueError, subprocess.TimeoutExpired) as ex:
        why=str(ex) if isinstance(ex,Unknown) else "observation_failed_or_timed_out"
        result[label]=("NOT_RUN",why)
        return False

def main():
    if SERIAL != "emulator-5580" or call("emu","avd","name").splitlines()[0] != "kilo_host_qa":
        raise SystemExit("Refusing non-designated emulator")
    if shell("getprop","ro.build.version.sdk").strip() != "36":
        raise SystemExit("Refusing wrong Android SDK")
    # Simulate physical unplugging only on the already-verified disposable AVD.
    # Do not dismiss a lock, change onboarding, or sign into anything.
    call("emu","power","ac","off")
    call("emu","power","status","discharging")
    battery=shell("dumpsys","battery")
    if not re.search(r"^\s*AC powered: false\s*$",battery,re.M):
        raise Unknown("virtual_ac_disconnect_not_verified")
    print("WEAR_VIRTUAL_AC_DISCONNECTED verified",flush=True)
    key("KEYCODE_WAKEUP")
    # Independent package smoke, never a watch-face shortcut success.
    start=shell("am","start","-W","-n",PLANNER)
    for line in start.splitlines():
        if re.fullmatch(r"(Status: (ok|timeout)|Activity: [A-Za-z0-9._/]+)",line.strip()):
            print("WEAR_START",line.strip(),flush=True)
    expect(PLANNER)
    print("WEAR_FOCUSED_PLANNER verified",flush=True)
    wait_ui(lambda ns: any(n.get("package")==PKG for n in ns) and bool(found(ns,["Start break","Pause starten","Plan your breaks","Kilo Quest"])),5)
    print("WEAR_APP_ENTRY PASS",flush=True)
    if not stage("SHORT_TEXT_CONTROL",date_control):
        return
    if not stage("NEUTRAL_COLD",lambda: (assign("Kilo Quest: Shortcut","Date"),
                                         activate("Kilo",PLANNER,cold=True))):
        return
    control=["Start break","Pause starten"]
    for _ in range(3):
        observed=nodes()
        if found(observed,control):
            tap(observed,control)
            break
        expect(PLANNER)
        scroll()
    else:
        raise Unknown("start_break_control_not_visible")
    before=prefs()
    if before.get("break") != "true" or int(before.get("end") or 0) <= 0 or not before.get("reminder_owner"):
        result["TIMER_UNCHANGED"]=("NOT_RUN","active_timer_not_verified")
        return
    if not stage("NEUTRAL_ACTIVE",lambda: activate("Kilo",COCKPIT)):
        return
    if not stage("DIRECT_OVER_COCKPIT",lambda: (assign("Kilo Quest: Always open planner","Kilo"),
                                                activate("Planner",PLANNER))):
        return
    if prefs() != before:
        result["TIMER_UNCHANGED"]=("FAIL","timer_store_changed_on_read_only_tap")
        return
    result["TIMER_UNCHANGED"]=("PASS","exact_start_end_owner_and_store")
    def check_back():
        key("KEYCODE_BACK")
        current=top()
        if current == COCKPIT:
            result["BACK"]=("FAIL","back_showed_displaced_cockpit")
            raise Unknown("back_not_face")
        wait_ui(lambda ns: bool(found(ns,["Planner"])),3)
    if not stage("BACK",check_back) and top() == COCKPIT:
        result["BACK"]=("FAIL","back_showed_displaced_cockpit")
    # Recents availability varies by host; never interpret KEYCODE_APP_SWITCH dispatch as proof.
    def check_recents():
        key("KEYCODE_APP_SWITCH")
        ns=wait_ui(lambda ns: bool(found(ns,["Recent apps","Recents"])),2)
        entries=[n for n in found(ns,["Kilo Quest"]) if n.get("clickable")=="true"]
        if len(entries) != 1:
            raise Unknown("unique_visible_recent_entry_not_verified")
    stage("RECENTS",check_recents)
    stage("DIRECT_COLD",lambda: activate("Planner",PLANNER,cold=True))
    result["TILE"]=("NOT_RUN","manual_carousel_add_remove_required")

if __name__=="__main__":
    try:
        main()
    except (Unknown, ValueError, subprocess.TimeoutExpired) as ex:
        why=str(ex) if isinstance(ex,Unknown) else "observation_failed_or_timed_out"
        print("WEAR_APP_OR_HOST_CHECK_INCOMPLETE",why,flush=True)
        try:
            observed=top()
            if re.fullmatch(r"[A-Za-z0-9._/]+",observed):
                print("WEAR_TOP_COMPONENT",observed,flush=True)
            n=nodes()
            print("WEAR_HIERARCHY_EXACT_APP_NODES",sum(x.get("package")==PKG for x in n),flush=True)
        except (Unknown,subprocess.TimeoutExpired):
            print("WEAR_HIERARCHY unavailable",flush=True)
    finally:
        for label in LABELS:
            status, reason = result[label]
            print("WEAR_HOST",label,status,reason,flush=True)
