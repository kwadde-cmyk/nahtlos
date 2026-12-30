#!/usr/bin/env python3
"""Release-AABs in den internen Google-Play-Test-Track laden.

Ohne PLAY_SERVICE_ACCOUNT_JSON oder ohne gebaute AABs endet der Lauf mit 0.
Ein schon vorhandener versionCode wird je Paket übersprungen.
Andere Fehler beenden den Prozess mit 1. Das Dienstkonto-JSON wird nie ausgegeben.
"""

from __future__ import annotations

import json
import os
import sys
from pathlib import Path

SCOPE = "https://www.googleapis.com/auth/androidpublisher"
REPO_ROOT = Path(__file__).resolve().parents[2]
VERSION_FILE = REPO_ROOT / "gradle" / "play-version.properties"
CREDENTIALS_NAME = "play-service-account.json"

PACKAGES = (
    {
        "label": "Telefon",
        "package": "de.jenz.nahtlos",
        "aab": REPO_ROOT / "out" / "nahtlos-mobile-release.aab",
        "automotive": False,
    },
    {
        "label": "Auto",
        "package": "de.jenz.nahtlos.automotive",
        "aab": REPO_ROOT / "out" / "nahtlos-automotive-release.aab",
        "automotive": True,
    },
)


def log(message: str) -> None:
    print(message, flush=True)


def read_play_version() -> tuple[int, str]:
    values: dict[str, str] = {}
    for raw in VERSION_FILE.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    return int(values["versionCode"]), values["versionName"]


def credentials_path() -> Path:
    runner_temp = os.environ.get("RUNNER_TEMP", "").strip()
    if not runner_temp:
        raise RuntimeError("RUNNER_TEMP fehlt. Dienstkonto-JSON wird nicht geschrieben.")
    return Path(runner_temp) / CREDENTIALS_NAME


