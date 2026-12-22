from datetime import datetime, timezone
import re
import sqlite3
from typing import Any

from fastapi import APIRouter, Depends, HTTPException, Response, status

from app.auth import get_current_user
from app.database import Database
from app.deps import get_db
from app.models import CategoryCreateRequest, CategoryOut

router = APIRouter(prefix="/api/v1/categories", tags=["categories"])

UNSAFE_PATH_CHARS = re.compile(r'[<>:"/\\|?*\x00-\x1f]')


def sanitize_category_name(raw: str) -> str:
    cleaned = UNSAFE_PATH_CHARS.sub("", raw).strip().strip(".")
    cleaned = re.sub(r"\s+", " ", cleaned)
    if not cleaned or cleaned in {".", ".."}:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Category name cannot be empty or contain invalid path characters.",
        )
    return cleaned[:48]


def _row_to_category(row: dict[str, Any]) -> CategoryOut:
    return CategoryOut(
        id=int(row["id"]),
        name=str(row["name"]),
        sort_order=int(row["sort_order"]),
        created_at=str(row["created_at"]),
    )


@router.get("", response_model=list[CategoryOut])
def list_categories(
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
) -> list[CategoryOut]:
    with db.session() as conn:
        rows = conn.execute(
            """
            SELECT id, name, sort_order, created_at
            FROM categories
            WHERE user_id = ?
            ORDER BY sort_order ASC, id ASC
            """,
            (current_user["id"],),
        ).fetchall()
    return [_row_to_category(dict(r)) for r in rows]


@router.post("", response_model=CategoryOut, status_code=status.HTTP_201_CREATED)
def create_category(
    body: CategoryCreateRequest,
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
) -> CategoryOut:
    name = sanitize_category_name(body.name)
    now_iso = datetime.now(timezone.utc).isoformat()

    with db.session() as conn:
        max_order_row = conn.execute(
            "SELECT COALESCE(MAX(sort_order), -1) AS max_order FROM categories WHERE user_id = ?",
            (current_user["id"],),
        ).fetchone()
        next_order = int(max_order_row["max_order"]) + 1

        try:
            cursor = conn.execute(
                """
                INSERT INTO categories (user_id, name, sort_order, created_at)
                VALUES (?, ?, ?, ?)
                """,
                (current_user["id"], name, next_order, now_iso),
            )
        except sqlite3.IntegrityError as exc:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Category already exists.",
            ) from exc

        row = dict(
            conn.execute(
                "SELECT id, name, sort_order, created_at FROM categories WHERE id = ?",
                (cursor.lastrowid,),
            ).fetchone()
        )
    return _row_to_category(row)


@router.delete("/{category_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_category(
    category_id: int,
    current_user: dict[str, Any] = Depends(get_current_user),
    db: Database = Depends(get_db),
) -> Response:
    with db.session() as conn:
        cursor = conn.execute(
            "DELETE FROM categories WHERE id = ? AND user_id = ?",
            (category_id, current_user["id"]),
        )
        if cursor.rowcount == 0:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Category not found.",
            )
    return Response(status_code=status.HTTP_204_NO_CONTENT)
