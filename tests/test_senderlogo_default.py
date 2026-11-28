"""senderlogo is on out of the box.

The owner keeps the station logos on by default (ADR 0002).

Run from the repository root: python3 -m unittest discover -s tests -v
"""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


def read(relative):
    path = ROOT / relative
    return path.read_text(encoding="utf-8") if path.is_file() else ""


class TestSenderlogoDefault(unittest.TestCase):

    def test_config_default_is_on(self):
        self.assertIn('<bool name="senderlogo">true</bool>', read("launcher/app/src/main/res/values/config.xml"))


if __name__ == "__main__":
    unittest.main()
