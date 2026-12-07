#!/usr/bin/env python3
"""Offline test of an exact Android catalog against the real Java Wear QA deck.

Provide a fixture directory with QuestCatalog.kt, strings-default.xml, strings-de.xml,
LookOutsideSession.java and LookOutsidePromptDeck.java from your selected QA revisions.
The script does not read other files, access network data, or invoke Android.
"""
import argparse
import pathlib
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ORDER = ("day_clouds", "bridge", "cow", "ship")
AGES = ("MINI", "EXPLORER", "PRO")


def android_rows(root):
    kotlin = (root / "QuestCatalog.kt").read_text(encoding="utf-8")
    rows = {}
    for task in ORDER:
        # Keep the pattern narrow: catalog shape/type drift requires deliberate review.
        matches = re.findall(
            rf'^\s*t\("{re.escape(task)}",\s*SPOTTING,\s*setOf\(([^)]*)\),'
            r'\s*time\s*=\s*(\w+)\),\s*$',
            kotlin, re.MULTILINE,
        )
        if len(matches) != 1:
            raise ValueError(f"{task}: expected one explicit SPOTTING catalog row")
        ages, light = matches[0]
        age_set = {x.strip() for x in ages.split(",")}
        if not age_set or not age_set.issubset(AGES) or light != "DAY":
            raise ValueError(f"{task}: unexpected eligibility {age_set!r}, {light!r}")
        rows[task] = age_set

        for locale in ("default", "de"):
            xml = ET.parse(root / f"strings-{locale}.xml").getroot()
            key = f"quest_{task}"
            values = [x for x in xml.findall("string") if x.get("name") == key]
            if len(values) != 1:
                raise ValueError(f"{locale}: missing or duplicate {key}")
            value = "".join(values[0].itertext()).strip()
            if not value or value.startswith("@") or re.search(r"%\d*\$?[dsf]", value):
                raise ValueError(f"{locale}: {key} has no standalone prompt")
    return rows


JAVA = """
package app.kiloquest.wear;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

public final class LookOutsideAndroidCatalogContract {
    public static void main(String[] args) {
        var ids = List.of("day_clouds", "bridge", "cow", "ship");
        var ages = Arrays.asList(LookOutsidePromptDeck.AgeBand.MINI,
                LookOutsidePromptDeck.AgeBand.EXPLORER, LookOutsidePromptDeck.AgeBand.PRO,
                LookOutsidePromptDeck.AgeBand.UNKNOWN, null);
        int checks = 0;
        for (var age : ages) {
            for (var light : LookOutsidePromptDeck.Visibility.values()) {
                for (int mask = 0; mask < (1 << ids.size()); mask++) {
                    var library = new HashSet<String>();
                    library.add("unrelated");
                    for (int i = 0; i < ids.size(); i++) {
                        if ((mask & (1 << i)) != 0) library.add(ids.get(i));
                    }
                    var eligible = new ArrayList<String>();
                    if (light == LookOutsidePromptDeck.Visibility.VERIFIED_DAY) {
                        for (int i = 0; i < ids.size(); i++) {
                            int allowed = Integer.parseInt(args[i]);
                            boolean ageAllowed = (age == null || age == LookOutsidePromptDeck.AgeBand.UNKNOWN)
                                    ? allowed == 7 : (allowed & switch (age) { case MINI -> 1; case EXPLORER -> 2; case PRO -> 4; default -> 0; }) != 0;
                            if (library.contains(ids.get(i)) && ageAllowed) eligible.add(ids.get(i));
                        }
                    }
                    for (int variation : new int[]{Integer.MIN_VALUE, -1, 0, 1, 2, 3, 4}) {
                        var expected = new ArrayList<String>();
                        for (int i = 0; i < Math.min(eligible.size(), 3); i++) {
                            int start = Math.floorMod(variation, eligible.size());
                            expected.add(eligible.get((start + i) % eligible.size()));
                        }
                        var actual = LookOutsidePromptDeck.snapshot(light, age, library, variation)
                                .stream().map(LookOutsideSession.Task::catalogId).toList();
                        if (!expected.equals(actual)) {
                            throw new AssertionError(light + "/" + age + "/" + mask + "/" + variation
                                    + ": expected " + expected + ", actual " + actual);
                        }
                        checks++;
                    }
                }
            }
        }
        System.out.println("PASS: " + checks + " Wear snapshots match Android metadata");
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fixture", type=pathlib.Path)
    parser.add_argument("--jdk-bin", type=pathlib.Path, required=True)
    args = parser.parse_args()
    root = args.fixture.resolve()
    rows = android_rows(root)
    with tempfile.TemporaryDirectory(prefix="wear-prompt-compile-") as tmp:
        build = pathlib.Path(tmp)
        source = build / "LookOutsideAndroidCatalogContract.java"
        source.write_text(JAVA, encoding="utf-8")
        subprocess.run([
            args.jdk_bin / "javac", "--release", "17", "-d", build, source,
            root / "LookOutsideSession.java", root / "LookOutsidePromptDeck.java",
        ], check=True)
        age_masks = [str(sum(1 << AGES.index(age) for age in rows[task])) for task in ORDER]
        subprocess.run([
            args.jdk_bin / "java", "-cp", build, "app.kiloquest.wear.LookOutsideAndroidCatalogContract",
            *age_masks,
        ], check=True)
    print("PASS: 4 exact Android SPOTTING/DAY rows and 8 explicit localized strings")


if __name__ == "__main__":
    main()
