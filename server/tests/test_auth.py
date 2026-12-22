from typing import Callable

from fastapi.testclient import TestClient


def test_health_endpoint(client: TestClient) -> None:
    res = client.get("/api/v1/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "ok"
    assert body["service"] == "homelens-server"


def test_first_user_becomes_admin_and_family_invite_enforced(
    app_factory: Callable[..., TestClient],
) -> None:
    client = app_factory(family_invite_code="FAMILY-2026")

    first = client.post(
        "/api/v1/auth/register",
        json={"username": "omar", "display_name": "Omar", "password": "password123"},
    )
    assert first.status_code == 201
    first_data = first.json()
    assert first_data["user"]["is_admin"] is True

    # Second family member without invite code is blocked
    blocked = client.post(
        "/api/v1/auth/register",
        json={"username": "sara", "display_name": "Sara", "password": "password123"},
    )
    assert blocked.status_code == 403

    # With valid invite code succeeds as regular family user
    second = client.post(
        "/api/v1/auth/register",
        json={
            "username": "sara",
            "display_name": "Sara",
            "password": "password123",
            "invite_code": "FAMILY-2026",
        },
    )
    assert second.status_code == 201
    second_data = second.json()
    assert second_data["user"]["is_admin"] is False

    # Admin can list family users; non-admin receives 403
    admin_headers = {"Authorization": f"Bearer {first_data['access_token']}"}
    user_headers = {"Authorization": f"Bearer {second_data['access_token']}"}
    assert len(client.get("/api/v1/auth/users", headers=admin_headers).json()) == 2
    assert client.get("/api/v1/auth/users", headers=user_headers).status_code == 403


def test_login_and_profile(client: TestClient) -> None:
    client.post(
        "/api/v1/auth/register",
        json={"username": "omar", "display_name": "Omar", "password": "password123"},
    )

    bad = client.post("/api/v1/auth/login", json={"username": "omar", "password": "wrong"})
    assert bad.status_code == 401

    good = client.post("/api/v1/auth/login", json={"username": "omar", "password": "password123"})
    assert good.status_code == 200
    token = good.json()["access_token"]

    me = client.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert me.status_code == 200
    assert me.json()["username"] == "omar"
