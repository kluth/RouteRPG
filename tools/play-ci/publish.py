#!/usr/bin/env python3
"""Narrow, fail-closed Google Play edit client; tests use no credentials."""
import argparse
import contextlib
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

PACKAGE = "cloud.kluth.kiloquest"
BASE = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}/edits"
APP = BASE.removesuffix("/edits")
UPLOAD = BASE.replace(".com/androidpublisher/", ".com/upload/androidpublisher/")
CORE_REF = "refs/heads/release/kiloquest-0.2.0"
WEAR_REF = "refs/heads/feature/wearos-pause-planner"
PROD_REF = "refs/heads/release/production"
TARGETS = {CORE_REF: "qa", WEAR_REF: "wear:qa", PROD_REF: "production"}


class Blocked(RuntimeError):
    pass


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def require(condition, reason):
    if not condition:
        raise Blocked(reason)


def target_for(ref, event):
    require(event == "push" and ref in TARGETS, "unsupported event or branch")
    return TARGETS[ref]


def parse_code(value):
    text = str(value)
    require(re.fullmatch(r"[1-9][0-9]{0,9}", text) is not None, "invalid versionCode")
    code = int(text)
    require(code <= 2100000000, "versionCode outside Google Play limits")
    return code


def codes(track):
    return [parse_code(v) for r in track.get("releases", []) for v in r.get("versionCodes", [])]


def active_release(track, expected):
    completed = [r for r in track.get("releases", []) if r.get("status") == "completed"]
    all_codes = [parse_code(v) for r in completed for v in r.get("versionCodes", [])]
    matches = [r for r in completed if expected in [parse_code(v) for v in r.get("versionCodes", [])]]
    require(len(track.get("releases", [])) == 1 and len(matches) == 1 and all_codes == [expected], "not the sole completed release on target track")
    return matches[0]


def validate_proof(proof, sha):
    require(re.fullmatch(r"[a-f0-9]{40}", sha) is not None, "invalid source SHA")
    require(proof.get("source_sha") == sha and proof.get("package") == PACKAGE and
            proof.get("track") == "qa" and proof.get("outcome") == "committed-and-verified",
            "production requires exact-commit verified phone Core proof")
    require(re.fullmatch(r"[a-f0-9]{64}", proof.get("aab_sha256", "")) is not None, "invalid bundle proof")
    return parse_code(proof.get("version_code"))


class Play:
    def __init__(self, token):
        require(bool(token) and "\n" not in token, "missing or invalid Play token")
        self.token = token
        self.opener = urllib.request.build_opener(NoRedirect)

    def call(self, method, url, data=None, binary=False):
        require(url == BASE or url.startswith(BASE + "/") or url.startswith(UPLOAD + "/") or
                (method == "GET" and re.fullmatch(re.escape(APP) + r"/tracks/(?:wear:)?(?:internal|qa)/releases", url)), "invalid API origin")
        body = data if binary or data is None else json.dumps(data).encode()
        headers = {"Authorization": f"Bearer {self.token}", "Accept": "application/json"}
        if body is not None:
            headers["Content-Type"] = "application/octet-stream" if binary else "application/json"
        request = urllib.request.Request(url, data=body, method=method, headers=headers)
        try:
            with self.opener.open(request, timeout=160) as result:
                raw = result.read()
                return json.loads(raw) if raw else {}
        except urllib.error.HTTPError as error:
            # Public CI logs: emit only protocol status/reason codes, never an API error body.
            tags = []
            try:
                payload = json.loads(error.read(65536)).get("error", {})
                for tag in [payload.get("status"), *[d.get("reason") for k in ("errors", "details")
                                                    for d in payload.get(k, []) if isinstance(d, dict)]]:
                    if isinstance(tag, str) and re.fullmatch(r"[a-zA-Z][a-zA-Z0-9_]{0,60}", tag):
                        tags.append(tag)
            except (ValueError, TypeError, AttributeError):
                pass
            reason = f" ({', '.join(dict.fromkeys(tags))})" if tags else ""
            raise Blocked(f"Play returned HTTP {error.code} for {method}{reason}; no automatic retry") from None
        except (OSError, ValueError):
            raise Blocked(f"Invalid or unavailable Play API response for {method}; no automatic retry") from None

    @contextlib.contextmanager
    def edit(self):
        uid = self.call("POST", BASE, {}).get("id", "")
        require(re.fullmatch(r"[a-zA-Z0-9._~-]+", uid) is not None, "invalid edit ID")
        txn = Edit(self, uid)
        try:
            yield txn
        finally:
            if not txn.committed:
                try:
                    self.call("DELETE", txn.path)
                except Blocked:
                    print("Temporary edit cleanup could not be verified.", file=sys.stderr)


