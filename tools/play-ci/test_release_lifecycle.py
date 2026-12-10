import contextlib
import io
import json
import os
import unittest
from unittest import mock
import publish as p


def report(track, *states):
    return {"releases": [
        {"track": track, "releaseLifecycleState": p.LIFECYCLE_PREFIX + state,
         "activeArtifacts": [{"versionCode": code}], "releaseName": "not for logs"}
        for code, state in states]}


class CoreStatusTests(unittest.TestCase):
    def test_exact_dual_get_with_distinct_states_no_names(self):
        play = p.Play("synthetic-nonsecret")
        recorded = []

        def send(req, timeout):
            recorded.append((req.get_method(), req.full_url, req.data))
            track = next(k for k, v in p.CORE_LIFECYCLE_URLS.items() if v == req.full_url)
            doc = (report(track, (1015, "PUBLISHED"), (1017, "IN_REVIEW")) if track == "internal"
                   else report(track, (20, "PUBLISHED"), (1012, "DRAFT")))
            return io.BytesIO(json.dumps(doc).encode())

        out = io.StringIO()
        with mock.patch.object(p, "Play", return_value=play), mock.patch.object(play.opener, "open", side_effect=send), \
                mock.patch.dict(os.environ, {"GITHUB_REF": p.CORE_REF, "GITHUB_EVENT_NAME": "push"}), \
                mock.patch("sys.argv", ["publish.py", "--track-status"]), contextlib.redirect_stdout(out):
            p.main()
        self.assertEqual(recorded, [("GET", url, None) for url in p.CORE_LIFECYCLE_URLS.values()])
        self.assertEqual(json.loads(out.getvalue()), {"internal": {"1015": "PUBLISHED", "1017": "IN_REVIEW"},
                                                      "wear:internal": {"20": "PUBLISHED", "1012": "DRAFT"}})

    def test_no_write_payload_or_unknown_target(self):
        play = p.Play("synthetic-nonsecret")
        url = p.CORE_LIFECYCLE_URLS["internal"]
        with mock.patch.object(play.opener, "open") as opener:
            for verb, path, body in [("POST", url, None), ("GET", url, {}),
                                     ("GET", url.replace("/internal/", "/production/"), None)]:
                with self.assertRaises(p.Blocked):
                    play.call(verb, path, body)
            opener.assert_not_called()
        with self.assertRaises(p.Blocked):
            p.read_core_release_status(play, "production")

    def test_malformed_mixed_or_duplicate_records_block(self):
        bad = [[], {"releases": None}, report("wear:internal", (1017, "PUBLISHED")),
               report("internal", (1017, "FUTURE_UNKNOWN")),
               report("internal", (100, "DRAFT"), (100, "PUBLISHED")),
               report("internal", (True, "PUBLISHED"))]
        for doc in bad:
            with self.subTest(doc=doc):
                api = mock.Mock()
                api.call.return_value = doc
                with self.assertRaises(p.Blocked):
                    p.read_core_release_status(api, "internal")

    def test_empty_report_reports_no_observed_records_only(self):
        for doc in ({}, {"releases": []}):
            api = mock.Mock()
            api.call.return_value = doc
            self.assertEqual(p.read_core_release_status(api, "internal"), {})

    def test_denial_fails_closed_without_edit_or_fallback(self):
        for status in (401, 403, 404):
            play = p.Play("synthetic-nonsecret")
            err = p.urllib.error.HTTPError(p.CORE_LIFECYCLE_URLS["internal"], status, "", {}, io.BytesIO(b"private"))
            with mock.patch.object(play.opener, "open", side_effect=err) as opener:
                with self.assertRaisesRegex(p.Blocked, str(status)):
                    p.read_core_release_status(play, "internal")
                self.assertEqual(opener.call_count, 1)

    def test_known_track_get_cannot_redirect_token(self):
        handler = p.NoRedirect()
        self.assertIsNone(handler.redirect_request(None, None, 302, "", {}, "https://example.invalid/"))
