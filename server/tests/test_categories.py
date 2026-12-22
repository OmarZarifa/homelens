from fastapi.testclient import TestClient

from tests.conftest import register_and_headers


def test_default_categories_and_crud(client: TestClient) -> None:
    headers = register_and_headers(client, "omar")

    initial = client.get("/api/v1/categories", headers=headers)
    assert initial.status_code == 200
    names = [c["name"] for c in initial.json()]
    assert "عام" in names
    assert "طبيعة" in names
    assert "طعام" in names

    created = client.post("/api/v1/categories", headers=headers, json={"name": "سمك"})
    assert created.status_code == 201
    cat_id = created.json()["id"]
    assert created.json()["name"] == "سمك"

    dup = client.post("/api/v1/categories", headers=headers, json={"name": "سمك"})
    assert dup.status_code == 409

    deleted = client.delete(f"/api/v1/categories/{cat_id}", headers=headers)
    assert deleted.status_code == 204


def test_categories_are_isolated_per_family_member(client: TestClient) -> None:
    omar_headers = register_and_headers(client, "omar")
    sara_headers = register_and_headers(client, "sara")

    created = client.post("/api/v1/categories", headers=omar_headers, json={"name": "سيارات"})
    assert created.status_code == 201
    omar_cat_id = created.json()["id"]

    sara_names = [c["name"] for c in client.get("/api/v1/categories", headers=sara_headers).json()]
    assert "سيارات" not in sara_names

    # Sara cannot delete Omar's category
    assert client.delete(f"/api/v1/categories/{omar_cat_id}", headers=sara_headers).status_code == 404
