# HomeLens

HomeLens is a direct-to-home-server photo capture system built for **Android** and a lightweight self-hosted **home server**.

Take photos at full native camera resolution without filling your phone storage or mixing shots into your phone gallery. Photos are buffered privately inside the app's own storage only until your home server verifies delivery via `SHA-256`, organized automatically by **user → year → category**, and safely deleted from the phone once confirmed.

---

## Features

- **Lossless Native Quality (`1:1`):**
  - Built-in **CameraX** capture (`jpegQuality = 100`, highest available sensor resolution, OEM Auto/HDR extensions when supported).
  - Optional **System Camera Mode** launching your phone's stock camera while saving directly into HomeLens private storage (never entering the Android Gallery).
- **Private Disk Queue (Zero RAM Bloat, Zero Gallery Clutter):**
  - Captured files sit in an isolated `.nomedia` private folder (`filesDir/pending_uploads/`) — invisible to Gallery apps and safe across restarts.
  - When offline or when the home PC is unreachable, photos stay safely queued and upload automatically via `WorkManager` once connectivity returns.
- **Verified Safe Auto-Delete:**
  - Every upload streams directly from disk while calculating `SHA-256`.
  - The server writes atomically to `.tmp`, checks `server_sha256 == client_sha256`, deduplicates retries, and moves the file to its final destination.
  - The Android app deletes the temporary file **only** after receiving a matching `SHA-256` confirmation.
- **Category & Year Organization:**
  - Pick or create categories right above the shutter button (e.g., `عام`, `طبيعة`, `طعام`, `بحر`, `بيوت`, `سياحة`, or any custom Arabic/English name).
  - Files are stored on your home PC as:
    ```text
    storage/
    └── <username>/
        └── 2026/
            ├── طعام/
            │   ├── IMG_20261222_143015.jpg
            │   └── IMG_20261222_143102.jpg
            ├── طبيعة/
            └── بحر/
    ```
    *(Optional: set `HOMELENS_INCLUDE_DATE_SUBFOLDER=true` to nest daily `YYYY-MM-DD/` folders inside each category.)*
- **Multi-User Family Support:**
  - Multiple family members can share one home server with separate accounts, isolated folders, optional family invite code, and per-user categories.
  - Includes a built-in lightweight web gallery at `http://<server-ip>:8080/`.
- **Video-Ready Foundation:**
  - Database and REST API already track `media_type` (`photo` / `video`) to support future video capture without breaking changes.

---

## Repository Structure

```text
homelens/
├── docker-compose.yml        # One-command home server deployment
├── docs/
│   ├── architecture.md       # System design & verified upload protocol
│   └── api.md                # REST API reference
├── server/                   # Python FastAPI + SQLite home server
│   ├── app/
│   │   ├── main.py
│   │   ├── config.py
│   │   ├── database.py
│   │   ├── auth.py
│   │   ├── storage.py
│   │   ├── routers/          # auth, categories, media, web gallery
│   │   └── templates/
│   ├── tests/                # pytest unit & integration tests
│   ├── Dockerfile
│   ├── requirements.txt
│   └── run.py
└── android/                  # Native Android app (Kotlin + Jetpack Compose)
    └── app/src/main/java/com/omarzarifa/homelens/
        ├── camera/           # CameraX controller & private FileProvider storage
        ├── data/             # Room DB, DataStore, Retrofit API, repository
        ├── worker/           # WorkManager background sync & retry scheduler
        └── ui/               # Camera, Queue, Categories, Settings, Auth screens
```

---

## 1. Running the Home Server

### Option A: Docker Compose (Recommended)

```bash
cp server/.env.example .env
# Edit HOMELENS_SECRET_KEY (and optional HOMELENS_FAMILY_INVITE_CODE)
docker compose up -d --build
```

Your photos will be saved directly to `./home-storage/` on the host PC, and the server will listen on port `8080`.

### Option B: Run Directly with Python (Windows / Linux / macOS)

```bash
cd server
cp .env.example .env
python3 -m venv .venv
# Linux/macOS:
source .venv/bin/activate
# Windows (PowerShell):
# .\.venv\Scripts\Activate.ps1

pip install -r requirements.txt
python run.py
```

Open `http://localhost:8080` (or `http://<your-pc-lan-ip>:8080`) in a browser to access the web gallery.

### Running Server Tests

```bash
cd server
pytest -v
```

---

## 2. Accessing Your Home Server Away From Home

Avoid opening raw ports on your home router. Instead, install **[Tailscale](https://tailscale.com/)** (free for personal/family use) on both your home PC and your Android phone:

1. Sign in to the same Tailscale network on your home PC and Android phone.
2. Copy your home PC's Tailscale IP (e.g. `100.x.y.z`).
3. In the HomeLens Android app, enter `http://100.x.y.z:8080` as the Server URL.

Your phone will reach your home PC securely over an encrypted WireGuard tunnel from anywhere in the world.

---

## 3. Installing & Building the Android App

### Option A: Download APK from GitHub Actions
Every push to `main` automatically runs tests and produces a ready-to-install debug APK:
1. Open the **Actions** tab in this repository.
2. Select the latest **CI** workflow run.
3. Download the **`homelens-debug-apk`** artifact, unzip it, and install `app-debug.apk` on your Android phone.

### Option B: Build Locally

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```

The APK will be generated at:
`android/app/build/outputs/apk/debug/app-debug.apk`

---

## First-Time Setup Checklist

1. Start the HomeLens server on your home PC.
2. Open the HomeLens app on Android, enter your server URL (`http://<lan-or-tailscale-ip>:8080`), and tap **اختبار الاتصال** (Test Connection).
3. Tap **أنشئ حساباً** (Register) — the first registered user automatically becomes the server admin and receives starter categories (`عام`, `طبيعة`, `طعام`, `بحر`, `بيوت`, `سياحة`).
4. Pick a category above the shutter button and start shooting!
5. Additional family members can install the APK, connect to the same server URL, and register their own accounts (using `HOMELENS_FAMILY_INVITE_CODE` if configured).

---

## Roadmap

- [x] Lossless full-resolution Android photo capture (CameraX + System Camera mode)
- [x] Private disk upload queue with offline persistence & `WorkManager` retry
- [x] `SHA-256` verified upload & automatic local deletion
- [x] Multi-user family accounts & customizable categories
- [x] Web gallery & Docker Compose deployment
- [ ] Chunked resumable video capture & upload support
- [ ] Optional shared family album (`_shared/`)
