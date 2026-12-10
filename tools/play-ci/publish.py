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
CORE_LIFECYCLE_URLS = {track: f"{BASE.rsplit('/', 1)[0]}/tracks/{track}/releases"
                       for track in ("internal", "wear:internal")}
UPLOAD = BASE.replace(".com/androidpublisher/", ".com/upload/androidpublisher/")
CORE_REF = "refs/heads/release/kiloquest-0.2.0"
WEAR_REF = "refs/heads/feature/wearos-pause-planner"
PROD_REF = "refs/heads/release/production"
TARGETS = {CORE_REF: "internal", WEAR_REF: "wear:internal", PROD_REF: "production"}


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
            proof.get("track") == "internal" and proof.get("outcome") == "committed-and-verified",
            "production requires exact-commit verified phone Core proof")
    require(re.fullmatch(r"[a-f0-9]{64}", proof.get("aab_sha256", "")) is not None, "invalid bundle proof")
    return parse_code(proof.get("version_code"))


class Play:
    def __init__(self, token):
        require(bool(token) and "\n" not in token, "missing or invalid Play token")
        self.token = token
        self.opener = urllib.request.build_opener(NoRedirect)

    def call(self, method, url, data=None, binary=False):
        require(url == BASE or url.startswith(BASE + "/") or url.startswith(UPLOAD + "/")
                or (method == "GET" and data is None and not binary and url in CORE_LIFECYCLE_URLS.values()),
                "invalid API origin")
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
    require(target in ("internal", "wear:internal"), "non-test destination")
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
        tested = active_release(edit.track("internal"), version)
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


LIFECYCLE_PREFIX = "RELEASE_LIFECYCLE_STATE_"
LIFECYCLE_STATES = set("UNSPECIFIED DRAFT NOT_SENT_FOR_REVIEW IN_REVIEW APPROVED_NOT_PUBLISHED NOT_APPROVED PUBLISHED".split())


def read_core_release_status(api, target):
    require(target in CORE_LIFECYCLE_URLS, "unsupported Core track")
    response = api.call("GET", CORE_LIFECYCLE_URLS[target])
    require(isinstance(response, dict), "invalid Core release report")
    # Protobuf JSON may omit an empty repeated field. An empty report never
    # establishes that any version code is unused or eligible for an upload.
    releases = response.get("releases", [])
    require(isinstance(releases, list) and len(releases) <= 20, "invalid Core release list")
    observed = {}
    for release in releases:
        require(isinstance(release, dict) and release.get("track") == target, "Core track mismatch")
        state = release.get("releaseLifecycleState", "")
        require(isinstance(state, str) and state.startswith(LIFECYCLE_PREFIX)
                and state[len(LIFECYCLE_PREFIX):] in LIFECYCLE_STATES, "unknown Core lifecycle state")
        artifacts = release.get("activeArtifacts", [])
        require(isinstance(artifacts, list), "invalid Core artifact list")
        for artifact in artifacts:
            require(isinstance(artifact, dict) and type(artifact.get("versionCode")) is int,
                    "invalid Core artifact version")
            code = parse_code(artifact["versionCode"])
            require(code not in observed, "duplicate code in Core release report")
            observed[code] = state[len(LIFECYCLE_PREFIX):]
    return dict(sorted(observed.items()))


def check_core_access(api, target):
    require(target in ("internal", "wear:internal"), "preflight only supports the Core identity")
    with api.edit() as edit:
        print("Created a disposable Play edit.", flush=True)
        try:
            response = api.call("GET", f"{edit.path}/tracks")
        except Blocked as error:
            raise Blocked(f"tracks.list in disposable edit: {error}") from None
        tracks = response.get("tracks")
        require(isinstance(tracks, list) and all(isinstance(t, dict) for t in tracks),
                "tracks.list did not provide a valid inventory")
        for name in ("internal", "wear:internal"):
            exists = any(t.get("track") == name for t in tracks)
            print(f"Track {name} visible: {str(exists).lower()}")
        require(sum(t.get("track") == target for t in tracks) == 1,
                f"tracks.list did not return exactly one expected target {target}; no track assumed")
    print(f"Core identity can read {target}; no upload or commit performed.")


def main():
    p = argparse.ArgumentParser()
    mode = p.add_mutually_exclusive_group()
    mode.add_argument("--preflight", action="store_true")
    mode.add_argument("--track-status", action="store_true")
    p.add_argument("--version-code")
    p.add_argument("--version-name")
    p.add_argument("--bundle", type=Path)
    p.add_argument("--proof", type=Path)
    args = p.parse_args()
    target = target_for(os.environ.get("GITHUB_REF"), os.environ.get("GITHUB_EVENT_NAME"))
    api = Play(os.environ.get("PLAY_TOKEN", ""))
    if args.track_status:
        require(target in CORE_LIFECYCLE_URLS and not any((args.bundle, args.proof, args.version_code, args.version_name)),
                "Core status read does not accept publish parameters")
        result = {track: read_core_release_status(api, track) for track in CORE_LIFECYCLE_URLS}
        print(json.dumps(result, sort_keys=True))
        return
    if args.preflight:
        check_core_access(api, target)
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
