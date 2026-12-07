# Gadgetbridge Xiaomi Smart Band 10 Pro build

This repository contains a personal Gadgetbridge build based on the authoritative
[Freeyourgadget/Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge)
repository on Codeberg.

## Local changes

- Parse Xiaomi sleep details format version 6.
- Persist sleep stages and summary data from version-6 reports.
- Decode and persist version-6 sleep HRV samples.
- Expose HRV providers for the Xiaomi Smart Band 10 Pro coordinator.
- Parse Xiaomi treadmill summary version 13 and workout details version 9.
- Preserve every Xiaomi activity file as both an external raw file and an exact
  database BLOB, including fields that are not understood or displayed yet.

## Data-preservation principle

Lossless preservation of data received from the band is a primary requirement
of this project.

- Unknown, unsupported, or currently unused fields must not be silently
  discarded when their original bytes can be retained.
- Parsing and presentation are allowed to improve later; the source bytes must
  remain available for reprocessing.
- A database migration or parser change must not replace or destroy the only
  copy of raw data.
- Existing external raw files remain supported, while database copies provide
  an independent recovery path and are included in database exports.
- Tests for new file-backed features should cover recovery when the external
  raw file is unavailable.

## Privacy

The tests use synthetic timestamps, sleep durations, and HRV values. This
repository intentionally contains no raw health-data files, Bluetooth MAC
addresses, authentication keys, application databases, or proprietary Mi
Fitness APKs.

## Upstream monitoring

The scheduled GitHub Actions workflow fetches the default branch directly from
the authoritative Codeberg repository once per day. It classifies new commits
as directly relevant, potentially relevant, or unrelated to this Xiaomi build.
Only relevant updates create a GitHub issue for manual review. The workflow
never merges upstream changes automatically.

The `upstream-snapshot` branch records the last inspected upstream state.

## Source of truth and release checks

- Start new work from this fork's own integration branch. Do not rebuild a new
  fork from each upstream change. The monitor and upstream-snapshot branch only
  identify candidates; review and test each relevant change before merging.
- Commit local customizations before packaging. A working copy that reports
  `(dirty)` in About is not a valid release source. A build, its full commit ID
  and a matching source archive should travel together. Keep the previous known
  good APK and source as a comparison point.
- The recovered phone baseline is the contents of local commit `d77ddfe` over
  `ecf89ed87` (GitHub PR #6). The August APK and local build output had equal
  bytes for every non-signature file. This baseline includes detailed v6 sleep
  and HRV display/storage, heart-rate and blood-oxygen parsing, and the earlier
  treadmill and raw-data behavior. Do not replace those with generic upstream
  implementations without tests establishing equivalent behavior.
- Use `python3 tools/verify_xiaomi_release.py --github-branch <branch>` before
  building a distributed GitHub-source release. For an intentionally local,
  private build, `--local-candidate` checks the clean checkout without saying
  it is on GitHub. After building, pass `--build-config <generated BuildConfig.java>`
  and repeat `--test-results <Gradle XML directory>` for the test runs. The tool
  checks the compiled source revision and required regression suites. It does
  not publish or sign anything.
- Checklist before replacing the working install: compare the old and new daily
  sleep detail screen on the same record, including sleep efficiency and HRV
  summary; verify one newly synced night across band, app and CSV; verify
  treadmill summary/detail and saved raw bytes; verify complete backup and
  restore; verify a compatible Xiaomi watch face. Call out any real-device
  checks not yet done instead of marking them passed. Use synthetic test data
  and never place a user's backups, health data or signing keys in the repository.