def write_credentials(secret: str, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as handle:
        handle.write(secret)


def delete_credentials(path: Path | None) -> None:
    if path is None:
        return
    try:
        path.unlink(missing_ok=True)
    except OSError:
        log("Dienstkonto-Datei in RUNNER_TEMP konnte nicht gelöscht werden.")


def error_text(exc: BaseException) -> str:
    content = getattr(exc, "content", None)
    if isinstance(content, bytes):
        try:
            payload = json.loads(content.decode("utf-8"))
            message = payload.get("error", {}).get("message")
            if message:
                return str(message)
        except (UnicodeDecodeError, json.JSONDecodeError, AttributeError):
            pass
    text = str(exc).strip()
    return text or exc.__class__.__name__


def is_duplicate_version(exc: BaseException) -> bool:
    text = error_text(exc).lower()
    return "version code" in text and (
        "already been used" in text
        or "already used" in text
        or "already exists" in text
    )


def version_codes_on_tracks(tracks: list[dict]) -> set[int]:
    found: set[int] = set()
    for track in tracks:
        for release in track.get("releases") or []:
            for code in release.get("versionCodes") or []:
                try:
                    found.add(int(code))
                except (TypeError, ValueError):
                    continue
    return found


def choose_track(track_names: list[str], automotive: bool) -> str | None:
    names = set(track_names)
    if automotive:
        # Dedizierter AAOS-Track zuerst. Live-API oft automotive:internal,
        # die Tracks-Doku nennt den internen Default qa bzw. automotive:qa.
        candidates = (
            "automotive:internal",
            "automotive:qa",
            "internal",
            "qa",
        )
    else:
        candidates = ("internal", "qa")
    for candidate in candidates:
        if candidate in names:
            return candidate
    return None


def list_tracks(service, package: str, edit_id: str) -> list[dict]:
    response = (
        service.edits()
        .tracks()
        .list(packageName=package, editId=edit_id)
        .execute()
    )
    return list(response.get("tracks") or [])


def delete_edit(service, package: str, edit_id: str) -> None:
    try:
        service.edits().delete(packageName=package, editId=edit_id).execute()
    except Exception:
        pass


def upload_package(service, spec: dict, version_code: int, version_name: str) -> str:
    package = spec["package"]
    aab = spec["aab"]
    edit = service.edits().insert(packageName=package, body={}).execute()
    edit_id = edit["id"]
    try:
        tracks = list_tracks(service, package, edit_id)
        track_names = [str(track.get("track") or "") for track in tracks if track.get("track")]
        log(f"{package}: Tracks: {', '.join(track_names) if track_names else '(keine)'}")
        chosen = choose_track(track_names, spec["automotive"])
        if chosen is None:
            raise RuntimeError(f"{package}: kein interner Test-Track gefunden.")
        log(f"{package}: gewählter Track: {chosen}")

        if version_code in version_codes_on_tracks(tracks):
            delete_edit(service, package, edit_id)
            log(
                f"{package}: versionCode {version_code} ist in Play schon vorhanden. "
                "Upload übersprungen."
            )
            return "skipped"

        from googleapiclient.http import MediaFileUpload

        media = MediaFileUpload(str(aab), mimetype="application/octet-stream", resumable=True)
        bundle = (
            service.edits()
            .bundles()
            .upload(packageName=package, editId=edit_id, media_body=media)
            .execute()
        )
        uploaded_code = int(bundle.get("versionCode") or version_code)
        if uploaded_code != version_code:
            raise RuntimeError(
                f"{package}: AAB hat versionCode {uploaded_code}, erwartet {version_code}."
            )

        service.edits().tracks().update(
            packageName=package,
            editId=edit_id,
            track=chosen,
            body={
                "track": chosen,
                "releases": [
                    {
                        "name": f"{version_name} ({version_code})",
                        "versionCodes": [str(version_code)],
                        "status": "completed",
                    }
                ],
            },
        ).execute()
        service.edits().commit(packageName=package, editId=edit_id).execute()
        log(f"{package}: versionCode {version_code} auf {chosen} mit Status completed.")
        return "uploaded"
    except Exception as exc:
        delete_edit(service, package, edit_id)
        if is_duplicate_version(exc):
            log(
                f"{package}: versionCode {version_code} ist in Play schon vorhanden. "
                "Upload übersprungen."
            )
            return "skipped"
        raise


def build_service(credentials_file: Path):
    import httplib2
    from google.oauth2 import service_account
    from google_auth_httplib2 import AuthorizedHttp
    from googleapiclient.discovery import build

    credentials = service_account.Credentials.from_service_account_file(
        str(credentials_file),
        scopes=[SCOPE],
    )
    http = AuthorizedHttp(credentials, http=httplib2.Http(timeout=120))
    return build("androidpublisher", "v3", http=http, cache_discovery=False)


def main() -> int:
    secret = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON", "")
    if not secret.strip():
        log("Kein PLAY_SERVICE_ACCOUNT_JSON. Play-Upload übersprungen.")
        return 0

    present = [spec for spec in PACKAGES if spec["aab"].is_file()]
    missing = [spec for spec in PACKAGES if not spec["aab"].is_file()]
    if not present:
        log("Keine Release-AABs in out/. Play-Upload übersprungen.")
        return 0
    for spec in missing:
        log(f"{spec['package']}: {spec['aab'].name} fehlt. Upload für dieses Paket übersprungen.")

    cred_path: Path | None = None
    failures = 0
    try:
        cred_path = credentials_path()
        write_credentials(secret, cred_path)
        version_code, version_name = read_play_version()
        log(f"Play-Upload für versionName {version_name}, versionCode {version_code}.")
        service = build_service(cred_path)
        for spec in present:
            try:
                upload_package(service, spec, version_code, version_name)
            except Exception as exc:
                failures += 1
                log(f"{spec['package']}: Upload fehlgeschlagen: {error_text(exc)}")
        return 1 if failures else 0
    except Exception as exc:
        log(f"Play-Upload fehlgeschlagen: {error_text(exc)}")
        return 1
    finally:
        delete_credentials(cred_path)


if __name__ == "__main__":
    sys.exit(main())
