from datetime import datetime, timezone
import os
from typing import Any

from fastapi import APIRouter, Depends, File, Form, HTTPException, Query, Response, UploadFile, status
from fastapi.responses import FileResponse

from app.auth import get_current_user
from app.config import Settings
from app.database import Database
from app.deps import get_app_settings, get_db
from app.models import MediaItemOut, MediaUpdateRequest, MediaUploadResponse
from app.routers.categories import sanitize_category_name
from app.storage import (
    parse_captured_at,
    pick_unique_destination,
    resolve_target_directory,
    safe_resolve_stored_file,
    stream_to_temp_and_hash,
    validate_sha256_hex,
)

router = APIRouter(prefix="/api/v1/media", tags=["media"])


@router.post("/upload", response_model=MediaUploadResponse, status_code=status.HTTP_201_CREATED)
async def upload_media(
    response: Response,
    file: UploadFile = File(...),
    client_sha256: str | None = Form(None),
    category: str = Form("عام"),
    captured_at: str | None = Form(None),
    media_type: str = Form("photo"),
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> MediaUploadResponse:
    if media_type not in {"photo", "video"}:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="media_type must be 'photo' or 'video'.",
        )

    expected_sha256 = validate_sha256_hex(client_sha256) if (client_sha256 and client_sha256.strip()) else None
    safe_category = sanitize_category_name(category)
    captured_dt = parse_captured_at(captured_at)
    username = str(current_user["username"])
    user_id = int(current_user["id"])

    target_dir = resolve_target_directory(settings, username, safe_category, captured_dt)
    saved_temp = await stream_to_temp_and_hash(file, target_dir, settings, media_type)

    if expected_sha256 is not None and saved_temp.sha256 != expected_sha256:
        saved_temp.temp_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="SHA-256 checksum mismatch; upload rejected to protect integrity.",
        )

    now_iso = datetime.now(timezone.utc).isoformat()
    with db.session() as conn:
        existing = conn.execute(
            """
            SELECT id, category, media_type, stored_path, sha256, file_size, captured_at
            FROM media_items
            WHERE user_id = ? AND sha256 = ?
            """,
            (user_id, saved_temp.sha256),
        ).fetchone()

        if existing is not None:
            existing_disk_path = settings.storage_dir.resolve() / existing["stored_path"]
            if existing_disk_path.is_file():
                saved_temp.temp_path.unlink(missing_ok=True)
                response.status_code = status.HTTP_200_OK
                return MediaUploadResponse(
                    deduplicated=True,
                    media_id=int(existing["id"]),
                    sha256=str(existing["sha256"]),
                    file_size=int(existing["file_size"]),
                    stored_path=str(existing["stored_path"]),
                    category=str(existing["category"]),
                    media_type=str(existing["media_type"]),
                    captured_at=str(existing["captured_at"]),
                )
            conn.execute("DELETE FROM media_items WHERE id = ?", (existing["id"],))

        destination = pick_unique_destination(
            target_dir,
            captured_dt,
            saved_temp.extension,
            media_type,
        )
        os.replace(saved_temp.temp_path, destination)
        rel_path = destination.relative_to(settings.storage_dir.resolve()).as_posix()

        # Keep category table synchronized if the client sent a new category offline.
        conn.execute(
            """
            INSERT OR IGNORE INTO categories (user_id, name, sort_order, created_at)
            VALUES (
                ?,
                ?,
                (SELECT COALESCE(MAX(sort_order), -1) + 1 FROM categories WHERE user_id = ?),
                ?
            )
            """,
            (user_id, safe_category, user_id, now_iso),
        )

        cursor = conn.execute(
            """
            INSERT INTO media_items (
                user_id, category, media_type, original_filename,
                stored_path, sha256, file_size, captured_at, uploaded_at, year
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                user_id,
                safe_category,
                media_type,
                file.filename or destination.name,
                rel_path,
                saved_temp.sha256,
                saved_temp.file_size,
                captured_dt.isoformat(),
                now_iso,
                captured_dt.year,
            ),
        )
        media_id = int(cursor.lastrowid)

    return MediaUploadResponse(
        deduplicated=False,
        media_id=media_id,
        sha256=saved_temp.sha256,
        file_size=saved_temp.file_size,
        stored_path=rel_path,
        category=safe_category,
        media_type=media_type,
        captured_at=captured_dt.isoformat(),
    )


@router.get("", response_model=list[MediaItemOut])
def list_media(
    year: int | None = Query(None, ge=1970, le=2100),
    category: str | None = Query(None),
    media_type: str | None = Query(None),
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> list[MediaItemOut]:
    clauses = ["user_id = ?"]
    params: list[Any] = [current_user["id"]]

    if year is not None:
        clauses.append("year = ?")
        params.append(year)
    if category:
        clauses.append("category = ?")
        params.append(sanitize_category_name(category))
    if media_type:
        clauses.append("media_type = ?")
        params.append(media_type)

    params.extend([limit, offset])
    query = f"""
        SELECT id, category, media_type, original_filename, stored_path,
               sha256, file_size, captured_at, uploaded_at, year
        FROM media_items
        WHERE {' AND '.join(clauses)}
        ORDER BY captured_at DESC, id DESC
        LIMIT ? OFFSET ?
    """
    with db.session() as conn:
        rows = conn.execute(query, params).fetchall()
        base = settings.storage_dir.resolve()
        valid_items: list[MediaItemOut] = []
        stale_ids: list[int] = []
        for r in rows:
            disk_path = (base / str(r["stored_path"])).resolve()
            if base in disk_path.parents and disk_path.is_file():
                valid_items.append(MediaItemOut(**dict(r)))
            else:
                stale_ids.append(int(r["id"]))
        if stale_ids:
            placeholders = ",".join("?" for _ in stale_ids)
            conn.execute(f"DELETE FROM media_items WHERE id IN ({placeholders})", stale_ids)
    return valid_items


@router.get("/years", response_model=list[int])
def list_years(
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
) -> list[int]:
    with db.session() as conn:
        rows = conn.execute(
            "SELECT DISTINCT year FROM media_items WHERE user_id = ? ORDER BY year DESC",
            (current_user["id"],),
        ).fetchall()
    return [int(r["year"]) for r in rows]


@router.get("/{media_id}/file")
def download_media_file(
    media_id: int,
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> FileResponse:
    with db.session() as conn:
        row = conn.execute(
            "SELECT stored_path, original_filename FROM media_items WHERE id = ? AND user_id = ?",
            (media_id, current_user["id"]),
        ).fetchone()
    if row is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Media item not found.")

    disk_path = safe_resolve_stored_file(settings, str(row["stored_path"]))
    mime_map = {
        ".jpg": "image/jpeg",
        ".jpeg": "image/jpeg",
        ".png": "image/png",
        ".webp": "image/webp",
        ".heic": "image/heif",
        ".heif": "image/heif",
        ".dng": "image/x-adobe-dng",
        ".mp4": "video/mp4",
        ".mov": "video/quicktime",
        ".mkv": "video/x-matroska",
        ".webm": "video/webm",
        ".3gp": "video/3gpp",
    }
    media_mime = mime_map.get(disk_path.suffix.lower())
    return FileResponse(
        path=disk_path,
        media_type=media_mime,
        filename=disk_path.name,
        content_disposition_type="inline",
    )


@router.patch("/{media_id}", response_model=MediaItemOut)
def update_media_category(
    media_id: int,
    body: MediaUpdateRequest,
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> MediaItemOut:
    safe_category = sanitize_category_name(body.category)
    user_id = int(current_user["id"])
    username = str(current_user["username"])
    now_iso = datetime.now(timezone.utc).isoformat()

    with db.session() as conn:
        row = conn.execute(
            """
            SELECT id, category, media_type, original_filename, stored_path,
                   sha256, file_size, captured_at, uploaded_at, year
            FROM media_items
            WHERE id = ? AND user_id = ?
            """,
            (media_id, user_id),
        ).fetchone()
        if row is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Media item not found.")

        old_category = str(row["category"])
        old_rel_path = str(row["stored_path"])
        new_rel_path = old_rel_path

        if safe_category != old_category:
            captured_dt = parse_captured_at(str(row["captured_at"]))
            old_disk_path = safe_resolve_stored_file(settings, old_rel_path)
            target_dir = resolve_target_directory(settings, username, safe_category, captured_dt)
            destination = target_dir / old_disk_path.name
            counter = 1
            while destination.exists():
                destination = target_dir / f"{old_disk_path.stem}_{counter}{old_disk_path.suffix}"
                counter += 1
            os.replace(old_disk_path, destination)
            new_rel_path = destination.relative_to(settings.storage_dir.resolve()).as_posix()

            # Clean up empty old directory if it has no remaining files.
            old_parent = old_disk_path.parent
            try:
                if old_parent != settings.storage_dir.resolve() and not any(old_parent.iterdir()):
                    old_parent.rmdir()
            except OSError:
                pass

            conn.execute(
                """
                INSERT OR IGNORE INTO categories (user_id, name, sort_order, created_at)
                VALUES (
                    ?,
                    ?,
                    (SELECT COALESCE(MAX(sort_order), -1) + 1 FROM categories WHERE user_id = ?),
                    ?
                )
                """,
                (user_id, safe_category, user_id, now_iso),
            )
            conn.execute(
                "UPDATE media_items SET category = ?, stored_path = ? WHERE id = ? AND user_id = ?",
                (safe_category, new_rel_path, media_id, user_id),
            )

        updated = conn.execute(
            """
            SELECT id, category, media_type, original_filename, stored_path,
                   sha256, file_size, captured_at, uploaded_at, year
            FROM media_items
            WHERE id = ? AND user_id = ?
            """,
            (media_id, user_id),
        ).fetchone()

    return MediaItemOut(**dict(updated))


@router.delete("/{media_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_media_item(
    media_id: int,
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> Response:
    user_id = int(current_user["id"])
    with db.session() as conn:
        row = conn.execute(
            "SELECT stored_path FROM media_items WHERE id = ? AND user_id = ?",
            (media_id, user_id),
        ).fetchone()
        if row is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Media item not found.")

        stored_path = str(row["stored_path"])
        conn.execute("DELETE FROM media_items WHERE id = ? AND user_id = ?", (media_id, user_id))

    base = settings.storage_dir.resolve()
    candidate = (base / stored_path).resolve()
    if base in candidate.parents and candidate.is_file():
        candidate.unlink(missing_ok=True)
        parent = candidate.parent
        try:
            if parent != base and not any(parent.iterdir()):
                parent.rmdir()
        except OSError:
            pass

    return Response(status_code=status.HTTP_204_NO_CONTENT)
