# HomeLens

HomeLens is a direct-to-home-server photo capture system built for Android and a lightweight self-hosted home server.

Instead of filling up phone storage or relying on third-party cloud compression, HomeLens captures photos at full native camera resolution, buffers them privately inside the app only until delivery is confirmed, verifies integrity with `SHA-256`, organizes them on your home server by **user → year → category**, and deletes the temporary local copy once verified.

## Key Features

- **Full-Resolution Lossless Capture:** Uploads original camera files untouched (`1:1`, preserving EXIF metadata) with both an in-app **CameraX** mode and a **System Camera** mode.
- **Zero Gallery Clutter & Safe Local Queue:** Photos are stored temporarily in private app storage (hidden from the phone gallery), never held in RAM, and queued automatically when offline.
- **Verified Auto-Delete:** Local files are only removed after the home server confirms storage with a matching `SHA-256` checksum.
- **Category & Year Organization:** Pick a category directly on the camera screen (e.g., `Nature`, `Food`, `Sea`, `Travel`, or custom Arabic/English categories). Files are stored on the server as:
  ```text
  storage/<username>/<YYYY>/<category>/IMG_<YYYYMMDD>_<HHMMSS>.jpg
  ```
- **Family / Multi-User Support:** Multiple family members can connect to the same home server with separate accounts, personal folders, and custom categories.
- **Future-Ready Media Pipeline:** Designed with a `media_type` schema ready for future video support.

## Project Layout

- `server/` — Lightweight Python (FastAPI + SQLite) home server with a built-in web gallery and Docker Compose setup.
- `android/` — Native Android app built with Kotlin, Jetpack Compose, CameraX, Room, and WorkManager.
- `docs/` — Architecture notes and REST API documentation.

> Full setup instructions (Docker, Windows/Linux local run, Tailscale remote access, and Android APK installation) are documented in this repository as each module is completed.
