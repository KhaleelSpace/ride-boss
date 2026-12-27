#!/usr/bin/env python3
"""Record an owner-confirmed Telegram customer release and reserve the next India-date candidate.

The candidate is recorded as distributed only after the signed APK is uploaded to
the official public Telegram channel and the owner supplies that exact post link.
This script does not upload files or allocate a version during a build.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
from datetime import date, datetime, timezone
from pathlib import Path
from urllib.parse import urlsplit
from zoneinfo import ZoneInfo


REQUIRED_RELEASE_KEYS = (
    "VERSION_CODE",
    "VERSION_NAME",
    "RELEASE_DATE",
    "LAST_DISTRIBUTED_VERSION_CODE",
    "LAST_DISTRIBUTED_RELEASE_DATE",
    "LAST_RESERVED_VERSION_CODE",
    "LAST_RESERVED_RELEASE_DATE",
)


def parse_properties(path: Path) -> dict[str, str]:
    if not path.is_file():
        raise ValueError(f"Required properties file is missing: {path}")
    values: dict[str, str] = {}
    for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        if "=" not in stripped:
            raise ValueError(f"Malformed properties line {line_number} in {path}")
        key, value = stripped.split("=", 1)
        key = key.strip()
        if not key or key in values:
            raise ValueError(f"Empty or duplicate property '{key}' in {path}")
        values[key] = value.strip()
    return values


def write_properties(path: Path, values: dict[str, str], preferred_order: tuple[str, ...]) -> None:
    keys = [key for key in preferred_order if key in values]
    keys.extend(sorted(key for key in values if key not in keys))
    payload = "".join(f"{key}={values[key]}\n" for key in keys)
    temp_path = path.with_name(path.name + ".tmp")
    temp_path.write_text(payload, encoding="utf-8", newline="\n")
    temp_path.replace(path)


def valid_iso_date(value: str, label: str) -> date:
    try:
        parsed = date.fromisoformat(value)
    except ValueError as exc:
        raise ValueError(f"{label} must be a real YYYY-MM-DD date, got {value!r}") from exc
    if parsed.isoformat() != value:
        raise ValueError(f"{label} must use YYYY-MM-DD format, got {value!r}")
    if parsed.year >= 2100:
        raise ValueError("The YYMMDD version-code scheme is not supported from 2100 onward.")
    return parsed


def validate_candidate(values: dict[str, str]) -> tuple[int, str, date]:
    missing = [key for key in REQUIRED_RELEASE_KEYS if not values.get(key)]
    if missing:
        raise ValueError(f"Missing required release properties: {', '.join(missing)}")

    code_text = values["VERSION_CODE"]
    if not re.fullmatch(r"\d{9}", code_text):
        raise ValueError("Candidate VERSION_CODE must contain exactly nine digits.")
    code = int(code_text)
    release_date = valid_iso_date(values["RELEASE_DATE"], "RELEASE_DATE")
    if code_text[:6] != release_date.strftime("%y%m%d"):
        raise ValueError("Candidate VERSION_CODE date prefix does not match RELEASE_DATE.")

    expected_name = f"{release_date:%Y.%m.%d}.{code_text[-3:]}"
    if values["VERSION_NAME"] != expected_name:
        raise ValueError("Candidate VERSION_NAME does not match VERSION_CODE and RELEASE_DATE.")

    if code <= int(values["LAST_DISTRIBUTED_VERSION_CODE"]):
        raise ValueError("Candidate VERSION_CODE is not greater than the distributed high-water mark.")
    if code <= int(values["LAST_RESERVED_VERSION_CODE"]):
        raise ValueError("Candidate VERSION_CODE is not greater than the reserved high-water mark.")
    if code > 2_100_000_000:
        raise ValueError("Candidate VERSION_CODE exceeds the Android maximum.")
    return code, values["VERSION_NAME"], release_date


def validate_telegram_post_url(value: str) -> str:
    parsed = urlsplit(value.strip())
    if (
        parsed.scheme != "https"
        or parsed.netloc.lower() != "t.me"
        or not re.fullmatch(r"/RideBossOfficial/[1-9][0-9]*", parsed.path)
        or parsed.query
        or parsed.fragment
    ):
        raise ValueError(
            "--distribution-url must be the exact public Telegram post link "
            "https://t.me/RideBossOfficial/<message_id>."
        )
    return value.strip()


def build_updates(
    release_values: dict[str, str],
    published_values: dict[str, str],
    *,
    sha256: str,
    source_sha: str,
    source_run_id: str,
    source_run_number: str,
    apk_size_bytes: str,
    today: date,
    published_at_utc: str,
    distribution_channel: str,
    distribution_url: str,
    backup_file_id: str | None = None,
    apk_file_name: str | None = None,
) -> tuple[dict[str, str], dict[str, str], dict[str, str]]:
    if not re.fullmatch(r"[a-fA-F0-9]{64}", sha256):
        raise ValueError("--sha256 must be a 64-character hexadecimal SHA-256.")
    if not re.fullmatch(r"[a-fA-F0-9]{40}", source_sha):
        raise ValueError("--source-sha must be a 40-character Git commit SHA.")
    if not source_run_id.isdigit():
        raise ValueError("--source-run-id must be a numeric GitHub Actions run ID.")
    if not source_run_number.isdigit() or int(source_run_number) < 1:
        raise ValueError("--source-run-number must be a positive GitHub Actions run number.")
    if not apk_size_bytes.isdigit() or int(apk_size_bytes) <= 0:
        raise ValueError("--apk-size-bytes must be a positive integer.")
    if backup_file_id is not None and not backup_file_id.strip():
        raise ValueError("--drive-backup-file-id, when supplied, must not be blank.")
    if distribution_channel != "telegram":
        raise ValueError("--distribution-channel must be 'telegram'.")
    distribution_url = validate_telegram_post_url(distribution_url)

    version_code, version_name, release_date = validate_candidate(release_values)
    if published_values.get("VERSION_CODE"):
        last_published_code = int(published_values["VERSION_CODE"])
        if version_code <= last_published_code:
            raise ValueError(
                f"Candidate {version_code} is not newer than already published version {last_published_code}."
            )

    if today < release_date:
        raise ValueError("India local date is earlier than the candidate RELEASE_DATE.")

    # SmartDrivo-style post-publication metadata: record the published build,
    # then prepare the next unique candidate without reusing installed codes.
    if today == release_date:
        next_sequence = int(str(version_code)[-3:]) + 1
    else:
        next_sequence = 1
    if next_sequence > 999:
        raise ValueError("The daily release sequence is exhausted; allocate the next candidate on a later date.")

    next_code_text = today.strftime("%y%m%d") + f"{next_sequence:03d}"
    next_code = int(next_code_text)
    if next_code <= version_code or next_code <= int(release_values["LAST_RESERVED_VERSION_CODE"]):
        raise ValueError("Calculated next candidate would not be strictly increasing.")
    if next_code > 2_100_000_000:
        raise ValueError("Calculated next VERSION_CODE exceeds the Android maximum.")

    next_name = f"{today:%Y.%m.%d}.{next_sequence:03d}"

    new_release = dict(release_values)
    new_release["LAST_DISTRIBUTED_VERSION_CODE"] = str(version_code)
    new_release["LAST_DISTRIBUTED_RELEASE_DATE"] = release_date.isoformat()
    # The just-published candidate becomes the new consumed/reserved high-water mark.
    # The next candidate must be the following sequence on the same India date,
    # or sequence 001 on a later India date.
    new_release["LAST_RESERVED_VERSION_CODE"] = str(version_code)
    new_release["LAST_RESERVED_RELEASE_DATE"] = release_date.isoformat()
    new_release["VERSION_CODE"] = str(next_code)
    new_release["VERSION_NAME"] = next_name
    new_release["RELEASE_DATE"] = today.isoformat()

    new_published = dict(published_values)
    # Backup identifiers are operationally private and must not be written to
    # this public repository's published-release metadata.
    new_published.pop("DRIVE_BACKUP_FILE_ID", None)
    new_published.pop("PUBLIC_DOWNLOAD_STATUS", None)
    new_published.update({
        "VERSION_CODE": str(version_code),
        "VERSION_NAME": version_name,
        "RELEASE_DATE": release_date.isoformat(),
        "APK_SHA256": sha256.lower(),
        "SOURCE_SHA": source_sha.lower(),
        "SOURCE_RUN_ID": source_run_id,
        "SOURCE_RUN_NUMBER": source_run_number,
        "APK_SIZE_BYTES": apk_size_bytes,
        "BUILD_STATUS": "success",
        "SIGNING_STATUS": "verified",
        "DISTRIBUTION_CHANNEL": distribution_channel,
        "DISTRIBUTION_URL": distribution_url,
        "DISTRIBUTION_STATUS": "verified",
        "PUBLISHED_AT_UTC": published_at_utc,
        "FILE_NAME": apk_file_name or f"RideBoss-{version_name}-release.apk",
    })

    summary = {
        "published_version_code": str(version_code),
        "published_version_name": version_name,
        "published_release_date": release_date.isoformat(),
        "published_sha256": sha256.lower(),
        "distribution_channel": distribution_channel,
        "distribution_url": distribution_url,
        "next_candidate_version_code": str(next_code),
        "next_candidate_version_name": next_name,
        "next_candidate_release_date": today.isoformat(),
    }
    return new_release, new_published, summary


def self_test() -> None:
    sample_release = {
        "VERSION_CODE": "261226004",
        "VERSION_NAME": "2026.12.26.004",
        "RELEASE_DATE": "2026-12-26",
        "LAST_DISTRIBUTED_VERSION_CODE": "261204001",
        "LAST_DISTRIBUTED_RELEASE_DATE": "2026-12-04",
        "LAST_RESERVED_VERSION_CODE": "261226003",
        "LAST_RESERVED_RELEASE_DATE": "2026-12-26",
    }
    sample_published = {
        "VERSION_CODE": "261204001",
        "VERSION_NAME": "2026.12.04.001",
        "RELEASE_DATE": "2026-12-04",
        "FILE_NAME": "RideBoss.apk",
    }
    common = {
        "sha256": "a" * 64,
        "source_sha": "b" * 40,
        "source_run_id": "51986218036",
        "source_run_number": "1022",
        "apk_size_bytes": "22937600",
        "published_at_utc": "2026-12-26T15:00:00Z",
        "distribution_channel": "telegram",
        "distribution_url": "https://t.me/RideBossOfficial/123",
    }

    same_day_release, same_day_published, same_day_summary = build_updates(
        sample_release, sample_published, today=date(2026, 12, 26), **common
    )
    assert same_day_release["LAST_DISTRIBUTED_VERSION_CODE"] == "261226004"
    assert same_day_release["VERSION_CODE"] == "261226005"
    assert same_day_release["VERSION_NAME"] == "2026.12.26.005"
    assert same_day_release["LAST_RESERVED_VERSION_CODE"] == "261226004"
    assert same_day_release["LAST_RESERVED_RELEASE_DATE"] == "2026-12-26"
    assert same_day_published["APK_SHA256"] == "a" * 64
    assert same_day_published["DISTRIBUTION_CHANNEL"] == "telegram"
    assert same_day_published["DISTRIBUTION_URL"] == "https://t.me/RideBossOfficial/123"
    assert "PUBLIC_DOWNLOAD_STATUS" not in same_day_published
    assert same_day_published["FILE_NAME"] == "RideBoss-2026.12.26.004-release.apk"
    assert same_day_summary["published_version_code"] == "261226004"

    next_day_release, _, next_day_summary = build_updates(
        sample_release, sample_published, today=date(2026, 12, 27), **common
    )
    assert next_day_release["VERSION_CODE"] == "261227001"
    assert next_day_summary["next_candidate_version_name"] == "2026.12.27.001"

    try:
        build_updates(
            sample_release,
            {**sample_published, "VERSION_CODE": "261226004"},
            today=date(2026, 12, 27),
            **common,
        )
    except ValueError:
        pass
    else:
        raise AssertionError("A duplicate/already-published candidate must be rejected.")

    for invalid_url in (
        "https://t.me/OtherChannel/123",
        "https://t.me/RideBossOfficial",
        "http://t.me/RideBossOfficial/123",
        "https://t.me/RideBossOfficial/0",
    ):
        try:
            validate_telegram_post_url(invalid_url)
        except ValueError:
            pass
        else:
            raise AssertionError(f"Invalid Telegram post URL should be rejected: {invalid_url}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--release-version", type=Path)
    parser.add_argument("--published-release", type=Path)
    parser.add_argument("--sha256")
    parser.add_argument("--source-sha")
    parser.add_argument("--source-run-id")
    parser.add_argument("--source-run-number")
    parser.add_argument("--apk-size-bytes")
    parser.add_argument("--drive-backup-file-id", help="Optional legacy Drive backup identifier; retained only for historical compatibility.")
    parser.add_argument("--apk-file-name", help="Published APK filename.")
    parser.add_argument("--distribution-channel", default="telegram", help="Customer distribution channel; currently only telegram is supported.")
    parser.add_argument("--distribution-url", help="Exact Telegram post URL containing the customer APK.")
    parser.add_argument("--today", help="Test override in YYYY-MM-DD format; normally India local date is used.")
    parser.add_argument("--dry-run", action="store_true", help="Validate and print the transition without changing either properties file.")
    args = parser.parse_args()

    if args.self_test:
        self_test()
        print("PASS: publication metadata and monotonic next-candidate self-tests")
        return 0

    required = (
        args.release_version,
        args.published_release,
        args.sha256,
        args.source_sha,
        args.source_run_id,
        args.source_run_number,
        args.apk_size_bytes,
        args.distribution_url,
    )
    if any(value is None for value in required):
        parser.error("All release metadata arguments are required unless --self-test is used.")

    release_path: Path = args.release_version
    published_path: Path = args.published_release
    release_values = parse_properties(release_path)
    published_values = parse_properties(published_path) if published_path.exists() else {}

    if args.today:
        today = valid_iso_date(args.today, "--today")
    else:
        today = datetime.now(ZoneInfo("Asia/Kolkata")).date()

    published_at = datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")
    new_release, new_published, summary = build_updates(
        release_values,
        published_values,
        sha256=args.sha256,
        source_sha=args.source_sha,
        source_run_id=args.source_run_id,
        source_run_number=args.source_run_number,
        apk_size_bytes=args.apk_size_bytes,
        distribution_channel=args.distribution_channel,
        distribution_url=args.distribution_url,
        backup_file_id=args.drive_backup_file_id,
        apk_file_name=args.apk_file_name,
        today=today,
        published_at_utc=published_at,
    )

    release_order = (
        "VERSION_CODE", "VERSION_NAME", "RELEASE_DATE",
        "LAST_DISTRIBUTED_VERSION_CODE", "LAST_DISTRIBUTED_RELEASE_DATE",
        "LAST_RESERVED_VERSION_CODE", "LAST_RESERVED_RELEASE_DATE",
    )
    published_order = (
        "VERSION_CODE", "VERSION_NAME", "RELEASE_DATE", "APK_SHA256",
        "SOURCE_SHA", "SOURCE_RUN_ID", "SOURCE_RUN_NUMBER", "PUBLISHED_AT_UTC",
        "APK_SIZE_BYTES", "BUILD_STATUS", "SIGNING_STATUS",
        "DISTRIBUTION_CHANNEL", "DISTRIBUTION_URL", "DISTRIBUTION_STATUS", "FILE_NAME",
    )
    if args.dry_run:
        print("PASS: publication metadata transition validated; no files were changed.")
    else:
        write_properties(release_path, new_release, release_order)
        write_properties(published_path, new_published, published_order)
    print(json.dumps(summary, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, ValueError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
