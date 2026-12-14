"""Run the actual Play package version allocator without credentials or network."""
import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest


WORKFLOW = Path(__file__).resolve().parents[2] / ".github/workflows/play-push.yml"
PHONE = "refs/heads/release/kiloquest-0.2.0"
WEAR = "refs/heads/feature/wearos-pause-planner"


def allocate(run_number, branch):
    workflow = WORKFLOW.read_text(encoding="utf-8")
    step = workflow.split("id: version\n", 1)[1]
    command = textwrap.dedent(
        step.split("run: |\n", 1)[1].split("\n      - name:", 1)[0]
    )
    with tempfile.TemporaryDirectory() as tmp:
        output = Path(tmp) / "output"
        env_file = Path(tmp) / "env"
        run = subprocess.run(
            ["bash", "--noprofile", "--norc", "-c", command],
            env={
                "PATH": os.defpath,
                "GITHUB_REF": branch,
                "GITHUB_RUN_NUMBER": str(run_number),
                "GITHUB_OUTPUT": str(output),
                "GITHUB_ENV": str(env_file),
            },
            capture_output=True,
            text=True,
            check=False,
        )
        return run.returncode, (
            dict(line.split("=", 1) for line in output.read_text().splitlines())
            if output.exists() else {}
        )


class PlayVersionAllocationTest(unittest.TestCase):
    def test_phone_after_existing_wear_1020(self):
        self.assertEqual(
            allocate(20, PHONE),
            (0, {"code": "1021", "name": "0.2.121", "platform": "phone"}),
        )

    def test_wear_after_next_phone_is_higher(self):
        self.assertEqual(
            allocate(21, WEAR),
            (0, {"code": "1022", "name": "0.1.122-wear", "platform": "wear"}),
        )

    def test_reserved_1011_is_not_generated(self):
        self.assertEqual(allocate(10, PHONE)[1]["code"], "1010")
        self.assertEqual(allocate(11, PHONE)[1]["code"], "1012")
        self.assertEqual(allocate(19, WEAR)[1]["code"], "1020")

    def test_wrong_ref_and_malformed_run_are_rejected_without_output(self):
        for run, ref in ((20, "refs/heads/release/production"), ("020", PHONE), ("0", WEAR), ("1+1", PHONE)):
            with self.subTest(run=run, ref=ref):
                status, outputs = allocate(run, ref)
                self.assertNotEqual(status, 0)
                self.assertEqual(outputs, {})


if __name__ == "__main__":
    unittest.main()
