# HomeLens Architecture

## Overview

HomeLens consists of two components communicating over HTTP/HTTPS (on your home LAN or remotely over a private VPN such as Tailscale / WireGuard):

1. **Android Client (`android/`):** Native Kotlin app handling full-resolution capture, private disk buffering, category selection, and reliable background uploads.
2. **Home Server (`server/`):** Lightweight FastAPI service running on a home PC, NAS, or Raspberry Pi that authenticates family members, verifies uploads, writes files atomically to disk, and serves a simple web gallery.

## End-to-End Upload & Safe Delete Protocol

```text
[Android Camera]
   │  1. Capture full-res file into app-private pending_uploads/ (never in Gallery)
   │  2. Compute SHA-256 hash on disk (streaming, low RAM)
   │  3. Insert PENDING record in local Room DB (category, captured_at, sha256)
   ▼
[WorkManager Background Sync]
   │  4. Stream raw file via multipart POST /api/v1/media/upload
   ▼
[Home Server]
   │  5. Stream body to temporary .tmp file while computing SHA-256
   │  6. Compare server_sha256 == client_sha256 (reject on mismatch)
   │  7. Deduplicate if same user + sha256 already saved
   │  8. Atomic rename into storage/<user>/<YYYY>/<category>/IMG_YYYYMMDD_HHMMSS.jpg
   │  9. Return 201/200 with verified sha256 & stored_path
   ▼
[Android Client]
   │ 10. Confirm response.sha256 == local_sha256
   │ 11. Delete temporary file from pending_uploads/ and mark record UPLOADED
```

## Storage Layout

By default (`INCLUDE_DATE_SUBFOLDER=false`), files are saved directly under the year and category folders with a timestamped filename:

```text
storage/
├── omar/
│   ├── 2026/
│   │   ├── طعام/
│   │   │   ├── IMG_20261222_143015.jpg
│   │   │   └── IMG_20261222_143102.jpg
│   │   ├── طبيعة/
│   │   └── عام/
│   └── 2027/
└── family_member/
    └── 2026/
```

Setting `INCLUDE_DATE_SUBFOLDER=true` in the server `.env` optionally nests daily subfolders (`<YYYY>/<category>/<YYYY-MM-DD>/IMG_...jpg`).

## Multi-User Family Isolation

- Each user authenticates with username + password and receives a signed Bearer token (or revocable API token).
- Users have isolated folder namespaces under `storage/<username>/` and independent category lists.
- Path traversal and unsafe filesystem characters in usernames or category names are sanitized server-side while preserving full Unicode support (including Arabic category names).

## Future Extension: Video Support

Both the server SQLite schema (`media_items.media_type`) and the Android Room entity (`PendingUpload.mediaType`) carry a `media_type` column (`photo` by default, `video` planned). Future releases can add chunked resumable video uploads reusing the exact same category, family, and verification pipeline.
