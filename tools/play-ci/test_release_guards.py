"""No-network regression coverage for two release boundaries."""
import os
import unittest
from unittest.mock import patch

from publish import CORE_REF, PROD_REF, WEAR_REF, Blocked, main, push_core
from test_publish import FakePlay, release


class ReleaseGuardTests(unittest.TestCase):
    def test_exact_published_code_cannot_be_uploaded_again_on_either_form_factor(self):
        for occupied in ("internal", "wear:internal"):
            for destination in ("internal", "wear:internal"):
                with self.subTest(occupied=occupied, destination=destination):
                    fake = FakePlay()
                    fake.current[occupied]["releases"] = [release(1011)]
                    name = "0.2.111" if destination == "internal" else "0.1.111-wear"
                    with self.assertRaisesRegex(Blocked, "not above"):
                        push_core(fake, destination, 1011, name, b"signed-fixture")
                    self.assertEqual(fake.mutations(), [])
                    self.assertEqual(fake.current[occupied]["releases"], [release(1011)])
                    self.assertEqual([method for method, _ in fake.log],
                                     ["POST", "GET", "GET", "DELETE"])

    def test_cli_with_unverified_console_freeze_cannot_even_open_an_edit(self):
        for ref in (CORE_REF, WEAR_REF, PROD_REF):
            for flag in (None, "false", "TRUE"):
                with self.subTest(ref=ref, flag=flag):
                    fake = FakePlay()
                    env = {"GITHUB_REF": ref, "GITHUB_EVENT_NAME": "push",
                           "PLAY_TOKEN": "fixture-local-only", "PLAY_PUBLIC_READY": "true"}
                    if flag is not None:
                        env["PLAY_CONSOLE_CLEAR"] = flag
                    with patch.dict(os.environ, env, clear=True), patch("sys.argv", ["publish.py"]), \
                         patch("publish.Play", return_value=fake):
                        with self.assertRaisesRegex(Blocked, "change freeze not confirmed"):
                            main()
                    self.assertEqual(fake.log, [])

    def test_read_only_preflight_still_works_while_writes_are_disabled(self):
        fake = FakePlay()
        env = {"GITHUB_REF": CORE_REF, "GITHUB_EVENT_NAME": "push",
               "PLAY_TOKEN": "fixture-local-only", "PLAY_CONSOLE_CLEAR": "false"}
        with patch.dict(os.environ, env, clear=True), patch("sys.argv", ["publish.py", "--preflight"]), \
             patch("publish.Play", return_value=fake):
            main()
        self.assertEqual([method for method, _ in fake.log], ["POST", "GET", "DELETE"])
        self.assertEqual(fake.mutations(), [])


if __name__ == "__main__":
    unittest.main()
