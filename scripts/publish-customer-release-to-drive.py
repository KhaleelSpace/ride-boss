#!/usr/bin/env python3
"""Safely replace the existing Ride Boss Google Drive APK and verify /download.

The script updates the existing Drive file ID in place (preserving its URL and
sharing settings). It first creates and verifies a copy in a private backup
folder. If the actual customer download route does not serve the candidate
bytes, the old bytes are restored to the original Drive file ID.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import time
import uuid
from datetime import datetime, timezone
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlencode, urlsplit, urlunsplit, parse_qsl, parse_qs
from urllib.request import HTTPRedirectHandler, Request, build_opener, urlopen


DRIVE_API = "https://www.googleapis.com/drive/v3"
DRIVE_UPLOAD = "https://www.googleapis.com/upload/drive/v3"
APK_MIME = "application/vnd.android.package-archive"
MAX_FILE_BYTES = 128 * 1024 * 1024


class PublishError(RuntimeError):
    pass


def sha256_bytes(value: bytes) -> str:
    return hashlib.sha256(value).hexdigest()


def checked_read(response, limit: int = MAX_FILE_BYTES) -> bytes:
    value = response.read(limit + 1)
    if len(value) > limit:
        raise PublishError(f"Downloaded file exceeds the {limit // (1024 * 1024)} MiB safety limit.")
    if not value:
        raise PublishError("The download returned an empty file.")
    return value


class DriveClient:
    def __init__(self, access_token: str):
        if not access_token:
            raise PublishError("Google Drive access token is missing.")
        self.access_token = access_token

    def request(self, method: str, url: str, data: bytes | None = None, content_type: str | None = None) -> bytes:
        headers = {
            "Authorization": f"Bearer {self.access_token}",
            "Accept": "application/json, application/octet-stream",
            "User-Agent": "RideBossCustomerReleasePublisher/1.0",
        }
        if content_type:
            headers["Content-Type"] = content_type
        request = Request(url, data=data, headers=headers, method=method)
        try:
            with urlopen(request, timeout=180) as response:
                result = response.read(MAX_FILE_BYTES + 1)
                if len(result) > MAX_FILE_BYTES:
                    raise PublishError("Google Drive response exceeds the configured file-size safety limit.")
                return result
        except HTTPError as exc:
            body = exc.read(4096).decode("utf-8", "replace")
            raise PublishError(f"Google Drive API returned HTTP {exc.code}: {body[:1200]}") from exc
        except URLError as exc:
            raise PublishError(f"Google Drive request failed: {exc.reason}") from exc

    def get_json(self, url: str) -> dict:
        raw = self.request("GET", url)
        if len(raw) > MAX_FILE_BYTES:
            raise PublishError("Google Drive metadata response unexpectedly exceeded the safety limit.")
        try:
            value = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise PublishError("Google Drive returned invalid JSON metadata.") from exc
        if not isinstance(value, dict):
            raise PublishError("Google Drive metadata response has an unexpected shape.")
        return value

    def get_file(self, file_id: str) -> dict:
        query = urlencode({"fields": "id,name,mimeType,size,parents,modifiedTime", "supportsAllDrives": "true"})
        return self.get_json(f"{DRIVE_API}/files/{quote(file_id, safe='')}?{query}")

    def download_file(self, file_id: str) -> bytes:
        query = urlencode({"alt": "media", "supportsAllDrives": "true"})
        return self.request("GET", f"{DRIVE_API}/files/{quote(file_id, safe='')}?{query}")

    def list_permissions(self, folder_id: str) -> list[dict]:
        permissions: list[dict] = []
        page_token = ""
        while True:
            query_values = {
                "fields": "nextPageToken,permissions(id,type,role,permissionDetails)",
                "pageSize": "100",
                "supportsAllDrives": "true",
            }
            if page_token:
                query_values["pageToken"] = page_token
            response = self.get_json(
                f"{DRIVE_API}/files/{quote(folder_id, safe='')}/permissions?{urlencode(query_values)}"
            )
            permissions.extend(response.get("permissions", []))
            page_token = response.get("nextPageToken", "")
            if not page_token:
                return permissions

    def create_backup(self, folder_id: str, backup_name: str, old_bytes: bytes, description: str) -> dict:
        boundary = f"rideboss_{uuid.uuid4().hex}"
        metadata = {
            "name": backup_name,
            "mimeType": APK_MIME,
            "parents": [folder_id],
            "description": description,
        }
        body = (
            f"--{boundary}\r\n"
            "Content-Type: application/json; charset=UTF-8\r\n\r\n"
        ).encode("utf-8")
        body += json.dumps(metadata, separators=(",", ":")).encode("utf-8")
        body += (
            f"\r\n--{boundary}\r\n"
            f"Content-Type: {APK_MIME}\r\n\r\n"
        ).encode("utf-8")
        body += old_bytes
        body += f"\r\n--{boundary}--".encode("utf-8")

        query = urlencode({"uploadType": "multipart", "supportsAllDrives": "true", "fields": "id,name,mimeType,size,parents"})
        raw = self.request("POST", f"{DRIVE_UPLOAD}/files?{query}", body, f"multipart/related; boundary={boundary}")
        try:
            result = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise PublishError("Google Drive did not return valid backup metadata.") from exc
        if not result.get("id"):
            raise PublishError("Google Drive backup response did not include a file ID.")
        return result

    def replace_file_bytes(self, file_id: str, value: bytes) -> None:
        query = urlencode({"uploadType": "media", "supportsAllDrives": "true"})
        self.request(
            "PATCH",
            f"{DRIVE_UPLOAD}/files/{quote(file_id, safe='')}?{query}",
            value,
            APK_MIME,
        )


def drive_file_id_from_redirect(url: str) -> str:
    parts = urlsplit(url)
    host = (parts.hostname or "").lower()
    if host not in {"drive.google.com", "drive.usercontent.google.com"} and not host.endswith(".googleusercontent.com"):
        raise PublishError(
            "The configured customer /download URL did not redirect to Google Drive. "
            "Refusing to update a Drive file when the live route points elsewhere."
        )
    query_id = parse_qs(parts.query).get("id", [""])[0]
    if query_id:
        return query_id
    match = re.search(r"/file/d/([^/]+)", parts.path)
    return match.group(1) if match else ""


def download_customer_route(url: str) -> tuple[bytes, str]:
    parts = urlsplit(url)
    query = list(parse_qsl(parts.query, keep_blank_values=True))
    # Avoid validating a cached 302/response while keeping the customer's stable path.
    query.append(("rideboss_release_verify", str(int(time.time() * 1000))))
    cache_busted_url = urlunsplit((parts.scheme, parts.netloc, parts.path, urlencode(query), parts.fragment))
    request = Request(
        cache_busted_url,
        headers={
            "Accept": APK_MIME,
            "Cache-Control": "no-cache, no-store",
            "Pragma": "no-cache",
            "User-Agent": "RideBossCustomerReleaseVerifier/1.0",
        },
    )
    opener = build_opener(HTTPRedirectHandler)
    try:
        with opener.open(request, timeout=180) as response:
            status = getattr(response, "status", 200)
            if status < 200 or status >= 300:
                raise PublishError(f"Customer /download returned HTTP {status}.")
            return checked_read(response), response.geturl()
    except HTTPError as exc:
        body = exc.read(4096).decode("utf-8", "replace")
        raise PublishError(f"Customer /download returned HTTP {exc.code}: {body[:500]}") from exc
    except URLError as exc:
        raise PublishError(f"Customer /download request failed: {exc.reason}") from exc


def verify_customer_route(url: str, expected_sha: str, attempts: int, interval: int) -> str:
    last_error = "No customer download attempt was made."
    for attempt in range(1, attempts + 1):
        try:
            payload, final_url = download_customer_route(url)
            actual_sha = sha256_bytes(payload)
            if actual_sha == expected_sha:
                print(f"PASS: customer /download served SHA-256 {actual_sha} (attempt {attempt}/{attempts}).")
                print(f"Final download host: {urlsplit(final_url).hostname or '(unknown)'}")
                return actual_sha
            last_error = (
                f"Attempt {attempt}/{attempts}: public download SHA-256 was {actual_sha}; "
                f"expected {expected_sha}."
            )
        except PublishError as exc:
            last_error = f"Attempt {attempt}/{attempts}: {exc}"
        print(last_error, file=sys.stderr)
        if attempt < attempts:
            time.sleep(interval)
    raise PublishError(last_error)


def write_github_outputs(values: dict[str, str]) -> None:
    output_path = os.environ.get("GITHUB_OUTPUT")
    if not output_path:
        return
    with open(output_path, "a", encoding="utf-8") as output:
        for key, value in values.items():
            output.write(f"{key}={value}\n")


def publish(args: argparse.Namespace) -> dict[str, str]:
    access_token = os.environ.get("GOOGLE_ACCESS_TOKEN", "")
    drive = DriveClient(access_token)

    expected_sha = args.expected_sha256.lower()
    if len(expected_sha) != 64 or any(char not in "0123456789abcdef" for char in expected_sha):
        raise PublishError("--expected-sha256 must be a 64-character hexadecimal SHA-256.")

    if not args.download_url.startswith("https://"):
        raise PublishError("The customer download URL must use HTTPS.")
    if urlsplit(args.download_url).path.rstrip("/") != "/download":
        raise PublishError("RIDE_BOSS_CUSTOMER_DOWNLOAD_URL must point to the existing stable /download endpoint.")
    if not args.drive_file_id or not args.backup_folder_id:
        raise PublishError("The existing Drive file ID and private backup folder ID are both required.")
    if args.drive_file_id == args.backup_folder_id:
        raise PublishError("The customer APK file ID cannot also be the backup folder ID.")

    apk_path = args.apk.expanduser().resolve()
    if not apk_path.is_file() or apk_path.stat().st_size <= 0:
        raise PublishError(f"Candidate APK does not exist or is empty: {apk_path}")
    new_bytes = apk_path.read_bytes()
    if len(new_bytes) > MAX_FILE_BYTES:
        raise PublishError("Candidate APK exceeds the publication safety size limit.")
    new_sha = sha256_bytes(new_bytes)
    if new_sha != expected_sha:
        raise PublishError(f"Candidate APK hash {new_sha} does not match the approved hash {expected_sha}.")

    original_metadata = drive.get_file(args.drive_file_id)
    if original_metadata.get("id") != args.drive_file_id:
        raise PublishError("Google Drive returned a different customer file ID.")
    if original_metadata.get("mimeType") == "application/vnd.google-apps.folder":
        raise PublishError("Configured customer Drive ID points to a folder, not an APK file.")
    original_name = original_metadata.get("name") or "RideBoss.apk"

    backup_folder = drive.get_file(args.backup_folder_id)
    if backup_folder.get("mimeType") != "application/vnd.google-apps.folder":
        raise PublishError("Configured backup ID is not a Google Drive folder.")

    for permission in drive.list_permissions(args.backup_folder_id):
        if permission.get("type") in {"anyone", "domain"}:
            raise PublishError(
                "The backup folder has an anyone/domain permission. Use a restricted private backup folder."
            )

    old_bytes = drive.download_file(args.drive_file_id)
    old_sha = sha256_bytes(old_bytes)
    if not old_bytes.startswith(b"PK"):
        raise PublishError("The current customer Drive file is not recognizable as an APK/ZIP file.")

    # Prove that the currently live /download redirect points to the same Drive
    # object supplied to the publisher before making any change to Drive.
    old_route_bytes, old_route_final_url = download_customer_route(args.download_url)
    redirected_file_id = drive_file_id_from_redirect(old_route_final_url)
    if redirected_file_id != args.drive_file_id:
        raise PublishError(
            "The existing customer /download route redirects to a different or unidentifiable "
            "Google Drive file. The configured file ID was not modified."
        )
    old_route_sha = sha256_bytes(old_route_bytes)
    if old_route_sha != old_sha:
        raise PublishError(
            f"The live /download route currently serves SHA-256 {old_route_sha}, but the configured "
            f"Drive file contains {old_sha}. The configured Drive file was not modified."
        )

    timestamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    backup_name = f"RideBoss-backup-{args.version_code}-{timestamp}.apk"
    backup = drive.create_backup(
        args.backup_folder_id,
        backup_name,
        old_bytes,
        f"Private pre-publication backup. Previous SHA-256={old_sha}; candidate={args.version_code}.",
    )
    backup_id = str(backup["id"])
    backup_bytes = drive.download_file(backup_id)
    backup_sha = sha256_bytes(backup_bytes)
    if backup_sha != old_sha:
        raise PublishError("Private Drive backup failed SHA-256 verification; original customer file was not changed.")

    print("Private backup created and independently verified.")
    print(f"Previous customer APK SHA-256: {old_sha}")

    changed = False
    try:
        # Set before the request: a network timeout can happen after Drive has
        # accepted the upload, so every uncertain update is treated as changed.
        changed = True
        drive.replace_file_bytes(args.drive_file_id, new_bytes)

        after_metadata = drive.get_file(args.drive_file_id)
        if after_metadata.get("id") != args.drive_file_id or after_metadata.get("name") != original_name:
            raise PublishError("Customer Drive file identity or name changed unexpectedly.")
        after_bytes = drive.download_file(args.drive_file_id)
        after_sha = sha256_bytes(after_bytes)
        if after_sha != expected_sha:
            raise PublishError(
                f"Google Drive file content hash after replacement is {after_sha}; expected {expected_sha}."
            )

        route_sha = verify_customer_route(args.download_url, expected_sha, args.route_attempts, args.retry_interval)
    except Exception as publish_error:
        if changed:
            print("Publication verification failed. Restoring the previous APK from the private backup...", file=sys.stderr)
            try:
                drive.replace_file_bytes(args.drive_file_id, old_bytes)
                restored_bytes = drive.download_file(args.drive_file_id)
                restored_sha = sha256_bytes(restored_bytes)
                if restored_sha != old_sha:
                    raise PublishError(
                        f"Drive rollback hash is {restored_sha}; expected original hash {old_sha}."
                    )
                try:
                    verify_customer_route(args.download_url, old_sha, 3, args.retry_interval)
                except PublishError as route_restore_error:
                    raise PublishError(
                        f"Drive rollback succeeded and verified (SHA-256 {old_sha}), but the public route "
                        f"has not yet returned the restored bytes: {route_restore_error}"
                    ) from route_restore_error
                print("PASS: previous customer APK restored and verified through /download.", file=sys.stderr)
            except Exception as rollback_error:
                raise PublishError(
                    f"CRITICAL: publication failed ({publish_error}); automatic rollback also failed "
                    f"({rollback_error}). The versioned private backup remains in the configured backup folder."
                ) from rollback_error
        raise PublishError(
            f"Publication did not complete; original customer file was preserved/restored. "
            f"The versioned private backup remains in the configured backup folder. Cause: {publish_error}"
        ) from publish_error

    result = {
        "backup_file_id": backup_id,
        "previous_sha256": old_sha,
        "published_sha256": expected_sha,
        "published_apk_size_bytes": str(len(new_bytes)),
        "customer_route_sha256": route_sha,
        "customer_drive_file_id": args.drive_file_id,
        "customer_drive_file_name": original_name,
    }
    write_github_outputs(result)
    # Keep the private backup file ID in the step output only. The repository
    # is public, so do not print that identifier into public Actions logs.
    public_result = {key: value for key, value in result.items() if key != "backup_file_id"}
    print(json.dumps(public_result, indent=2, sort_keys=True))
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=lambda value: __import__("pathlib").Path(value), required=True)
    parser.add_argument("--drive-file-id", required=True)
    parser.add_argument("--backup-folder-id", required=True)
    parser.add_argument("--download-url", required=True)
    parser.add_argument("--expected-sha256", required=True)
    parser.add_argument("--version-code", required=True)
    parser.add_argument("--route-attempts", type=int, default=12)
    parser.add_argument("--retry-interval", type=int, default=5)
    args = parser.parse_args()
    if args.route_attempts < 1 or args.retry_interval < 1:
        parser.error("--route-attempts and --retry-interval must be positive integers.")
    publish(args)
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, PublishError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
