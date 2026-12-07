"""Run the exact local version-selection step without contacting GitHub or Play."""

from pathlib import Path
import re
import subprocess
import textwrap
import unittest


WORKFLOW = Path(__file__).resolve().parents[2] / ".github/workflows/play-push.yml"
PHONE = "refs/heads/release/kiloquest-0.2.0"
WEAR = "refs/heads/feature/wearos-pause-planner"


class VersionAllocatorTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        step = re.search(
            r"(?m)^        id: version\n"
            r"        shell: bash\n"
            r"        run: \|\n"
            r"((?:          [^\n]*\n)+)",
            WORKFLOW.read_text(encoding="utf-8"),
        )
        if step is None:
            raise AssertionError("Cannot locate the play-push Bash version step")
        cls.script = textwrap.dedent(step.group(1))

    def run_allocator(self, number, ref):
        # The runner normally supplies two files. Capture both append-only streams.
        return subprocess.run(
            ["bash", "-c", self.script],
            env={
                "PATH": "/usr/bin:/bin",
                "GITHUB_RUN_NUMBER": number,
                "GITHUB_REF": ref,
                "GITHUB_OUTPUT": "/dev/stdout",
                "GITHUB_ENV": "/dev/stderr",
            },
            capture_output=True,
            text=True,
            timeout=5,
            check=False,
        )

    def test_reserves_1011_and_keeps_version_names_in_sync(self):
        for number, code, patch in (
            ("1", 1001, 101),
            ("10", 1010, 110),
            ("11", 1012, 112),
            ("12", 1013, 113),
            ("999999999", 1000001000, 1000000100),
        ):
            for ref, platform, name in (
                (PHONE, "phone", f"0.2.{patch}"),
                (WEAR, "wear", f"0.1.{patch}-wear"),
            ):
                with self.subTest(number=number, ref=ref):
                    result = self.run_allocator(number, ref)
                    self.assertLessEqual(code, 2100000000)
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertEqual(
                        result.stdout, f"code={code}\nname={name}\nplatform={platform}\n"
                    )
                    self.assertEqual(
                        result.stderr,
                        f"PLAY_VERSION_CODE={code}\nPLAY_VERSION_NAME={name}\n"
                        f"PLAY_PLATFORM={platform}\n",
                    )

    def test_invalid_run_numbers_fail_without_outputs(self):
        for number in ("", "0", "011", "-1", "11x", "1000000000", "1+2", "11\n12"):
            with self.subTest(number=number):
                result = self.run_allocator(number, PHONE)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual((result.stdout, result.stderr), ("", ""))

    def test_unrelated_refs_fail_without_outputs(self):
        for ref in (
            "refs/heads/release/production",
            "refs/heads/qa/android-link-age-transport",
            "refs/tags/release/kiloquest-0.2.0",
            f"{PHONE}-lookalike",
        ):
            with self.subTest(ref=ref):
                result = self.run_allocator("11", ref)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual((result.stdout, result.stderr), ("", ""))