class Edit:
    def __init__(self, api, uid):
        self.api = api
        self.uid = uid
        self.path = f"{BASE}/{uid}"
        self.committed = False

    def track(self, name):
        require(name in TARGETS.values(), "unknown track")
        response = self.api.call("GET", f"{self.path}/tracks/{name}")
        require(response.get("track") == name, "Play track differs from expected target")
        return response

    def publish(self, target, release):
        require(target in TARGETS.values(), "unknown track")
        self.api.call("PUT", f"{self.path}/tracks/{target}", {"track": target, "releases": [release]})
        self.api.call("POST", f"{self.path}:validate")
        # Never retry a write with ambiguous outcome; reconcile via read-only Play status.
        self.api.call("POST", f"{self.path}:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW")
        self.committed = True


def push_core(api, target, version, name, bundle):
    require(target in ("qa", "wear:qa"), "non-test destination")
    require(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(-wear)?", name) is not None, "invalid version name")
    with api.edit() as edit:
        target_track = edit.track(target)
        require(not any(r.get("status") in ("draft", "halted", "inProgress") for r in target_track.get("releases", [])),
                "an unfinished release already exists on the target track")
        require(len(codes(target_track)) <= 1, "multiple active artifacts require manual migration")
        tracks = edit.api.call("GET", f"{edit.path}/tracks").get("tracks")
        require(isinstance(tracks, list) and any(t.get("track") == target for t in tracks),
                "package-wide version check unavailable")
        require(version > max([0] + [v for t in tracks for v in codes(t)]),
                "versionCode not above current Play versions")
        response = edit.api.call("POST", f"{UPLOAD}/{edit.uid}/bundles?uploadType=media", bundle, binary=True)
        require(parse_code(response.get("versionCode")) == version, "upload reported a different version")
        edit.publish(target, {"name": name, "status": "completed", "versionCodes": [str(version)]})
    with api.edit() as check:
        active_release(check.track(target), version)


def push_production(api, proof, sha):
    version = validate_proof(proof, sha)
    with api.edit() as edit:
        tested = active_release(edit.track("qa"), version)
        prod = edit.track("production")
        require(not any(r.get("status") != "completed" for r in prod.get("releases", [])),
                "production already has a staged, held or draft release")
        require(len(codes(prod)) <= 1, "multiple production artifacts require manual migration")
        require(version > max([0] + codes(prod)), "production is already at this version or newer")
        payload = {"status": "completed", "versionCodes": [str(version)]}
        if tested.get("name"):
            payload["name"] = tested["name"]
        if tested.get("releaseNotes"):
            payload["releaseNotes"] = tested["releaseNotes"]
        edit.publish("production", payload)
    with api.edit() as check:
        active_release(check.track("production"), version)


def check_core_access(api, target):
    require(target in ("qa", "wear:qa"), "preflight only supports the Core identity")
    with api.edit() as edit:
        print("Created a disposable Play edit.", flush=True)
        try:
            response = api.call("GET", f"{edit.path}/tracks")
        except Blocked as error:
            raise Blocked(f"tracks.list in disposable edit: {error}") from None
        tracks = response.get("tracks")
        require(isinstance(tracks, list) and all(isinstance(t, dict) for t in tracks),
                "tracks.list did not provide a valid inventory")
        for name in ("qa", "wear:qa"):
            exists = any(t.get("track") == name for t in tracks)
            print(f"Track {name} visible: {str(exists).lower()}")
        require(sum(t.get("track") == target for t in tracks) == 1,
                f"tracks.list did not return exactly one expected target {target}; no track assumed")
    print(f"Core identity can read {target}; no upload or commit performed.")



def diagnose_core(api):
    """Match the two known private releases. No artifact or track writes."""
    expected = {"internal": 21, "qa": 21, "wear:internal": 20, "wear:qa": 20}
    with api.edit() as edit:
        inventory = api.call("GET", f"{edit.path}/tracks").get("tracks", [])
        require(isinstance(inventory, list) and all(isinstance(t, dict) for t in inventory),
                "invalid track inventory")
        print(f"Edit inventory count: {len(inventory)}", flush=True)
        for version in (21, 20):
            hits = [t for t in inventory if version in codes(t)]
            aliases = sorted({t["track"] for t in hits if t.get("track") in expected})
            print(f"Build {version}: {len(hits)} inventory matches; recognized labels: {', '.join(aliases) or 'none'}")
        for name, version in expected.items():
            try:
                entry = api.call("GET", f"{edit.path}/tracks/{name}")
                print(f"{name}: edit lookup returned matching label={entry.get('track') == name}; current build={version in codes(entry)}")
            except Blocked as error:
                print(f"{name}: edit lookup: {error}")
            try:
                releases = api.call("GET", f"{APP}/tracks/{name}/releases").get("releases", [])
                matching = [r for r in releases if r.get("releaseLifecycleState") == "RELEASE_LIFECYCLE_STATE_PUBLISHED"
                            and any(a.get("versionCode") == version for a in r.get("activeArtifacts", []))]
                returned = sorted({r["track"] for r in matching if r.get("track") in expected})
                print(f"{name}: lifecycle reports published build {version}={bool(matching)}; recognized labels: {', '.join(returned) or 'none'}")
            except Blocked as error:
                print(f"{name}: lifecycle lookup: {error}")
        try:
            inventory = api.call("GET", f"{edit.path}/bundles").get("bundles", [])
            print(f"Bundle inventory: phone21={any(b.get('versionCode') == 21 for b in inventory)}; wear20={any(b.get('versionCode') == 20 for b in inventory)}")
        except Blocked as error:
            print(f"Bundle inventory: {error}")
    print("Diagnostic only: no bundle upload, no track update, no commit.")


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--preflight", action="store_true")
    p.add_argument("--version-code")
    p.add_argument("--version-name")
    p.add_argument("--bundle", type=Path)
    p.add_argument("--proof", type=Path)
    args = p.parse_args()
    target = target_for(os.environ.get("GITHUB_REF"), os.environ.get("GITHUB_EVENT_NAME"))
    api = Play(os.environ.get("PLAY_TOKEN", ""))
    if args.preflight:
        require(target != 'production', 'Core diagnosis cannot use production')
        diagnose_core(api)
        return
    require(os.environ.get("PLAY_CONSOLE_CLEAR") == "true", "Play console change freeze not confirmed")
    sha = os.environ.get("GITHUB_SHA", "")
    if target == "production":
        require(os.environ.get("PLAY_PUBLIC_READY") == "true", "production prerequisites are not enabled")
        require(args.proof and not args.bundle, "production promotes a proven build; no upload")
        push_production(api, json.loads(args.proof.read_text()), sha)
    else:
        require(args.bundle and args.proof and re.fullmatch(r"[a-f0-9]{40}", sha), "missing bundle or proof path")
        import hashlib
        version = parse_code(args.version_code)
        content = args.bundle.read_bytes()
        push_core(api, target, version, args.version_name, content)
        args.proof.write_text(json.dumps({
            "source_sha": sha, "package": PACKAGE, "track": target,
            "aab_sha256": hashlib.sha256(content).hexdigest(),
            "version_code": version, "outcome": "committed-and-verified",
        }) + "\n")
    print(f"Verified completed release on {target}. Play review/distribution is separate.")


if __name__ == "__main__":
    try:
        main()
    except (Blocked, OSError, ValueError) as error:
        print(f"Stopped: {error}", file=sys.stderr)
        sys.exit(1)
