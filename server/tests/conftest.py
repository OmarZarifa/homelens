from pathlib import Path
from typing import Callable

from fastapi.testclient import TestClient
import pytest

from app.config import Settings
from app.main import create_app


@pytest.fixture()
def app_factory(tmp_path: Path) -> Callable[..., TestClient]:
    def _make(
        family_invite_code: str = "",
        include_date_subfolder: bool = False,
    ) -> TestClient:
        settings = Settings(
            storage_dir=tmp_path / "storage",
            db_path=tmp_path / "data" / "test.db",
            secret_key="test-secret-key-for-homelens-suite",
            family_invite_code=family_invite_code,
            include_date_subfolder=include_date_subfolder,
        )
        return TestClient(create_app(settings))

    return _make


@pytest.fixture()
def client(app_factory: Callable[..., TestClient]) -> TestClient:
    return app_factory()


def register_and_headers(
    client: TestClient,
    username: str,
    password: str = "secret123",
    invite_code: str = "",
) -> dict[str, str]:
    res = client.post(
        "/api/v1/auth/register",
        json={
            "username": username,
            "display_name": username.title(),
            "password": password,
            "invite_code": invite_code,
        },
    )
    assert res.status_code == 201, res.text
    token = res.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}
