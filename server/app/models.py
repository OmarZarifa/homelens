from datetime import datetime
from typing import Literal
from pydantic import BaseModel, Field


class UserOut(BaseModel):
    id: int
    username: str
    display_name: str
    is_admin: bool
    created_at: str


class RegisterRequest(BaseModel):
    username: str = Field(..., min_length=2, max_length=32)
    display_name: str = Field("", max_length=64)
    password: str = Field(..., min_length=6, max_length=128)
    invite_code: str = Field("", max_length=64)


class LoginRequest(BaseModel):
    username: str = Field(..., min_length=1, max_length=32)
    password: str = Field(..., min_length=1, max_length=128)


class AuthResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserOut


class CategoryCreateRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=48)


class CategoryOut(BaseModel):
    id: int
    name: str
    sort_order: int
    created_at: str


class MediaUploadResponse(BaseModel):
    status: Literal["saved"] = "saved"
    deduplicated: bool
    media_id: int
    sha256: str
    file_size: int
    stored_path: str
    category: str
    media_type: str
    captured_at: str


class MediaItemOut(BaseModel):
    id: int
    category: str
    media_type: str
    original_filename: str
    stored_path: str
    sha256: str
    file_size: int
    captured_at: str
    uploaded_at: str
    year: int


class MediaUpdateRequest(BaseModel):
    category: str = Field(..., min_length=1, max_length=48)


class HealthResponse(BaseModel):
    status: str = "ok"
    service: str = "homelens-server"
    version: str
    timestamp: datetime
