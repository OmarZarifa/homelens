import hashlib
from pathlib import Path
from typing import Callable

from fastapi.testclient import TestClient

from tests.conftest import register_and_headers


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def test_lossless_upload_verified_and_organized_by_year_and_category(
    client: TestClient,
    tmp_path: Path,
) -> None:
    headers = register_and_headers(client, "omar")
    raw_photo = b"\xff\xd8\xff\xe0" + bytes(range(256)) * 64 + b"\xff\xd9"
    digest = _sha256(raw_photo)

    res = client.post(
        "/api/v1/media/upload",
        headers=headers,
        files={"file": ("IMG_test.jpg", raw_photo, "image/jpeg")},
        data={
            "client_sha256": digest,
            "category": "طعام",
            "captured_at": "2026-12-22T14:30:15+00:00",
            "media_type": "photo",
        },
    )
    assert res.status_code == 201, res.text
    body = res.json()
    assert body["sha256"] == digest
    assert body["deduplicated"] is False
    assert body["stored_path"] == "omar/2026/طعام/IMG_20261222_143015.jpg"

    stored_file = tmp_path / "storage" / body["stored_path"]
    assert stored_file.is_file()
    assert stored_file.read_bytes() == raw_photo  # Bit-for-bit identical

    # Downloading returns exact original bytes
    dl = client.get(f"/api/v1/media/{body['media_id']}/file", headers=headers)
    assert dl.status_code == 200
    assert dl.content == raw_photo


def test_checksum_mismatch_rejected_without_leaving_temp_files(
    client: TestClient,
    tmp_path: Path,
) -> None:
    headers = register_and_headers(client, "omar")
    raw_photo = b"sample-photo-bytes-12345"
    wrong_digest = "0" * 64

    res = client.post(
        "/api/v1/media/upload",
        headers=headers,
        files={"file": ("corrupt.jpg", raw_photo, "image/jpeg")},
        data={
            "client_sha256": wrong_digest,
            "category": "بحر",
            "captured_at": "2026-08-10T11:00:00Z",
        },
    )
    assert res.status_code == 400
    cat_dir = tmp_path / "storage" / "omar" / "2026" / "بحر"
    assert list(cat_dir.glob("*")) == []


def test_duplicate_retry_deduplicates_safely(client: TestClient) -> None:
    headers = register_and_headers(client, "omar")
    raw_photo = b"unique-high-res-image-payload"
    digest = _sha256(raw_photo)

    first = client.post(
        "/api/v1/media/upload",
        headers=headers,
        files={"file": ("shot.jpg", raw_photo, "image/jpeg")},
        data={
            "client_sha256": digest,
            "category": "طبيعة",
            "captured_at": "2026-05-01T09:15:00Z",
        },
    )
    assert first.status_code == 201

    retry = client.post(
        "/api/v1/media/upload",
        headers=headers,
        files={"file": ("shot.jpg", raw_photo, "image/jpeg")},
        data={
            "client_sha256": digest,
            "category": "طبيعة",
            "captured_at": "2026-05-01T09:15:00Z",
        },
    )
    assert retry.status_code == 200
    assert retry.json()["deduplicated"] is True
    assert retry.json()["media_id"] == first.json()["media_id"]


def test_optional_date_subfolder_and_family_isolation(
    app_factory: Callable[..., TestClient],
) -> None:
    client = app_factory(include_date_subfolder=True)
    omar_headers = register_and_headers(client, "omar")
    sara_headers = register_and_headers(client, "sara")

    photo = b"sunset-over-sea-bytes"
    digest = _sha256(photo)
    res = client.post(
        "/api/v1/media/upload",
        headers=omar_headers,
        files={"file": ("sea.jpg", photo, "image/jpeg")},
        data={
            "client_sha256": digest,
            "category": "بحر",
            "captured_at": "2027-01-03T18:45:00Z",
        },
    )
    assert res.status_code == 201
    body = res.json()
    assert body["stored_path"] == "omar/2027/بحر/2027-01-03/IMG_20270103_184500.jpg"

    # Sara cannot see or download Omar's photo
    assert client.get("/api/v1/media", headers=sara_headers).json() == []
    assert client.get(f"/api/v1/media/{body['media_id']}/file", headers=sara_headers).status_code == 404


