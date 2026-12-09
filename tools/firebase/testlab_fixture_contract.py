"""Local manifest contract for a synthetic, permissionless Test Lab fixture."""
import argparse
import pathlib
import xml.etree.ElementTree as ET

NS = "{http://schemas.android.com/apk/res/android}"
APP = "app.kiloquest.testlab.fixture"
TEST = APP + ".test"
RUNNER = "androidx.test.runner.AndroidJUnitRunner"


def validate(app_text, test_text):
    app, test = map(ET.fromstring, (app_text, test_text))
    if [(root.tag, root.get("package")) for root in (app, test)] != [("manifest", APP), ("manifest", TEST)]:
        raise ValueError("unexpected package")
    for root in (app, test):
        if any(node.tag.startswith("uses-permission") for node in root):
            raise ValueError("synthetic fixture requests a permission")
        if any(root.findall(f"./application/{kind}") for kind in ("provider", "service", "receiver")):
            raise ValueError("unexpected background component")
    if app.findall("instrumentation"):
        raise ValueError("app must not declare instrumentation")
    entries = test.findall("instrumentation")
    expected = (("name", RUNNER), ("targetPackage", APP), ("targetProcesses", None))
    if len(entries) != 1 or any(entries[0].get(NS + k) != v for k, v in expected):
        raise ValueError("incorrect instrumentation target or runner")
    return "Local manifest checks passed; no Test Lab execution was attempted."


def self_test():
    app = f'<manifest xmlns:android="{NS[1:-1]}" package="{APP}"><application/></manifest>'
    test = f'<manifest xmlns:android="{NS[1:-1]}" package="{TEST}"><instrumentation android:name="{RUNNER}" android:targetPackage="{APP}"/></manifest>'
    if not validate(app, test).startswith("Local"):
        raise AssertionError("positive synthetic fixture must pass")
    cases = [
        (app.replace(APP, "cloud.kluth.kiloquest"), test),
        (app.replace("<application/>", '<uses-permission android:name="android.permission.INTERNET"/>'), test),
        (app, test.replace("<instrumentation", '<uses-permission-sdk-23 android:name="android.permission.INTERNET"/><instrumentation')),
        (app.replace("<application/>", '<application><provider/></application>'), test),
        (app, test.replace(f'android:targetPackage="{APP}"', 'android:targetPackage="cloud.kluth.kiloquest"')),
        (app, test.replace("<instrumentation", '<instrumentation android:targetProcesses="*"')),
        (app, test.replace(RUNNER, "different.Runner")),
        (app, "not xml"),
    ]
    for a, t in cases:
        try:
            validate(a, t)
        except (ValueError, ET.ParseError):
            continue
        raise AssertionError("negatives must fail closed")
    return "9 local fixture-contract cases passed; cloud tests not run."


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--self-test", action="store_true")
    p.add_argument("manifests", nargs="*")
    ns = p.parse_args()
    if ns.self_test and not ns.manifests:
        print(self_test())
    elif not ns.self_test and len(ns.manifests) == 2:
        print(validate(*(pathlib.Path(p).read_text(encoding="utf-8") for p in ns.manifests)))
    else:
        p.error("use --self-test or pass two merged XML manifests")
