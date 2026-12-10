#!/usr/bin/env python3
"""Select Music's next visible Android version and delegate to the shared publisher."""

import argparse
import os
from pathlib import Path
import re
import subprocess
import sys

PACKAGE = "com.samhuckaby.music"
PROJECT = Path(__file__).resolve().parents[2]


def latest_release(index):
    versions = index.get("packages", {}).get(PACKAGE, {}).get("versions", {})
    if not versions:
        raise ValueError("No published Music version found; use --version with android/publish-release.sh for the first release.")
    releases = [entry["manifest"] for entry in versions.values()]
    for release in releases:
        code = release.get("versionCode")
        if type(code) is not int or code <= 0:
            raise ValueError("Published Music index contains an invalid version code.")
    latest = max(releases, key=lambda release: release["versionCode"])
    return latest["versionName"], latest["versionCode"]


def next_version(current, major=False):
    # Accept ordinary two/three-part release versions, not ambiguous prerelease names.
    if not isinstance(current, str) or not re.fullmatch(
        r"(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:\.(0|[1-9][0-9]*))?", current
    ):
        raise ValueError(f"Cannot automatically increment {current!r}; use android/publish-release.sh --version VERSION.")
    parts = [int(part) for part in current.split(".")]
    result = [parts[0] + 1, 0] if major else [parts[0], parts[1] + 1]
    if len(parts) == 3:
        result.append(0)
    return ".".join(map(str, result))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--major", action="store_true", help="Increment the major version and reset minor/patch to zero")
    parser.add_argument("--dry-run", action="store_true", help="Preview only; no build, signing, SSH, or upload")
    args = parser.parse_args(argv)

    publisher = Path(os.environ.get(
        "HUCKABY_PUBLISHER_DIR", str(Path.home() / "development/app-store/publisher")
    )).expanduser().resolve()
    if not (publisher / "publish_release.py").is_file():
        raise ValueError("Shared publisher not found; set HUCKABY_PUBLISHER_DIR.")
    sys.path.insert(0, str(publisher))
    from publish_release import fetch_index
    from release_common import load_profile

    profile = load_profile(publisher / "apps.json", PACKAGE)
    current, code = latest_release(fetch_index(profile))
    upcoming = next_version(current, args.major)
    print(f"Music Android: {current} → {upcoming}", flush=True)
    command = [
        "bash", str(PROJECT / "android/publish-release.sh"), "--version", upcoming,
        # Fail before building if another publisher advances the index between our two reads.
        "--version-code", str(code + 1),
    ]
    if args.dry_run:
        command.append("--dry-run")
    subprocess.run(command, check=True)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, TypeError, OSError, subprocess.CalledProcessError) as error:
        sys.exit(f"Release failed: {error}")
