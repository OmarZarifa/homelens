from pathlib import Path
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="HOMELENS_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    host: str = "0.0.0.0"
    port: int = 8080
    storage_dir: Path = Path("./storage")
    db_path: Path = Path("./data/homelens.db")
    include_date_subfolder: bool = False
    secret_key: str = "dev-insecure-secret-change-in-production"
    token_expire_days: int = 365
    family_invite_code: str = ""
    max_upload_mb: int = 500

    default_categories: tuple[str, ...] = (
        "عام",
        "طبيعة",
        "طعام",
        "بحر",
        "بيوت",
        "سياحة",
    )

    @property
    def max_upload_bytes(self) -> int:
        return self.max_upload_mb * 1024 * 1024


def get_settings() -> Settings:
    return Settings()