def test_move_category_and_delete_media(
    client: TestClient,
    tmp_path: Path,
) -> None:
    omar_headers = register_and_headers(client, "omar")
    sara_headers = register_and_headers(client, "sara")

    photo = b"photo-to-move-and-delete"
    digest = _sha256(photo)
    upload = client.post(
        "/api/v1/media/upload",
        headers=omar_headers,
        files={"file": ("move_me.jpg", photo, "image/jpeg")},
        data={
            "client_sha256": digest,
            "category": "عام",
            "captured_at": "2026-12-23T12:00:00Z",
        },
    )
    assert upload.status_code == 201
    media_id = upload.json()["media_id"]
    old_path = tmp_path / "storage" / upload.json()["stored_path"]
    assert old_path.is_file()

    # Sara cannot move or delete Omar's photo
    assert (
        client.patch(f"/api/v1/media/{media_id}", headers=sara_headers, json={"category": "طعام"}).status_code
        == 404
    )
    assert client.delete(f"/api/v1/media/{media_id}", headers=sara_headers).status_code == 404

    # Omar moves photo to another category
    moved = client.patch(
        f"/api/v1/media/{media_id}",
        headers=omar_headers,
        json={"category": "طعام"},
    )
    assert moved.status_code == 200
    assert moved.json()["category"] == "طعام"
    new_path = tmp_path / "storage" / moved.json()["stored_path"]
    assert new_path.is_file()
    assert new_path.read_bytes() == photo
    assert not old_path.exists()

    # Omar deletes photo from server and disk
    deleted = client.delete(f"/api/v1/media/{media_id}", headers=omar_headers)
    assert deleted.status_code == 204
    assert not new_path.exists()
    assert client.get("/api/v1/media", headers=omar_headers).json() == []


def test_manually_deleted_disk_file_is_pruned_from_list(
    client: TestClient,
    tmp_path: Path,
) -> None:
    headers = register_and_headers(client, "omar")
    photo = b"manual-delete-test-bytes"
    upload = client.post(
        "/api/v1/media/upload",
        headers=headers,
        files={"file": ("manual.jpg", photo, "image/jpeg")},
        data={
            "client_sha256": _sha256(photo),
            "category": "عام",
            "captured_at": "2026-12-23T15:00:00Z",
        },
    )
    assert upload.status_code == 201
    stored_file = tmp_path / "storage" / upload.json()["stored_path"]
    assert stored_file.is_file()

    # Simulate user deleting the file directly in Windows File Explorer
    stored_file.unlink()
    assert client.get("/api/v1/media", headers=headers).json() == []


def test_video_upload_and_query_token_streaming(client: TestClient) -> None:
    headers = register_and_headers(client, "omar")
    token = headers["Authorization"].removeprefix("Bearer ").strip()
    video_bytes = b"\x00\x00\x00\x18ftypmp42" + b"video-payload-bytes" * 32

    # Web upload without client_sha256 calculates SHA-256 server-side and saves under VID_
    upload = client.post(
        "/api/v1/media/upload",
        headers=headers,
        files={"file": ("clip.mp4", video_bytes, "video/mp4")},
        data={
            "category": "طبيعة",
            "captured_at": "2026-12-23T18:00:00Z",
            "media_type": "video",
        },
    )
    assert upload.status_code == 201, upload.text
    body = upload.json()
    assert body["media_type"] == "video"
    assert body["sha256"] == _sha256(video_bytes)
    assert body["stored_path"] == "omar/2026/طبيعة/VID_20261223_180000.mp4"

    # Streaming via ?token= works without Authorization header for <video> and Android players
    stream = client.get(f"/api/v1/media/{body['media_id']}/file?token={token}")
    assert stream.status_code == 200
    assert stream.headers.get("content-type", "").startswith("video/mp4")
    assert stream.headers.get("content-disposition", "").startswith("inline")
    assert stream.content == video_bytes

    # Filter by media_type=video returns only the video
    videos = client.get("/api/v1/media?media_type=video", headers=headers).json()
    assert len(videos) == 1
    assert videos[0]["id"] == body["media_id"]

