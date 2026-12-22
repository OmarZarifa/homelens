from dataclasses import dataclass
from datetime import datetime, timezone
import hashlib
import os
from pathlib import Path
import re
import secrets

from fastapi import HTTPException, UploadFile, status

from app.config import Settings
from app.routers.categories import sanitize_category_name

CHUNK_SIZE = 1024 * 1024  # 1 MiB streaming chunks
SAFE_EXT_RE = re.compile(r"^\.[a-zA-Z0-9]{1,8}$")
HEX_SHA256_RE = re.compile(r"^[a-f0-9]{64}$")


@dataclass(frozen=True)
class SavedTempUpload:
    temp_path: Path
    sha256: str
    file_size: int
    extension: str


def parse_captured_at(raw: str | None) -> datetime:
    if not raw or not raw.strip():
        return datetime.now(timezone.utc)
    cleaned = raw.strip()
    if cleaned.endswith("Z"):
        cleaned = cleaned[:-1] + "+00:00"
    try:
        dt = datetime.fromisoformat(cleaned)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="captured_at must be a valid ISO-8601 timestamp.",
        ) from exc
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt


def normalize_extension(original_filename: str | None, media_type: str) -> str:
    if original_filename:
        ext = Path(original_filename).suffix.lower()
        if SAFE_EXT_RE.match(ext):
            return ext
    return ".mp4" if media_type == "video" else ".jpg"


def validate_sha256_hex(raw: str) -> str:
    cleaned = raw.strip().lower()
    if not HEX_SHA256_RE.match(cleaned):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="client_sha256 must be a 64-character lowercase hex SHA-256 digest.",
        )
    return cleaned


def resolve_target_directory(
    settings: Settings,
    username: str,
    category: str,
    captured_at: datetime,
) -> Path:
    safe_category = sanitize_category_name(category)
    year_str = f"{captured_at.year:04d}"
    base = settings.storage_dir.resolve()
    target_dir = base / username / year_str / safe_category
    if settings.include_date_subfolder:
        target_dir = target_dir / captured_at.strftime("%Y-%m-%d")

    resolved = target_dir.resolve()
    if base not in resolved.parents and resolved != base:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid storage path.",
        )
    resolved.mkdir(parents=True, exist_ok=True)
    return resolved


def pick_unique_destination(
    target_dir: Path,
    captured_at: datetime,
    extension: str,
    media_type: str,
) -> Path:
    prefix = "VID" if media_type == "video" else "IMG"
    stamp = captured_at.strftime("%Y%m%d_%H%M%S")
    candidate = target_dir / f"{prefix}_{stamp}{extension}"
    counter = 1
    while candidate.exists():
        candidate = target_dir / f"{prefix}_{stamp}_{counter}{extension}"
        counter += 1
    return candidate


async def stream_to_temp_and_hash(
    upload: UploadFile,
    target_dir: Path,
    settings: Settings,
    media_type: str,
) -> SavedTempUpload:
    extension = normalize_extension(upload.filename, media_type)
    temp_path = target_dir / f".upload_{secrets.token_hex(8)}.tmp"
    hasher = hashlib.sha256()
    total_bytes = 0

    try:
        with temp_path.open("wb") as out_file:
            while True:
                chunk = await upload.read(CHUNK_SIZE)
                if not chunk:
                    break
                total_bytes += len(chunk)
                if total_bytes > settings.max_upload_bytes:
                    raise HTTPException(
                        status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                        detail=f"File exceeds maximum size of {settings.max_upload_mb} MB.",
                    )
                hasher.update(chunk)
                out_file.write(chunk)
            out_file.flush()
            os.fsync(out_file.fileno())
    except Exception:
        temp_path.unlink(missing_ok=True)
        raise

    if total_bytes == 0:
        temp_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Uploaded file is empty.",
        )

    return SavedTempUpload(
        temp_path=temp_path,
        sha256=hasher.hexdigest(),
        file_size=total_bytes,
        extension=extension,
    )


def safe_resolve_stored_file(settings: Settings, stored_path: str) -> Path:
    base = settings.storage_dir.resolve()
    candidate = (base / stored_path).resolve()
    if base not in candidate.parents:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid file path.")
    if not candidate.is_file():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Stored file not found.")
    return candidate
