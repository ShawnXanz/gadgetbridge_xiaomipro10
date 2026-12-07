#!/usr/bin/env python3
"""Verify source provenance and regression checks before distributing a Xiaomi custom APK."""

import argparse
import re
import subprocess
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
REQUIRED = {
    "SleepAnalysisTest",
    "SleepDetailsParserTest",
    "DailyDetailsParserTest",
    "XiaomiSleepParityTest",
    "WorkoutDetailsParserTest",
    "WorkoutSummaryParserTest",
    "XiaomiActivityTrackProviderTest",
    "XiaomiWatchfaceServiceTest",
    "BackupArchiveWriterTest",
    "XiaomiTrendExportTest",
}


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def verify_test_results(directories):
    passed = {}
    for directory in directories:
        for report in directory.glob("TEST-*.xml"):
            suite = ElementTree.parse(report).getroot()
            full_name = suite.attrib["name"]
            name = full_name.rsplit(".", 1)[-1]
            counts = {k: int(suite.get(k, "0")) for k in ("tests", "failures", "errors", "skipped")}
            if counts["failures"] or counts["errors"]:
                raise SystemExit(f"Failed regression suite: {full_name}")
            if name in REQUIRED and (not counts["tests"] or counts["skipped"]):
                raise SystemExit(f"Required suite incomplete: {full_name}")
            if counts["tests"] and not counts["skipped"]:
                passed[name] = counts["tests"]
    missing = REQUIRED - passed.keys()
    if missing:
        raise SystemExit("Missing required regression suites: " + ", ".join(sorted(missing)))
    return sum(passed.values())


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--build-config", type=Path)
    p.add_argument("--test-results", type=Path, action="append", default=[])
    mode = p.add_mutually_exclusive_group(required=True)
    mode.add_argument("--github-branch", help="Verify HEAD against this branch on origin for a published-source build")
    mode.add_argument("--local-candidate", action="store_true", help="Verify a private candidate without claiming source is pushed")
    args = p.parse_args()

    if git("status", "--porcelain"):
        raise SystemExit("Refusing a dirty checkout: commit the intended source changes first.")
    rev = git("rev-parse", "HEAD")
    if args.github_branch:
        ref = f"refs/heads/{args.github_branch}"
        row = git("ls-remote", "--exit-code", "origin", ref)
        if row.split() != [rev, ref]:
            raise SystemExit("Refusing release: HEAD is not the current tip of the intended GitHub branch.")

    if bool(args.build_config) != bool(args.test_results):
        p.error("--build-config and at least one --test-results must be supplied together for post-build verification")
    if args.build_config:
        generated = args.build_config.read_text(encoding="utf-8")
        short = re.search(r'GIT_HASH_SHORT\s*=\s*"([0-9a-f]+)"', generated)
        if not short or not rev.startswith(short.group(1)) or not re.search(r'GIT_DIRTY_STATUS\s*=\s*""', generated):
            raise SystemExit("APK build metadata does not match this clean source revision.")
        total = verify_test_results(args.test_results)
        print(f"Verified source {rev}; {total} tests passed; all {len(REQUIRED)} required suites covered.")
    else:
        print(f"Source preflight: {rev}")
    print("Private candidate; no claim that source is pushed." if args.local_candidate else "GitHub branch verified.")


if __name__ == "__main__":
    main()
