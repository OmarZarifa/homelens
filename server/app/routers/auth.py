from datetime import datetime, timezone
import hmac
import sqlite3
from typing import Any

from fastapi import APIRouter, Depends, HTTPException, status

from app.auth import (
    create_access_token,
    get_current_user,
    hash_password,
    normalize_username,
    require_admin,
    verify_password,
)
from app.config import Settings
from app.database import Database
from app.deps import get_app_settings, get_db
from app.models import AuthResponse, LoginRequest, RegisterRequest, UserOut

router = APIRouter(prefix="/api/v1/auth", tags=["auth"])


def _row_to_user(row: dict[str, Any]) -> UserOut:
    return UserOut(
        id=int(row["id"]),
        username=str(row["username"]),
        display_name=str(row["display_name"]),
        is_admin=bool(row["is_admin"]),
        created_at=str(row["created_at"]),
    )


@router.post("/register", response_model=AuthResponse, status_code=status.HTTP_201_CREATED)
def register(
    body: RegisterRequest,
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> AuthResponse:
    username = normalize_username(body.username)
    display_name = body.display_name.strip() or username
    now_iso = datetime.now(timezone.utc).isoformat()
    password_hash = hash_password(body.password)

    with db.session() as conn:
        user_count = conn.execute("SELECT COUNT(*) AS cnt FROM users").fetchone()["cnt"]
        is_first_user = user_count == 0

        if not is_first_user and settings.family_invite_code:
            if not hmac.compare_digest(body.invite_code.strip(), settings.family_invite_code):
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Invalid family invite code.",
                )

        try:
            cursor = conn.execute(
                """
                INSERT INTO users (username, display_name, password_hash, is_admin, created_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                (username, display_name, password_hash, 1 if is_first_user else 0, now_iso),
            )
        except sqlite3.IntegrityError as exc:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Username already exists.",
            ) from exc

        user_id = int(cursor.lastrowid)
        for idx, category_name in enumerate(settings.default_categories):
            conn.execute(
                """
                INSERT OR IGNORE INTO categories (user_id, name, sort_order, created_at)
                VALUES (?, ?, ?, ?)
                """,
                (user_id, category_name, idx, now_iso),
            )

        user_row = dict(
            conn.execute(
                "SELECT id, username, display_name, is_admin, created_at FROM users WHERE id = ?",
                (user_id,),
            ).fetchone()
        )

    token = create_access_token(user_id, username, settings)
    return AuthResponse(access_token=token, user=_row_to_user(user_row))


@router.post("/login", response_model=AuthResponse)
def login(
    body: LoginRequest,
    db: Database = Depends(get_db),
    settings: Settings = Depends(get_app_settings),
) -> AuthResponse:
    username = body.username.strip().lower()
    with db.session() as conn:
        row = conn.execute(
            """
            SELECT id, username, display_name, password_hash, is_admin, created_at
            FROM users WHERE username = ?
            """,
            (username,),
        ).fetchone()

    if row is None or not verify_password(body.password, row["password_hash"]):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid username or password.",
        )

    user_dict = dict(row)
    token = create_access_token(int(user_dict["id"]), str(user_dict["username"]), settings)
    return AuthResponse(access_token=token, user=_row_to_user(user_dict))


@router.get("/me", response_model=UserOut)
def me(current_user: dict[str, Any] = Depends(get_current_user)) -> UserOut:
    return _row_to_user(current_user)


@router.get("/users", response_model=list[UserOut])
def list_family_users(
    _: dict[str, Any] = Depends(require_admin),
    db: Database = Depends(get_db),
) -> list[UserOut]:
    with db.session() as conn:
        rows = conn.execute(
            "SELECT id, username, display_name, is_admin, created_at FROM users ORDER BY id ASC"
        ).fetchall()
    return [_row_to_user(dict(r)) for r in rows]
