"""Regression guard for the family release: no app path to remote speech recognition."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]


@unittest.skipUnless((ROOT / "app/src/main/java").is_dir(), "Android sources not on this branch")
class LocalSpeechOnly(unittest.TestCase):
    def test_android_never_constructs_default_recognizer(self):
        src = ROOT / "app/src/main/java"
        joined = "\n".join(path.read_text(encoding="utf-8") for path in src.rglob("*.kt"))
        self.assertIn("SpeechRecognizer.createOnDeviceSpeechRecognizer(context)", joined)
        self.assertNotRegex(joined, r"\bcreateSpeechRecognizer\s*\(")
        self.assertNotRegex(joined, r"\bACTION_RECOGNIZE_SPEECH\b.*startActivity")
        self.assertNotIn("EXTRA_CALLING_PACKAGE", joined)

    def test_legacy_cloud_preference_is_not_read(self):
        src = ROOT / "app/src/main/java/app/kiloquest"
        settings = (src / "Settings.kt").read_text(encoding="utf-8")
        self.assertIn('.remove(P + "cloud_speech")', settings)
        self.assertNotRegex(settings, r'getBoolean\([^\n]*"cloud_speech"')
        self.assertNotIn("set_cloud_speech", (src / "NavController.kt").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
