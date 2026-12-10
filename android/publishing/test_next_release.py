import contextlib
import io
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

import next_release


def index(*releases):
    return {"packages": {next_release.PACKAGE: {"versions": {
        str(code): {"manifest": {"versionName": name, "versionCode": code}}
        for name, code in releases
    }}}}


class NextReleaseTest(unittest.TestCase):
    def test_minor_and_major_bumps(self):
        self.assertEqual(next_release.next_version("1.5"), "1.6")
        self.assertEqual(next_release.next_version("1.9"), "1.10")
        self.assertEqual(next_release.next_version("1.5", major=True), "2.0")
        self.assertEqual(next_release.next_version("1.5.7"), "1.6.0")
        self.assertEqual(next_release.next_version("1.5.7", major=True), "2.0.0")

    def test_rejects_ambiguous_versions(self):
        for name in ("1", "v1.5", "1.5-beta", "01.5", "1.5.0.1", "", None):
            with self.subTest(name=name), self.assertRaises(ValueError):
                next_release.next_version(name)

    def test_latest_is_selected_by_code_not_name_or_index_order(self):
        self.assertEqual(
            next_release.latest_release(index(("1.9", 8), ("1.10", 10), ("9.0", 9))),
            ("1.10", 10),
        )

    def test_missing_or_invalid_releases_fail_closed(self):
        for data in ({}, index(), index(("1.5", "7")), index(("1.5", True))):
            with self.subTest(data=data), self.assertRaises(ValueError):
                next_release.latest_release(data)

    def test_delegates_from_any_directory_using_configured_publisher(self):
        with tempfile.TemporaryDirectory() as directory:
            publisher = Path(directory)
            (publisher / "publish_release.py").write_text(
                "def fetch_index(profile): return " + repr(index(("1.5", 7))) + "\n"
            )
            (publisher / "release_common.py").write_text(
                "def load_profile(path, package): return {}\n"
            )
            with patch.dict(os.environ, HUCKABY_PUBLISHER_DIR=directory), \
                    patch.dict(sys.modules), patch.object(sys, "path", sys.path.copy()), \
                    patch("next_release.subprocess.run") as run, \
                    contextlib.redirect_stdout(io.StringIO()):
                sys.modules.pop("publish_release", None)
                sys.modules.pop("release_common", None)
                next_release.main(["--major", "--dry-run"])
                run.assert_called_once_with([
                    "bash", str(next_release.PROJECT / "android/publish-release.sh"),
                    "--version", "2.0", "--version-code", "8", "--dry-run",
                ], check=True)

    def test_make_routes_flags_and_rejects_invalid_options_without_publishing(self):
        for variables, flags in (
            ([], []), (["MAJOR=1"], ["--major"]),
            (["DRY_RUN=1"], ["--dry-run"]),
            (["MAJOR=1", "DRY_RUN=1"], ["--major", "--dry-run"]),
        ):
            with self.subTest(variables=variables), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                (root / "Makefile").write_text((next_release.PROJECT / "Makefile").read_text())
                wrapper = root / "publish"
                wrapper.write_text("#!/bin/sh\nprintf '%s\\n' \"$*\"\n")
                wrapper.chmod(0o755)
                output = subprocess.check_output(["make", "publish", *variables], cwd=root, text=True)
                self.assertEqual(output.strip(), " ".join(flags))
                invalid = subprocess.run(["make", "publish", "MAJOR=yes"], cwd=root, capture_output=True)
                self.assertNotEqual(invalid.returncode, 0)

    def test_default_make_only_shows_help(self):
        result = subprocess.check_output(["make"], cwd=next_release.PROJECT, text=True)
        self.assertIn("Preview", result)


if __name__ == "__main__":
    unittest.main()
