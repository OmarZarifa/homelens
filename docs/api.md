# HomeLens REST API Reference

Base URL: `http://<home-server-ip>:8080/api/v1`

All authenticated endpoints require:
```http
Authorization: Bearer <access_token>
```

## Health

### `GET /api/v1/health`
Returns server status and version (unauthenticated, used by Android client to detect server reachability).

```json
{
  "status": "ok",
  "service": "homelens-server",
  "version": "1.0.0"
}
```

## Authentication & Family Accounts

### `POST /api/v1/auth/register`
Creates a new family user account. The first registered user automatically becomes `admin`. Subsequent registrations require `registration_code` (if configured via `FAMILY_INVITE_CODE`) or admin authorization.

Request:
```json
{
  "username": "omar",
  "display_name": "Omar",
  "password": "strong-password",
  "invite_code": "optional-family-code"
}
```

Response (`201 Created`):
```json
{
  "access_token": "<token>",
  "token_type": "bearer",
  "user": {
    "id": 1,
    "username": "omar",
    "display_name": "Omar",
    "is_admin": true
  }
}
```

### `POST /api/v1/auth/login`
Authenticates an existing family member and returns a Bearer token.

### `GET /api/v1/auth/me`
Returns the current authenticated user profile.

### `GET /api/v1/auth/users` *(Admin only)*
Lists all family members registered on the server.

## Categories

### `GET /api/v1/categories`
Lists categories for the authenticated user (default starter categories are seeded on registration).

### `POST /api/v1/categories`
Creates a new category (supports Arabic and English names).

Request:
```json
{
  "name": "طعام"
}
```

### `DELETE /api/v1/categories/{category_id}`
Deletes a category from the user's list (existing files on disk are never deleted).

## Media Upload & Listing

### `POST /api/v1/media/upload`
Uploads a lossless original media file (`multipart/form-data`).

Form fields:
- `file` *(required)*: Binary file payload (uploaded untouched).
- `category` *(optional, default `"عام"`)*: Target category folder name.
- `captured_at` *(optional, ISO-8601)*: Original capture timestamp from the phone (used for year folder and filename).
- `client_sha256` *(required)*: Lowercase hex SHA-256 digest calculated on the device.
- `media_type` *(optional, default `"photo"`)*: `"photo"` or `"video"`.

Response (`201 Created` or `200 OK` if already uploaded with same checksum):
```json
{
  "status": "saved",
  "deduplicated": false,
  "media_id": 42,
  "sha256": "e3b0c442...",
  "file_size": 4829104,
  "stored_path": "omar/2026/طعام/IMG_20261222_143015.jpg",
  "category": "طعام",
  "captured_at": "2026-12-22T14:30:15+00:00"
}
```

### `GET /api/v1/media`
Lists uploaded media items for the authenticated user with optional `year`, `category`, `limit`, and `offset` filters.

### `GET /api/v1/media/{media_id}/file`
Downloads/streams the original stored file.
